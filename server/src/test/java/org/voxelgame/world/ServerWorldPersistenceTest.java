package org.voxelgame.world;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.voxelgame.proto.ChunkDeltaPacket;
import org.voxelgame.world.storage.FileWorldStorage;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ServerWorldPersistenceTest {

    @Test
    void testWorldModificationsPersistAcrossRestart(@TempDir Path tempDir) {
        int seed = 424242;
        WorldConfig config = WorldConfig.overworld();

        // 1. Первая сессия сервера: запускаемся с файловым хранилищем
        FileWorldStorage storage1 = new FileWorldStorage(tempDir);
        ServerWorldManager world1 = new ServerWorldManager(config, seed, storage1);

        // Модифицируем блоки в разных чанках:
        // Чанк (0, 0): блок (5, 60, 5)
        world1.setBlock(5, 60, 5, (short) 9);
        assertEquals((short) 9, world1.getBlock(5, 60, 5));

        // Чанк (2, 1): x = 2 * 16 + 3 = 35, z = 1 * 16 + 7 = 23
        world1.setBlock(35, 70, 23, (short) 12);
        assertEquals((short) 12, world1.getBlock(35, 70, 23));

        // Сохраняем мир
        world1.save();

        // 2. Симуляция перезапуска сервера: создаём абсолютно новый экземпляр ServerWorldManager
        // с тем же каталогом сохранения
        FileWorldStorage storage2 = new FileWorldStorage(tempDir);
        ServerWorldManager world2 = new ServerWorldManager(config, seed, storage2);

        // Проверяем, что блоки сохранили свои изменённые значения!
        assertEquals((short) 9, world2.getBlock(5, 60, 5));
        assertEquals((short) 12, world2.getBlock(35, 70, 23));

        // Проверяем, что дельты чанков отдаются клиентам после перезапуска
        ChunkDeltaPacket delta0 = world2.getChunkDeltaPacket(0, 0);
        assertNotNull(delta0);
        assertEquals(0, delta0.getChunkX());
        assertEquals(0, delta0.getChunkZ());
        assertEquals(1, delta0.getDeltasCount());
        assertEquals(5, delta0.getDeltas(0).getLocalX());
        assertEquals(60, delta0.getDeltas(0).getY());
        assertEquals(5, delta0.getDeltas(0).getLocalZ());
        assertEquals((short) 9, delta0.getDeltas(0).getBlockType());

        ChunkDeltaPacket delta21 = world2.getChunkDeltaPacket(2, 1);
        assertNotNull(delta21);
        assertEquals(2, delta21.getChunkX());
        assertEquals(1, delta21.getChunkZ());
        assertEquals(1, delta21.getDeltasCount());
        assertEquals(3, delta21.getDeltas(0).getLocalX());
        assertEquals(70, delta21.getDeltas(0).getY());
        assertEquals(7, delta21.getDeltas(0).getLocalZ());
        assertEquals((short) 12, delta21.getDeltas(0).getBlockType());

        // Чанк без изменений возвращает null для дельт
        assertNull(world2.getChunkDeltaPacket(99, 99));
    }
}

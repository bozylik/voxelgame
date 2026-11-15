package org.voxelgame.world.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class FileWorldStorageTest {

    @Test
    void testMetadataSaveAndLoad(@TempDir Path tempDir) throws IOException {
        FileWorldStorage storage = new FileWorldStorage(tempDir);
        storage.init();

        assertNull(storage.loadMetadata());

        long now = System.currentTimeMillis();
        WorldMetadata meta = new WorldMetadata(987654, "TestVoxelWorld", 1, now, now + 100);
        storage.saveMetadata(meta);

        WorldMetadata loaded = storage.loadMetadata();
        assertNotNull(loaded);
        assertEquals(987654, loaded.getSeed());
        assertEquals("TestVoxelWorld", loaded.getWorldName());
        assertEquals(1, loaded.getVersion());
        assertEquals(now, loaded.getCreatedAt());
        assertEquals(now + 100, loaded.getLastSavedAt());
    }

    @Test
    void testChunkModificationsSaveAndLoad(@TempDir Path tempDir) throws IOException {
        FileWorldStorage storage = new FileWorldStorage(tempDir);
        storage.init();

        int cx = -1;
        int cz = 3;
        assertFalse(storage.hasChunk(cx, cz));

        Map<Integer, Short> mods = new HashMap<>();
        mods.put(100, (short) 1);
        mods.put(250, (short) 4);

        storage.saveChunk(cx, cz, mods);
        assertTrue(storage.hasChunk(cx, cz));

        Map<Integer, Short> loaded = storage.loadChunk(cx, cz);
        assertEquals(2, loaded.size());
        assertEquals((short) 1, loaded.get(100));
        assertEquals((short) 4, loaded.get(250));

        // Сохранение пустых модификаций удаляет файл
        storage.saveChunk(cx, cz, Collections.emptyMap());
        assertFalse(storage.hasChunk(cx, cz));
    }

    @Test
    void testLoadAllChunks(@TempDir Path tempDir) throws IOException {
        FileWorldStorage storage = new FileWorldStorage(tempDir);
        storage.init();

        Map<Integer, Short> mods1 = Map.of(1, (short) 2);
        Map<Integer, Short> mods2 = Map.of(10, (short) 5, 20, (short) 0);

        storage.saveChunk(0, 0, mods1);
        storage.saveChunk(-2, 5, mods2);

        Map<String, Map<Integer, Short>> all = storage.loadAllChunks();
        assertEquals(2, all.size());
        assertTrue(all.containsKey("0_0"));
        assertTrue(all.containsKey("-2_5"));

        assertEquals(1, all.get("0_0").size());
        assertEquals((short) 2, all.get("0_0").get(1));

        assertEquals(2, all.get("-2_5").size());
        assertEquals((short) 5, all.get("-2_5").get(10));
        assertEquals((short) 0, all.get("-2_5").get(20));
    }
}

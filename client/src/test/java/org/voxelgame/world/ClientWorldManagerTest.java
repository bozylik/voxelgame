package org.voxelgame.world;

import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.voxelgame.blocks.Blocks;

import static org.junit.jupiter.api.Assertions.*;

class ClientWorldManagerTest {

    private Node rootNode;
    private ClientWorldManager worldManager;

    @BeforeEach
    void setUp() {
        rootNode = new Node("root");
        worldManager = new ClientWorldManager(rootNode, null, 12345);
    }

    @AfterEach
    void tearDown() {
        worldManager.cleanup();
    }

    @Test
    void testAsyncChunkLoadingAndMeshGeneration() throws InterruptedException {
        // Вызываем update для инициации асинхронной загрузки вокруг игрока (позиция в чанке 0, 0)
        worldManager.update(new Vector3f(8, 50, 8));

        // Даём пулу воркеров время завершить генерацию и построение мешей
        Thread.sleep(300);

        // Повторный вызов update для применения готовых мешей на главном потоке
        worldManager.update(new Vector3f(8, 50, 8));

        assertFalse(worldManager.getChunksData().isEmpty(), "Chunks should be loaded");
        assertTrue(worldManager.getChunksData().containsKey("0_0"), "Center chunk 0_0 should be generated");

        // Проверяем, что блоки чанка доступны для физики и рейкаста
        assertTrue(worldManager.isBlockSolid(8, 0, 8), "Bedrock at y=0 should be solid");

        // Проверяем изменение блока и асинхронную перерисовку
        worldManager.setBlock(8, 40, 8, Blocks.STONE);
        assertEquals(Blocks.STONE, worldManager.getBlock(8, 40, 8));

        Thread.sleep(100);
        worldManager.update(new Vector3f(8, 50, 8));
        assertEquals(Blocks.STONE, worldManager.getBlock(8, 40, 8));
    }

    @Test
    void testAoToggle() {
        assertTrue(worldManager.isAoEnabled(), "AO should be enabled by default");
        worldManager.setAoEnabled(false);
        assertFalse(worldManager.isAoEnabled());
        worldManager.setAoEnabled(true);
        assertTrue(worldManager.isAoEnabled());
    }
}

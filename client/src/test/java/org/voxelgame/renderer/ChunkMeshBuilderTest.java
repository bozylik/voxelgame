package org.voxelgame.renderer;

import com.jme3.math.Vector3f;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import org.junit.jupiter.api.Test;
import org.voxelgame.blocks.Blocks;
import org.voxelgame.world.Chunk;

import java.nio.FloatBuffer;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class ChunkMeshBuilderTest {

    @Test
    void testEmptyChunkReturnsNullMesh() {
        Chunk chunk = new Chunk(new Vector3f(0, 0, 0));
        ChunkMeshBuilder builder = new ChunkMeshBuilder();

        Mesh mesh = builder.generateMesh(chunk, Collections.emptyMap());
        assertNull(mesh, "Empty chunk should not generate geometry");
    }

    @Test
    void testSingleBlockMeshGeneration() {
        Chunk chunk = new Chunk(new Vector3f(0, 0, 0));
        chunk.setBlock(8, 10, 8, Blocks.STONE);

        ChunkMeshBuilder builder = new ChunkMeshBuilder();
        Mesh mesh = builder.generateMesh(chunk, Collections.emptyMap());

        assertNotNull(mesh);
        // 1 изолированный куб имеет 6 граней. Каждая грань = 4 вершины, 6 индексов (2 треугольника).
        // 6 * 4 = 24 вершины, 6 * 6 = 36 индексов.
        assertEquals(24, mesh.getBuffer(VertexBuffer.Type.Position).getData().capacity() / 3);
        assertEquals(36, mesh.getBuffer(VertexBuffer.Type.Index).getData().capacity());
        assertEquals(24, mesh.getBuffer(VertexBuffer.Type.TexCoord).getData().capacity() / 2);
    }

    @Test
    void testFaceCullingReducesPolygonCount() {
        Chunk chunk = new Chunk(new Vector3f(0, 0, 0));
        // Ставим два соседних кубика по X: (8, 10, 8) и (9, 10, 8)
        chunk.setBlock(8, 10, 8, Blocks.STONE);
        chunk.setBlock(9, 10, 8, Blocks.STONE);

        ChunkMeshBuilder builder = new ChunkMeshBuilder();
        Mesh mesh = builder.generateMesh(chunk, Collections.emptyMap());

        assertNotNull(mesh);
        // Без Face Culling было бы 2 * 6 = 12 граней (48 вершин).
        // С Face Culling общая грань между (8,10,8) и (9,10,8) удаляется с обеих сторон -> остаётся 10 граней (40 вершин).
        int vertexCount = mesh.getBuffer(VertexBuffer.Type.Position).getData().capacity() / 3;
        assertEquals(40, vertexCount, "Hidden internal faces between adjacent blocks must be culled");
    }

    @Test
    void testThreadLocalBuilderIsolation() throws InterruptedException {
        int threadCount = 4;
        CountDownLatch latch = new CountDownLatch(threadCount);
        AtomicBoolean allSucceeded = new AtomicBoolean(true);

        for (int i = 0; i < threadCount; i++) {
            final int offset = i;
            new Thread(() -> {
                try {
                    Chunk chunk = new Chunk(new Vector3f(offset, 0, offset));
                    chunk.setBlock(offset, 20, offset, Blocks.DIRT);

                    ChunkMeshBuilder builder = ChunkMeshBuilder.threadLocal();
                    Mesh mesh = builder.generateMesh(chunk, Collections.emptyMap());
                    if (mesh == null || mesh.getBuffer(VertexBuffer.Type.Position).getData().capacity() / 3 != 24) {
                        allSucceeded.set(false);
                    }
                } catch (Exception e) {
                    allSucceeded.set(false);
                } finally {
                    latch.countDown();
                }
            }).start();
        }

        latch.await();
        assertTrue(allSucceeded.get(), "Thread-local builders must operate concurrently without conflict");
    }

    @Test
    void testChunkBorderFaceCullingAcrossChunks() {
        // Чанк А (0, 0) с блоком на правой границе: x = 15
        Chunk chunkA = new Chunk(new Vector3f(0, 0, 0));
        chunkA.setBlock(15, 10, 8, Blocks.STONE);

        // Чанк Б (1, 0) с блоком на левой границе: x = 0 (вплотную к блоку из чанка А)
        Chunk chunkB = new Chunk(new Vector3f(1, 0, 0));
        chunkB.setBlock(0, 10, 8, Blocks.STONE);

        ChunkMeshBuilder builder = new ChunkMeshBuilder();

        // 1. Если чанк Б ещё не существует в мире:
        // Чанк А рендерит все 6 граней (24 вершины), включая временную внешнюю правую стену
        Mesh meshWithoutNeighbor = builder.generateMesh(chunkA, Collections.emptyMap());
        assertNotNull(meshWithoutNeighbor);
        assertEquals(24, meshWithoutNeighbor.getBuffer(VertexBuffer.Type.Position).getData().capacity() / 3);

        // 2. Когда чанк Б появляется в карте мира:
        Map<String, Chunk> worldChunks = new HashMap<>();
        worldChunks.put("0_0", chunkA);
        worldChunks.put("1_0", chunkB);

        // Чанк А перестраивается: общая стыковочная грань между чанками А и Б отсекается!
        Mesh meshWithNeighborA = builder.generateMesh(chunkA, worldChunks);
        assertNotNull(meshWithNeighborA);
        assertEquals(20, meshWithNeighborA.getBuffer(VertexBuffer.Type.Position).getData().capacity() / 3,
                "Seam face between chunk A and chunk B must be culled");

        // Чанк Б также отсекает свою грань на стыке с чанком А
        Mesh meshWithNeighborB = builder.generateMesh(chunkB, worldChunks);
        assertNotNull(meshWithNeighborB);
        assertEquals(20, meshWithNeighborB.getBuffer(VertexBuffer.Type.Position).getData().capacity() / 3,
                "Seam face between chunk B and chunk A must be culled");
    }

    @Test
    void testVertexAoFormula() {
        ChunkMeshBuilder builder = new ChunkMeshBuilder();

        // 0 блокирующих вокселей -> уровень 3 (максимальный свет)
        assertEquals(3, builder.vertexAO(false, false, false));

        // 1 блокирующий воксел (ребро или диагональ) -> уровень 2
        assertEquals(2, builder.vertexAO(true, false, false));
        assertEquals(2, builder.vertexAO(false, true, false));
        assertEquals(2, builder.vertexAO(false, false, true));

        // 2 блокирующих воксела (1 ребро + 1 диагональ) -> уровень 1
        assertEquals(1, builder.vertexAO(true, false, true));
        assertEquals(1, builder.vertexAO(false, true, true));

        // Оба смежных ребра заблокированы -> уровень 0 (максимальное затемнение)
        assertEquals(0, builder.vertexAO(true, true, false));
        assertEquals(0, builder.vertexAO(true, true, true));
    }

    @Test
    void testIsolatedBlockHasFullBrightnessAO() {
        Chunk chunk = new Chunk(new Vector3f(0, 0, 0));
        chunk.setBlock(8, 10, 8, Blocks.STONE);

        ChunkMeshBuilder builder = new ChunkMeshBuilder();
        Mesh mesh = builder.generateMesh(chunk, Collections.emptyMap());

        assertNotNull(mesh);
        VertexBuffer colorBuffer = mesh.getBuffer(VertexBuffer.Type.Color);
        assertNotNull(colorBuffer, "Vertex color buffer must be present for AO");

        // 24 вершины * 4 компонента (RGBA) = 96 элементов
        FloatBuffer fb = (FloatBuffer) colorBuffer.getData();
        assertEquals(96, fb.capacity());

        // Для изолированного блока в открытом воздухе все коэффициенты AO должны быть равны 1.0f (AO_FACTORS[3])
        for (int i = 0; i < fb.capacity(); i++) {
            assertEquals(1.0f, fb.get(i), 1e-4f, "Isolated block vertices must have brightness 1.0f");
        }
    }

    @Test
    void testCornerVoxelHasDarkerAO() {
        Chunk chunk = new Chunk(new Vector3f(0, 0, 0));
        // Пол на высоте 10
        chunk.setBlock(5, 10, 5, Blocks.STONE);
        // Стенка слева (x = 4, y = 11, z = 5) над полом
        chunk.setBlock(4, 11, 5, Blocks.STONE);
        // Стенка спереди (x = 5, y = 11, z = 6) над полом
        chunk.setBlock(5, 11, 6, Blocks.STONE);

        ChunkMeshBuilder builder = new ChunkMeshBuilder();
        Mesh mesh = builder.generateMesh(chunk, Collections.emptyMap(), true);
        assertNotNull(mesh);

        VertexBuffer colorBuffer = mesh.getBuffer(VertexBuffer.Type.Color);
        assertNotNull(colorBuffer);

        FloatBuffer fb = (FloatBuffer) colorBuffer.getData();
        boolean hasDarkenedVertex = false;
        for (int i = 0; i < fb.capacity(); i += 4) {
            float r = fb.get(i);
            if (r < 0.9f) {
                hasDarkenedVertex = true;
                break;
            }
        }
        assertTrue(hasDarkenedVertex, "Vertices touching the corner between two walls must be darkened by AO");
    }

    @Test
    void testAoToggleDisabledProducesUniformWhite() {
        Chunk chunk = new Chunk(new Vector3f(0, 0, 0));
        chunk.setBlock(5, 10, 5, Blocks.STONE);
        chunk.setBlock(4, 11, 5, Blocks.STONE);
        chunk.setBlock(5, 11, 6, Blocks.STONE);

        ChunkMeshBuilder builder = new ChunkMeshBuilder();
        // Генерируем с отключенным AO
        Mesh mesh = builder.generateMesh(chunk, Collections.emptyMap(), false);
        assertNotNull(mesh);

        VertexBuffer colorBuffer = mesh.getBuffer(VertexBuffer.Type.Color);
        assertNotNull(colorBuffer);

        FloatBuffer fb = (FloatBuffer) colorBuffer.getData();
        for (int i = 0; i < fb.capacity(); i++) {
            assertEquals(1.0f, fb.get(i), 1e-4f, "All vertices must be 1.0f when AO is disabled");
        }
    }
}

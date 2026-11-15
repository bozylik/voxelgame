package org.voxelgame.renderer;

import com.jme3.material.Material;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.util.BufferUtils;
import org.voxelgame.blocks.BlockType;
import org.voxelgame.blocks.Blocks;
import org.voxelgame.world.Chunk;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Отвечает за построение оптимизированных 3D-мешей воксельных чанков.
 * Реализует:
 * <ul>
 *     <li>Face Culling — отсечение скрытых внутренних граней между вокселями и на стыках чанков.</li>
 *     <li>Voxel Ambient Occlusion (AO) — повоксельное вычисление контактных теней в углах и углублениях
 *         с устранением анизотропии триангуляции квадов (Quad Anisotropy Bias).</li>
 * </ul>
 */
public class ChunkMeshBuilder {

    private static final ThreadLocal<ChunkMeshBuilder> THREAD_LOCAL_BUILDER =
            ThreadLocal.withInitial(ChunkMeshBuilder::new);

    /**
     * Возвращает изолированный экземпляр билдера для текущего потока (Thread-Local).
     * Позволяет безопасно строить меши параллельно в пуле потоков без блокировок.
     */
    public static ChunkMeshBuilder threadLocal() {
        return THREAD_LOCAL_BUILDER.get();
    }

    /** Множители яркости для 4 уровней окклюзии вершин (от 0 = угол в тени до 3 = открытый свет). */
    public static final float[] AO_FACTORS = { 0.45f, 0.65f, 0.82f, 1.0f };

    /** Флаг включения вычисления Ambient Occlusion. */
    private boolean aoEnabled = true;

    /** Buffer for raw vertex coordinates. */
    private final List<Vector3f> vertices = new ArrayList<>();

    /** Buffer for vertex indices, defining how vertices are connected into triangles. */
    private final List<Integer> indices = new ArrayList<>();

    /** Buffer for UV texture coordinates. */
    private final List<Vector2f> texCords = new ArrayList<>();

    /** Buffer for surface normals used in lighting calculations. */
    private final List<Float> normals = new ArrayList<>();

    /** Buffer for per-vertex RGBA colors used for Voxel Ambient Occlusion. */
    private final List<Float> colors = new ArrayList<>();

    public boolean isAoEnabled() {
        return aoEnabled;
    }

    public void setAoEnabled(boolean aoEnabled) {
        this.aoEnabled = aoEnabled;
    }

    /**
     * Генерирует 3D-меш (com.jme3.scene.Mesh) для чанка.
     * Метод потокобезопасен при вызове на изолированном экземпляре (например, полученном через threadLocal()).
     *
     * @param chunk       Контейнер данных чанка.
     * @param worldChunks Карта чанков мира для отсечения невидимых граней на стыках.
     * @return Построенный {@link Mesh} или {@code null}, если чанк пустой (только воздух).
     */
    public Mesh generateMesh(Chunk chunk, Map<String, Chunk> worldChunks) {
        return generateMesh(chunk, worldChunks, this.aoEnabled);
    }

    /**
     * Генерирует 3D-меш для чанка с явным указанием флага Ambient Occlusion.
     */
    public Mesh generateMesh(Chunk chunk, Map<String, Chunk> worldChunks, boolean enableAo) {
        this.aoEnabled = enableAo;

        vertices.clear();
        indices.clear();
        texCords.clear();
        normals.clear();
        colors.clear();

        for (int x = 0; x < Chunk.SIZE; x++) {
            for (int y = 0; y < Chunk.HEIGHT; y++) {
                for (int z = 0; z < Chunk.SIZE; z++) {

                    short currentBlock = chunk.getBlock(x, y, z);

                    if (currentBlock != Blocks.AIR) {
                        if (isFaceExposed(chunk, x, y + 1, z, worldChunks)) {
                            addTopFace(x, y, z, currentBlock, chunk, worldChunks);
                        }
                        if (isFaceExposed(chunk, x, y - 1, z, worldChunks)) {
                            addBottomFace(x, y, z, currentBlock, chunk, worldChunks);
                        }
                        if (isFaceExposed(chunk, x + 1, y, z, worldChunks)) {
                            addRightFace(x, y, z, currentBlock, chunk, worldChunks);
                        }
                        if (isFaceExposed(chunk, x - 1, y, z, worldChunks)) {
                            addLeftFace(x, y, z, currentBlock, chunk, worldChunks);
                        }
                        if (isFaceExposed(chunk, x, y, z + 1, worldChunks)) {
                            addFrontFace(x, y, z, currentBlock, chunk, worldChunks);
                        }
                        if (isFaceExposed(chunk, x, y, z - 1, worldChunks)) {
                            addBackFace(x, y, z, currentBlock, chunk, worldChunks);
                        }
                    }
                }
            }
        }

        if (vertices.isEmpty()) {
            return null;
        }

        Mesh mesh = new Mesh();

        mesh.setBuffer(Type.Position, 3, BufferUtils.createFloatBuffer(vertices.toArray(new Vector3f[0])));
        mesh.setBuffer(Type.TexCoord, 2, BufferUtils.createFloatBuffer(texCords.toArray(new Vector2f[0])));

        int[] indicesArray = new int[indices.size()];
        for (int i = 0; i < indices.size(); i++) indicesArray[i] = indices.get(i);
        mesh.setBuffer(Type.Index, 3, BufferUtils.createIntBuffer(indicesArray));

        float[] normalsArray = new float[normals.size()];
        for (int i = 0; i < normals.size(); i++) normalsArray[i] = normals.get(i);
        mesh.setBuffer(Type.Normal, 3, BufferUtils.createFloatBuffer(normalsArray));

        float[] colorsArray = new float[colors.size()];
        for (int i = 0; i < colors.size(); i++) colorsArray[i] = colors.get(i);
        mesh.setBuffer(Type.Color, 4, BufferUtils.createFloatBuffer(colorsArray));

        mesh.updateBound();
        return mesh;
    }

    /**
     * Построение узла сцены (Node) для чанка с заданным материалом.
     */
    public Node buildMesh(Chunk chunk, Material material, Map<String, Chunk> worldChunks) {
        Node chunkNode = new Node("ChunkNode_" + chunk.getPosition());
        Mesh mesh = generateMesh(chunk, worldChunks);

        if (mesh != null) {
            Geometry chunkGeometry = new Geometry("ChunkGeo", mesh);
            chunkGeometry.setMaterial(material);
            chunkNode.attachChild(chunkGeometry);
        }

        chunkNode.setLocalTranslation(
                chunk.getPosition().x * Chunk.SIZE,
                chunk.getPosition().y * Chunk.HEIGHT,
                chunk.getPosition().z * Chunk.SIZE
        );

        return chunkNode;
    }

    /**
     * Проверяет, является ли грань видимой (открыта в воздух или за пределы загруженного мира).
     */
    public boolean isFaceExposed(Chunk chunk, int x, int y, int z, Map<String, Chunk> worldChunks) {
        if (y < 0 || y >= Chunk.HEIGHT) {
            return true;
        }

        int chunkX = (int) chunk.getPosition().x;
        int chunkZ = (int) chunk.getPosition().z;

        int checkX = x;
        int checkZ = z;

        if (x < 0) {
            chunkX--;
            checkX = Chunk.SIZE - 1;
        } else if (x >= Chunk.SIZE) {
            chunkX++;
            checkX = 0;
        }

        if (z < 0) {
            chunkZ--;
            checkZ = Chunk.SIZE - 1;
        } else if (z >= Chunk.SIZE) {
            chunkZ++;
            checkZ = 0;
        }

        if (chunkX == (int) chunk.getPosition().x && chunkZ == (int) chunk.getPosition().z) {
            return chunk.getBlock(x, y, z) == Blocks.AIR;
        }

        String neighborKey = chunkX + "_" + chunkZ;
        Chunk neighborChunk = worldChunks.get(neighborKey);

        if (neighborChunk != null) {
            return neighborChunk.getBlock(checkX, y, checkZ) == Blocks.AIR;
        } else {
            return true;
        }
    }

    /**
     * Проверяет, является ли блок по локальным или смежным координатам твёрдым (непрозрачным)
     * для расчёта Ambient Occlusion.
     */
    public boolean isBlockSolid(Chunk chunk, int x, int y, int z, Map<String, Chunk> worldChunks) {
        if (y < 0 || y >= Chunk.HEIGHT) {
            return false;
        }

        int chunkX = (int) chunk.getPosition().x;
        int chunkZ = (int) chunk.getPosition().z;

        int checkX = x;
        int checkZ = z;

        if (x < 0) {
            chunkX--;
            checkX = Chunk.SIZE - 1;
        } else if (x >= Chunk.SIZE) {
            chunkX++;
            checkX = 0;
        }

        if (z < 0) {
            chunkZ--;
            checkZ = Chunk.SIZE - 1;
        } else if (z >= Chunk.SIZE) {
            chunkZ++;
            checkZ = 0;
        }

        if (chunkX == (int) chunk.getPosition().x && chunkZ == (int) chunk.getPosition().z) {
            short blockId = chunk.getBlock(x, y, z);
            if (blockId == Blocks.AIR) return false;
            BlockType bt = Blocks.getBlockType(blockId);
            return bt != null && bt.isSolid;
        }

        String neighborKey = chunkX + "_" + chunkZ;
        Chunk neighborChunk = worldChunks.get(neighborKey);
        if (neighborChunk != null) {
            short blockId = neighborChunk.getBlock(checkX, y, checkZ);
            if (blockId == Blocks.AIR) return false;
            BlockType bt = Blocks.getBlockType(blockId);
            return bt != null && bt.isSolid;
        } else {
            return false;
        }
    }

    /**
     * Вычисляет уровень окклюзии вершины (0 = максимум тени, 3 = полный свет)
     * по состоянию 3 смежных вокселей (два ребра и угол).
     */
    public int vertexAO(boolean side1, boolean side2, boolean corner) {
        if (side1 && side2) {
            return 0; // Если оба смежных ребра твёрдые, угловой воксел полностью затенён
        }
        int count = (side1 ? 1 : 0) + (side2 ? 1 : 0) + (corner ? 1 : 0);
        return 3 - count;
    }

    private float aoToBrightness(int aoLevel) {
        if (!aoEnabled) {
            return 1.0f;
        }
        int level = Math.max(0, Math.min(3, aoLevel));
        return AO_FACTORS[level];
    }

    // ─── Построение граней с расчётом AO ────────────────────────────────────────

    /**
     * Верхняя грань (Y + 1).
     */
    private void addTopFace(int x, int y, int z, short blockId, Chunk chunk, Map<String, Chunk> worldChunks) {
        int offset = vertices.size();
        vertices.add(new Vector3f(x, y + 1, z + 1));     // v0
        vertices.add(new Vector3f(x + 1, y + 1, z + 1)); // v1
        vertices.add(new Vector3f(x + 1, y + 1, z));     // v2
        vertices.add(new Vector3f(x, y + 1, z));         // v3

        boolean sLeft  = isBlockSolid(chunk, x - 1, y + 1, z, worldChunks);
        boolean sRight = isBlockSolid(chunk, x + 1, y + 1, z, worldChunks);
        boolean sFront = isBlockSolid(chunk, x, y + 1, z + 1, worldChunks);
        boolean sBack  = isBlockSolid(chunk, x, y + 1, z - 1, worldChunks);

        boolean cFrontLeft  = isBlockSolid(chunk, x - 1, y + 1, z + 1, worldChunks);
        boolean cFrontRight = isBlockSolid(chunk, x + 1, y + 1, z + 1, worldChunks);
        boolean cBackRight  = isBlockSolid(chunk, x + 1, y + 1, z - 1, worldChunks);
        boolean cBackLeft   = isBlockSolid(chunk, x - 1, y + 1, z - 1, worldChunks);

        int ao0 = vertexAO(sLeft, sFront, cFrontLeft);
        int ao1 = vertexAO(sRight, sFront, cFrontRight);
        int ao2 = vertexAO(sRight, sBack, cBackRight);
        int ao3 = vertexAO(sLeft, sBack, cBackLeft);

        BlockType type = Blocks.getBlockType(blockId);
        int[] tex = type.getTexture("Top");
        addSharedFaceData(offset, 0, 1, 0, tex[0], tex[1], ao0, ao1, ao2, ao3);
    }

    /**
     * Нижняя грань (Y - 1).
     */
    private void addBottomFace(int x, int y, int z, short blockId, Chunk chunk, Map<String, Chunk> worldChunks) {
        int offset = vertices.size();
        vertices.add(new Vector3f(x, y, z));             // v0
        vertices.add(new Vector3f(x + 1, y, z));         // v1
        vertices.add(new Vector3f(x + 1, y, z + 1));     // v2
        vertices.add(new Vector3f(x, y, z + 1));         // v3

        boolean sLeft  = isBlockSolid(chunk, x - 1, y - 1, z, worldChunks);
        boolean sRight = isBlockSolid(chunk, x + 1, y - 1, z, worldChunks);
        boolean sFront = isBlockSolid(chunk, x, y - 1, z + 1, worldChunks);
        boolean sBack  = isBlockSolid(chunk, x, y - 1, z - 1, worldChunks);

        boolean cFrontLeft  = isBlockSolid(chunk, x - 1, y - 1, z + 1, worldChunks);
        boolean cFrontRight = isBlockSolid(chunk, x + 1, y - 1, z + 1, worldChunks);
        boolean cBackRight  = isBlockSolid(chunk, x + 1, y - 1, z - 1, worldChunks);
        boolean cBackLeft   = isBlockSolid(chunk, x - 1, y - 1, z - 1, worldChunks);

        int ao0 = vertexAO(sLeft, sBack, cBackLeft);
        int ao1 = vertexAO(sRight, sBack, cBackRight);
        int ao2 = vertexAO(sRight, sFront, cFrontRight);
        int ao3 = vertexAO(sLeft, sFront, cFrontLeft);

        BlockType type = Blocks.getBlockType(blockId);
        int[] tex = type.getTexture("Bottom");
        addSharedFaceData(offset, 0, -1, 0, tex[0], tex[1], ao0, ao1, ao2, ao3);
    }

    /**
     * Правая грань (X + 1).
     */
    private void addRightFace(int x, int y, int z, short blockId, Chunk chunk, Map<String, Chunk> worldChunks) {
        int offset = vertices.size();
        vertices.add(new Vector3f(x + 1, y, z + 1));     // v0
        vertices.add(new Vector3f(x + 1, y, z));         // v1
        vertices.add(new Vector3f(x + 1, y + 1, z));     // v2
        vertices.add(new Vector3f(x + 1, y + 1, z + 1)); // v3

        boolean sBottom = isBlockSolid(chunk, x + 1, y - 1, z, worldChunks);
        boolean sTop    = isBlockSolid(chunk, x + 1, y + 1, z, worldChunks);
        boolean sFront  = isBlockSolid(chunk, x + 1, y, z + 1, worldChunks);
        boolean sBack   = isBlockSolid(chunk, x + 1, y, z - 1, worldChunks);

        boolean cBottomFront = isBlockSolid(chunk, x + 1, y - 1, z + 1, worldChunks);
        boolean cBottomBack  = isBlockSolid(chunk, x + 1, y - 1, z - 1, worldChunks);
        boolean cTopBack     = isBlockSolid(chunk, x + 1, y + 1, z - 1, worldChunks);
        boolean cTopFront    = isBlockSolid(chunk, x + 1, y + 1, z + 1, worldChunks);

        int ao0 = vertexAO(sBottom, sFront, cBottomFront);
        int ao1 = vertexAO(sBottom, sBack, cBottomBack);
        int ao2 = vertexAO(sTop, sBack, cTopBack);
        int ao3 = vertexAO(sTop, sFront, cTopFront);

        BlockType type = Blocks.getBlockType(blockId);
        int[] tex = type.getTexture("Side");
        addSharedFaceData(offset, 1, 0, 0, tex[0], tex[1], ao0, ao1, ao2, ao3);
    }

    /**
     * Левая грань (X - 1).
     */
    private void addLeftFace(int x, int y, int z, short blockId, Chunk chunk, Map<String, Chunk> worldChunks) {
        int offset = vertices.size();
        vertices.add(new Vector3f(x, y, z));             // v0
        vertices.add(new Vector3f(x, y, z + 1));         // v1
        vertices.add(new Vector3f(x, y + 1, z + 1));     // v2
        vertices.add(new Vector3f(x, y + 1, z));         // v3

        boolean sBottom = isBlockSolid(chunk, x - 1, y - 1, z, worldChunks);
        boolean sTop    = isBlockSolid(chunk, x - 1, y + 1, z, worldChunks);
        boolean sFront  = isBlockSolid(chunk, x - 1, y, z + 1, worldChunks);
        boolean sBack   = isBlockSolid(chunk, x - 1, y, z - 1, worldChunks);

        boolean cBottomFront = isBlockSolid(chunk, x - 1, y - 1, z + 1, worldChunks);
        boolean cBottomBack  = isBlockSolid(chunk, x - 1, y - 1, z - 1, worldChunks);
        boolean cTopFront    = isBlockSolid(chunk, x - 1, y + 1, z + 1, worldChunks);
        boolean cTopBack     = isBlockSolid(chunk, x - 1, y + 1, z - 1, worldChunks);

        int ao0 = vertexAO(sBottom, sBack, cBottomBack);
        int ao1 = vertexAO(sBottom, sFront, cBottomFront);
        int ao2 = vertexAO(sTop, sFront, cTopFront);
        int ao3 = vertexAO(sTop, sBack, cTopBack);

        BlockType type = Blocks.getBlockType(blockId);
        int[] tex = type.getTexture("Side");
        addSharedFaceData(offset, -1, 0, 0, tex[0], tex[1], ao0, ao1, ao2, ao3);
    }

    /**
     * Передняя грань (Z + 1).
     */
    private void addFrontFace(int x, int y, int z, short blockId, Chunk chunk, Map<String, Chunk> worldChunks) {
        int offset = vertices.size();
        vertices.add(new Vector3f(x, y, z + 1));         // v0
        vertices.add(new Vector3f(x + 1, y, z + 1));     // v1
        vertices.add(new Vector3f(x + 1, y + 1, z + 1)); // v2
        vertices.add(new Vector3f(x, y + 1, z + 1));     // v3

        boolean sLeft   = isBlockSolid(chunk, x - 1, y, z + 1, worldChunks);
        boolean sRight  = isBlockSolid(chunk, x + 1, y, z + 1, worldChunks);
        boolean sBottom = isBlockSolid(chunk, x, y - 1, z + 1, worldChunks);
        boolean sTop    = isBlockSolid(chunk, x, y + 1, z + 1, worldChunks);

        boolean cBottomLeft  = isBlockSolid(chunk, x - 1, y - 1, z + 1, worldChunks);
        boolean cBottomRight = isBlockSolid(chunk, x + 1, y - 1, z + 1, worldChunks);
        boolean cTopRight    = isBlockSolid(chunk, x + 1, y + 1, z + 1, worldChunks);
        boolean cTopLeft     = isBlockSolid(chunk, x - 1, y + 1, z + 1, worldChunks);

        int ao0 = vertexAO(sLeft, sBottom, cBottomLeft);
        int ao1 = vertexAO(sRight, sBottom, cBottomRight);
        int ao2 = vertexAO(sRight, sTop, cTopRight);
        int ao3 = vertexAO(sLeft, sTop, cTopLeft);

        BlockType type = Blocks.getBlockType(blockId);
        int[] tex = type.getTexture("Side");
        addSharedFaceData(offset, 0, 0, 1, tex[0], tex[1], ao0, ao1, ao2, ao3);
    }

    /**
     * Задняя грань (Z - 1).
     */
    private void addBackFace(int x, int y, int z, short blockId, Chunk chunk, Map<String, Chunk> worldChunks) {
        int offset = vertices.size();
        vertices.add(new Vector3f(x + 1, y, z));         // v0
        vertices.add(new Vector3f(x, y, z));             // v1
        vertices.add(new Vector3f(x, y + 1, z));         // v2
        vertices.add(new Vector3f(x + 1, y + 1, z));     // v3

        boolean sLeft   = isBlockSolid(chunk, x - 1, y, z - 1, worldChunks);
        boolean sRight  = isBlockSolid(chunk, x + 1, y, z - 1, worldChunks);
        boolean sBottom = isBlockSolid(chunk, x, y - 1, z - 1, worldChunks);
        boolean sTop    = isBlockSolid(chunk, x, y + 1, z - 1, worldChunks);

        boolean cBottomLeft  = isBlockSolid(chunk, x - 1, y - 1, z - 1, worldChunks);
        boolean cBottomRight = isBlockSolid(chunk, x + 1, y - 1, z - 1, worldChunks);
        boolean cTopRight    = isBlockSolid(chunk, x + 1, y + 1, z - 1, worldChunks);
        boolean cTopLeft     = isBlockSolid(chunk, x - 1, y + 1, z - 1, worldChunks);

        int ao0 = vertexAO(sRight, sBottom, cBottomRight);
        int ao1 = vertexAO(sLeft, sBottom, cBottomLeft);
        int ao2 = vertexAO(sLeft, sTop, cTopLeft);
        int ao3 = vertexAO(sRight, sTop, cTopRight);

        BlockType type = Blocks.getBlockType(blockId);
        int[] tex = type.getTexture("Side");
        addSharedFaceData(offset, 0, 0, -1, tex[0], tex[1], ao0, ao1, ao2, ao3);
    }

    /**
     * Заполняет буферы индексов, UV-координат, нормалей и цветов вершин (AO).
     * Автоматически устраняет диагональную анизотропию триангуляции (Quad Triangulation Bias).
     */
    private void addSharedFaceData(int offset, float normX, float normY, float normZ,
                                   int atlasX, int atlasY,
                                   int ao0, int ao1, int ao2, int ao3) {
        // Устранение анизотропии триангуляции квада:
        // Если сумма AO диагонали (v0, v2) больше, чем диагонали (v1, v3),
        // триангулируем по диагонали (v1, v3) для гладкого градиента интерполяции.
        if (ao0 + ao2 > ao1 + ao3) {
            indices.add(offset + 1);
            indices.add(offset + 2);
            indices.add(offset + 3);
            indices.add(offset + 1);
            indices.add(offset + 3);
            indices.add(offset);
        } else {
            indices.add(offset);
            indices.add(offset + 1);
            indices.add(offset + 2);
            indices.add(offset);
            indices.add(offset + 2);
            indices.add(offset + 3);
        }

        float textureSize = 1.0f / 16.0f; // 0.0625

        float u1 = atlasX * textureSize;
        float v1 = atlasY * textureSize;
        float u2 = u1 + textureSize;
        float v2 = v1 + textureSize;

        texCords.add(new Vector2f(u1, v1));
        texCords.add(new Vector2f(u2, v1));
        texCords.add(new Vector2f(u2, v2));
        texCords.add(new Vector2f(u1, v2));

        for (int i = 0; i < 4; i++) {
            normals.add(normX);
            normals.add(normY);
            normals.add(normZ);
        }

        float b0 = aoToBrightness(ao0);
        float b1 = aoToBrightness(ao1);
        float b2 = aoToBrightness(ao2);
        float b3 = aoToBrightness(ao3);

        colors.add(b0); colors.add(b0); colors.add(b0); colors.add(1.0f);
        colors.add(b1); colors.add(b1); colors.add(b1); colors.add(1.0f);
        colors.add(b2); colors.add(b2); colors.add(b2); colors.add(1.0f);
        colors.add(b3); colors.add(b3); colors.add(b3); colors.add(1.0f);
    }
}

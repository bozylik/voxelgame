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
 * Responsible for constructing optimized 3D meshes for chunks.
 * Utilizes a custom mesh approach with face culling to ensure only visible
 * surfaces are rendered, significantly reducing polygon count and draw calls.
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

    /** Buffer for raw vertex coordinates. */
    private final List<Vector3f> vertices = new ArrayList<>();

    /** Buffer for vertex indices, defining how vertices are connected into triangles. */
    private final List<Integer> indices = new ArrayList<>();

    /** Buffer for UV texture coordinates. */
    private final List<Vector2f> texCords = new ArrayList<>();

    /** Buffer for surface normals used in lighting calculations. */
    private final List<Float> normals = new ArrayList<>();

    /**
     * Генерирует 3D-меш (com.jme3.scene.Mesh) для чанка.
     * Метод потокобезопасен при вызове на изолированном экземпляре (например, полученном через threadLocal()).
     * Не производит вызовов к OpenGL-контексту.
     *
     * @param chunk       Контейнер данных чанка.
     * @param worldChunks Карта чанков мира для отсечения невидимых граней на стыках.
     * @return Построенный {@link Mesh} или {@code null}, если чанк пустой (только воздух).
     */
    public Mesh generateMesh(Chunk chunk, Map<String, Chunk> worldChunks) {
        vertices.clear();
        indices.clear();
        texCords.clear();
        normals.clear();

        for (int x = 0; x < Chunk.SIZE; x++) {
            for (int y = 0; y < Chunk.HEIGHT; y++) {
                for (int z = 0; z < Chunk.SIZE; z++) {

                    short currentBlock = chunk.getBlock(x, y, z);

                    if (currentBlock != Blocks.AIR) {
                        if (isFaceExposed(chunk, x, y + 1, z, worldChunks)) {
                            addTopFace(x, y, z, currentBlock);
                        }
                        if (isFaceExposed(chunk, x, y - 1, z, worldChunks)) {
                            addBottomFace(x, y, z, currentBlock);
                        }
                        if (isFaceExposed(chunk, x + 1, y, z, worldChunks)) {
                            addRightFace(x, y, z, currentBlock);
                        }
                        if (isFaceExposed(chunk, x - 1, y, z, worldChunks)) {
                            addLeftFace(x, y, z, currentBlock);
                        }
                        if (isFaceExposed(chunk, x, y, z + 1, worldChunks)) {
                            addFrontFace(x, y, z, currentBlock);
                        }
                        if (isFaceExposed(chunk, x, y, z - 1, worldChunks)) {
                            addBackFace(x, y, z, currentBlock);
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

        mesh.updateBound();
        return mesh;
    }

    /**
     * Constructs an optimized 3D mesh for the provided chunk data and wraps it in a scene Node.
     *
     * @param chunk       The chunk data container.
     * @param material    The material to apply to the generated chunk mesh.
     * @param worldChunks World chunk map for edge face culling.
     * @return A {@link Node} containing the rendered chunk geometry, ready for scene attachment.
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
     * Determines if a specific block face should be rendered.
     * A face is exposed if the adjacent block in that direction is air,
     * or if the face lies on the chunk's current boundaries.
     *
     * @param chunk The chunk being evaluated.
     * @param x     The local X coordinate of the adjacent block.
     * @param y     The local Y coordinate of the adjacent block.
     * @param z     The local Z coordinate of the adjacent block.
     * @return {@code true} if the face is exposed and needs to be drawn; {@code false} otherwise.
     */
    private boolean isFaceExposed(Chunk chunk, int x, int y, int z, Map<String, Chunk> worldChunks) {
        if (y < 0 || y >= Chunk.HEIGHT) {
            return true;
        }

        // Запоминаем глобальные координаты текущего чанка
        int chunkX = (int) chunk.getPosition().x;
        int chunkZ = (int) chunk.getPosition().z;

        // Координаты блока, которые мы будем искать
        int checkX = x;
        int checkZ = z;

        // 2. Логика перехода границ (Телепортация в соседний чанк)
        if (x < 0) {
            chunkX--; // Сдвигаемся в чанк слева
            checkX = Chunk.SIZE - 1; // Смотрим на его самый правый край
        }
        else if (x >= Chunk.SIZE) {
            chunkX++; // Сдвигаемся в чанк справа
            checkX = 0; // Смотрим на его самый левый край
        }

        if (z < 0) {
            chunkZ--;
            checkZ = Chunk.SIZE - 1;
        }
        else if (z >= Chunk.SIZE) {
            chunkZ++;
            checkZ = 0;
        }

        // 3. Если мы остались в пределах своего чанка - берем из него
        if (chunkX == (int) chunk.getPosition().x && chunkZ == (int) chunk.getPosition().z) {
            return chunk.getBlock(x, y, z) == Blocks.AIR;
        }

        // 4. Мы запрашиваем соседа. Ищем его в словаре мира!
        String neighborKey = chunkX + "_" + chunkZ;
        Chunk neighborChunk = worldChunks.get(neighborKey);

        if (neighborChunk != null) {
            return neighborChunk.getBlock(checkX, y, checkZ) == Blocks.AIR;
        } else {
            return true;
        }
    }

    /**
     * Adds the vertex data for the top face (Y + 1) of a block.
     */
    private void addTopFace(int x, int y, int z, short blockId) {
        int offset = vertices.size();
        vertices.add(new Vector3f(x, y + 1, z + 1));
        vertices.add(new Vector3f(x + 1, y + 1, z + 1));
        vertices.add(new Vector3f(x + 1, y + 1, z));
        vertices.add(new Vector3f(x, y + 1, z));

        BlockType type = Blocks.getBlockType(blockId);
        int[] tex = type.getTexture("Top");
        addSharedFaceData(offset, 0, 1, 0, tex[0], tex[1]);
    }

    /**
     * Adds the vertex data for the bottom face (Y - 1) of a block.
     */
    private void addBottomFace(int x, int y, int z, short blockId) {
        int offset = vertices.size();
        vertices.add(new Vector3f(x, y, z));
        vertices.add(new Vector3f(x + 1, y, z));
        vertices.add(new Vector3f(x + 1, y, z + 1));
        vertices.add(new Vector3f(x, y, z + 1));

        BlockType type = Blocks.getBlockType(blockId);
        int[] tex = type.getTexture("Bottom");
        addSharedFaceData(offset, 0, -1, 0, tex[0], tex[1]);
    }

    /**
     * Adds the vertex data for the right face (X + 1) of a block.
     */
    private void addRightFace(int x, int y, int z, short blockId) {
        int offset = vertices.size();
        vertices.add(new Vector3f(x + 1, y, z + 1));
        vertices.add(new Vector3f(x + 1, y, z));
        vertices.add(new Vector3f(x + 1, y + 1, z));
        vertices.add(new Vector3f(x + 1, y + 1, z + 1));

        BlockType type = Blocks.getBlockType(blockId);
        int[] tex = type.getTexture("Side"); // Боковая текстура
        addSharedFaceData(offset, 1, 0, 0, tex[0], tex[1]);
    }

    /**
     * Adds the vertex data for the left face (X - 1) of a block.
     */
    private void addLeftFace(int x, int y, int z, short blockId) {
        int offset = vertices.size();
        vertices.add(new Vector3f(x, y, z));
        vertices.add(new Vector3f(x, y, z + 1));
        vertices.add(new Vector3f(x, y + 1, z + 1));
        vertices.add(new Vector3f(x, y + 1, z));

        BlockType type = Blocks.getBlockType(blockId);
        int[] tex = type.getTexture("Side"); // Боковая текстура
        addSharedFaceData(offset, -1, 0, 0, tex[0], tex[1]);
    }

    /**
     * Adds the vertex data for the front face (Z + 1) of a block.
     */
    private void addFrontFace(int x, int y, int z, short blockId) {
        int offset = vertices.size();
        vertices.add(new Vector3f(x, y, z + 1));
        vertices.add(new Vector3f(x + 1, y, z + 1));
        vertices.add(new Vector3f(x + 1, y + 1, z + 1));
        vertices.add(new Vector3f(x, y + 1, z + 1));

        BlockType type = Blocks.getBlockType(blockId);
        int[] tex = type.getTexture("Side"); // Боковая текстура
        addSharedFaceData(offset, 0, 0, 1, tex[0], tex[1]);
    }

    /**
     * Adds the vertex data for the back face (Z - 1) of a block.
     */
    private void addBackFace(int x, int y, int z, short blockId) {
        int offset = vertices.size();
        vertices.add(new Vector3f(x + 1, y, z));
        vertices.add(new Vector3f(x, y, z));
        vertices.add(new Vector3f(x, y + 1, z));
        vertices.add(new Vector3f(x + 1, y + 1, z));

        BlockType type = Blocks.getBlockType(blockId);
        int[] tex = type.getTexture("Side"); // Боковая текстура
        addSharedFaceData(offset, 0, 0, -1, tex[0], tex[1]);
    }

    /**
     * Populates the index, texture coordinate (UV), and normal buffers for a newly constructed face.
     */
    private void addSharedFaceData(int offset, float normX, float normY, float normZ, int atlasX, int atlasY) {
        indices.add(offset);
        indices.add(offset + 1);
        indices.add(offset + 2);
        indices.add(offset);
        indices.add(offset + 2);
        indices.add(offset + 3);

        float textureSize = 1.0f / 16.0f; // Это равно 0.0625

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
    }
}
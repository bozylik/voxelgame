package org.voxelgame.world;

import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import org.voxelgame.blocks.Blocks;
import org.voxelgame.net.GameSession;
import org.voxelgame.proto.BlockDelta;
import org.voxelgame.proto.ChunkDeltaPacket;
import org.voxelgame.renderer.ChunkMeshBuilder;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

public class ClientWorldManager implements WorldManager {
    private TerrainGenerator generator;
    private ChunkMeshBuilder renderer;
    private Node rootNode;
    private Material defaultMaterial;
    private GameSession session;
    private final WorldConfig config = WorldConfig.overworld();

    // Дальность прорисовки (в чанках)
    private int renderDistance = 2;
    private int unloadDistance = 3;
    // Максимальное количество чанков для загрузки в одном кадре
    private static final int MAX_CHUNKS_LOADED_PER_FRAME = 1;
    // Максимальное количество чанков для удаления в одном кадре
    private static final int MAX_CHUNKS_UNLOADED_PER_FRAME = 2; 

    // Наша база данных мира. Ключ - строковые координаты (например "1_5"), Значение - Чанк
    private Map<String, Chunk> chunksData = new HashMap<>();
    private Map<String, Node> chunksMeshes = new HashMap<>();

    public ClientWorldManager(Node rootNode, Material material) {
        this.rootNode = rootNode;
        this.defaultMaterial = material;
        this.generator = new TerrainGenerator(1231123);
        this.renderer = new ChunkMeshBuilder();
    }

    public void setSession(GameSession session) {
        this.session = session;
    }

    @Override
    public WorldConfig getConfig() {
        return config;
    }

    // Этот метод мы будем вызывать каждый кадр игры, передавая позицию игрока
    public void update(Vector3f playerPos) {
        int playerChunkX = (int) Math.floor(playerPos.x / Chunk.SIZE);
        int playerChunkZ = (int) Math.floor(playerPos.z / Chunk.SIZE);

        int chunksLoadedThisFrame = 0;
        int chunksUnloadedThisFrame = 0;

        // 1. Загрузка чанков (работает как раньше, но прерывается при достижении лимита)
        boolean loadingDone = false;
        for (int d = 0; d <= renderDistance && !loadingDone; d++) {
            for (int x = playerChunkX - d; x <= playerChunkX + d && !loadingDone; x++) {
                for (int z = playerChunkZ - d; z <= playerChunkZ + d && !loadingDone; z++) {
                    
                    if (Math.abs(x - playerChunkX) == d || Math.abs(z - playerChunkZ) == d) {
                        String chunkKey = x + "_" + z;

                        if (!chunksData.containsKey(chunkKey)) {
                            loadNewChunk(x, z, chunkKey);
                            chunksLoadedThisFrame++;

                            if (chunksLoadedThisFrame >= MAX_CHUNKS_LOADED_PER_FRAME) {
                                loadingDone = true;
                            }
                        }
                    }
                }
            }
        }

        // 2. Удаление старых чанков;
        Iterator<Map.Entry<String, Chunk>> iterator = chunksData.entrySet().iterator();

        while (iterator.hasNext()) {
            Map.Entry<String, Chunk> entry = iterator.next();
            Chunk chunk = entry.getValue();

            int cx = (int) chunk.getPosition().x;
            int cz = (int) chunk.getPosition().z;

            // Если чанк слишком далеко от игрока
            if (Math.abs(cx - playerChunkX) > unloadDistance || Math.abs(cz - playerChunkZ) > unloadDistance) {

                // ПРОСТО ДОСТАЕМ ИЗ СЛОВАРЯ ПО КЛЮЧУ!
                Node chunkMesh = chunksMeshes.get(entry.getKey());
                if (chunkMesh != null) {
                    chunkMesh.removeFromParent();
                }

                chunksMeshes.remove(entry.getKey());
                iterator.remove();

                chunksUnloadedThisFrame++;
                if (chunksUnloadedThisFrame >= MAX_CHUNKS_UNLOADED_PER_FRAME) {
                    break; // Прерываем цикл, чтобы не фризить игру удалением
                }
            }
        }
    }

    private void loadNewChunk(int chunkX, int chunkZ, String key) {
        Chunk chunk = new Chunk(new Vector3f(chunkX, 0, chunkZ));
        generator.generate(chunk);

        Node chunkMesh = renderer.buildMesh(chunk, defaultMaterial, chunksData);

        chunksData.put(key, chunk);
        chunksMeshes.put(key, chunkMesh);

        rootNode.attachChild(chunkMesh);

        // Запрашиваем с сервера дельту изменений для этого чанка
        if (session != null) {
            session.requestChunkDelta(chunkX, chunkZ);
        }
    }

    /**
     * Применяет дельту изменённых блоков к сгенерированному чанку
     * и при наличии изменений перестраивает его меш.
     */
    public void applyChunkDelta(ChunkDeltaPacket deltaPacket) {
        int chunkX = deltaPacket.getChunkX();
        int chunkZ = deltaPacket.getChunkZ();
        String key = chunkX + "_" + chunkZ;

        Chunk chunk = chunksData.get(key);
        if (chunk == null) return;

        boolean changed = false;
        for (BlockDelta delta : deltaPacket.getDeltasList()) {
            short current = chunk.getBlock(delta.getLocalX(), delta.getY(), delta.getLocalZ());
            if (current != (short) delta.getBlockType()) {
                chunk.setBlock(delta.getLocalX(), delta.getY(), delta.getLocalZ(), (short) delta.getBlockType());
                changed = true;
            }
        }

        if (changed) {
            rebuildChunkMesh(chunkX, chunkZ);
        }
    }

    // TODO: КОМЕНТАРИЙ ДОБАВИТЬ, ЧТО ВОЗВРАЩАЕТ ИНДЕКС БЛОКА (НАИМЕНЬШУЮ КООРДИНАТУ)
    public float getHighestBlockY(float globalX, float globalZ) {
        // 1. Переводим глобальные координаты в координаты чанка
        int chunkX = (int) Math.floor(globalX / Chunk.SIZE);
        int chunkZ = (int) Math.floor(globalZ / Chunk.SIZE);

        String chunkKey = chunkX + "_" + chunkZ;
        Chunk chunk = chunksData.get(chunkKey);

        // Если чанк в этой точке еще не загружен, возвращаем безопасную высоту
        if (chunk == null) {
            return 64f;
        }

        // 2. Находим локальные координаты внутри этого чанка
        int localX = (int) Math.floor(globalX) - (chunkX * Chunk.SIZE);
        int localZ = (int) Math.floor(globalZ) - (chunkZ * Chunk.SIZE);

        // Гарантируем, что индексы не вылетят за пределы [0..15]
        localX = Math.max(0, Math.min(Chunk.SIZE - 1, localX));
        localZ = Math.max(0, Math.min(Chunk.SIZE - 1, localZ));

        // 3. Сканируем высоту чанка сверху вниз
        for (int y = Chunk.HEIGHT - 1; y >= 0; y--) {
            if (chunk.getBlock(localX, y, localZ) != Blocks.AIR) {
                return (float) y; // Нашли самый верхний блок!
            }
        }

        return 0f; // Если весь столбец пустой
    }

    // TODO: КОМЕНТАРИЙ ДОБАВИТЬ, ЧТО ВОЗВРАЩАЕТ ИНДЕКС БЛОКА (НАИМЕНЬШУЮ КООРДИНАТУ)
    public float getBlockUnderFeetY(float globalX, float globalY, float globalZ) {
        int chunkX = (int) Math.floor(globalX / Chunk.SIZE);
        int chunkZ = (int) Math.floor(globalZ / Chunk.SIZE);

        String chunkKey = chunkX + "_" + chunkZ;
        Chunk chunk = chunksData.get(chunkKey);

        if (chunk == null) return 64f;

        int localX = (int) Math.floor(globalX) - (chunkX * Chunk.SIZE);
        int localZ = (int) Math.floor(globalZ) - (chunkZ * Chunk.SIZE);

        localX = Math.max(0, Math.min(Chunk.SIZE - 1, localX));
        localZ = Math.max(0, Math.min(Chunk.SIZE - 1, localZ));

        // Начинаем сканировать от текущего этажа игрока (округляем его Y в int)
        int startY = (int) Math.floor(globalY);

        // Безопасные границы, чтобы не выйти за пределы массива чанка
        startY = Math.max(0, Math.min(Chunk.HEIGHT - 1, startY));

        // Сканируем вниз от игрока до самого дна мира
        for (int y = startY; y >= 0; y--) {
            if (chunk.getBlock(localX, y, localZ) != Blocks.AIR) {
                return (float) y; // Возвращаем индекс найденного блока под нами
            }
        }

        return 0f;
    }

    /**
     * Проверяет, является ли блок по указанным глобальным координатам твердым (не воздухом).
     */
    @Override
    public boolean isBlockSolid(float globalX, float globalY, float globalZ) {
        int chunkX = (int) Math.floor(globalX / Chunk.SIZE);
        int chunkZ = (int) Math.floor(globalZ / Chunk.SIZE);

        String chunkKey = chunkX + "_" + chunkZ;
        Chunk chunk = chunksData.get(chunkKey);

        if (chunk == null) {
            return true;
        }

        int localX = (int) Math.floor(globalX) - (chunkX * Chunk.SIZE);
        int localZ = (int) Math.floor(globalZ) - (chunkZ * Chunk.SIZE);
        int localY = (int) Math.floor(globalY);

        // Если мы выше неба или ниже бедрока - там нет блоков
        if (localY < 0 || localY >= Chunk.HEIGHT) {
            return false;
        }

        // Защита индексов от вылета
        localX = Math.max(0, Math.min(Chunk.SIZE - 1, localX));
        localZ = Math.max(0, Math.min(Chunk.SIZE - 1, localZ));

        short block = chunk.getBlock(localX, localY, localZ);

        // Если блок не воздух - значит это стена!
        return Blocks.getBlockType(block).isSolid;
    }

    @Override
    public short getBlock(int globalX, int globalY, int globalZ) {
        int chunkX = (int) Math.floor((float) globalX / Chunk.SIZE);
        int chunkZ = (int) Math.floor((float) globalZ / Chunk.SIZE);
        Chunk chunk = chunksData.get(chunkX + "_" + chunkZ);
        if (chunk == null) return Blocks.AIR;

        int localX = globalX - chunkX * Chunk.SIZE;
        int localZ = globalZ - chunkZ * Chunk.SIZE;
        if (globalY < 0 || globalY >= Chunk.HEIGHT) return Blocks.AIR;

        return chunk.getBlock(localX, globalY, localZ);
    }

    /**
     * Изменяет блок по глобальным координатам и перерисовывает нужные чанки.
     */
    @Override
    public void setBlock(int globalX, int globalY, int globalZ, short blockType) {
        if (globalY < 0 || globalY >= Chunk.HEIGHT) return; // Защита от выхода за пределы высоты

        // 1. Узнаем, в каком чанке находится этот блок
        int chunkX = (int) Math.floor((float) globalX / Chunk.SIZE);
        int chunkZ = (int) Math.floor((float) globalZ / Chunk.SIZE);
        String chunkKey = chunkX + "_" + chunkZ;

        Chunk chunk = chunksData.get(chunkKey);
        if (chunk == null) return; // Чанк еще не загружен

        // 2. Узнаем локальные координаты внутри чанка
        int localX = globalX - (chunkX * Chunk.SIZE);
        int localZ = globalZ - (chunkZ * Chunk.SIZE);

        // 3. Меняем блок в данных
        chunk.setBlock(localX, globalY, localZ, blockType);

        // 4. Перерисовываем сам чанк
        rebuildChunkMesh(chunkX, chunkZ);

        // 5. Проверяем границы. Если сломали блок на краю - перерисовываем соседа!
        if (localX == 0) rebuildChunkMesh(chunkX - 1, chunkZ);
        else if (localX == Chunk.SIZE - 1) rebuildChunkMesh(chunkX + 1, chunkZ);

        if (localZ == 0) rebuildChunkMesh(chunkX, chunkZ - 1);
        else if (localZ == Chunk.SIZE - 1) rebuildChunkMesh(chunkX, chunkZ + 1);
    }

    /**
     * Вспомогательный метод для перерисовки конкретного чанка.
     */
    private void rebuildChunkMesh(int chunkX, int chunkZ) {
        String key = chunkX + "_" + chunkZ;
        Chunk chunk = chunksData.get(key);
        if (chunk == null) return;

        // Удаляем старый меш (3D модель)
        Node oldMesh = chunksMeshes.get(key);
        if (oldMesh != null) {
            oldMesh.removeFromParent();
        }

        // Строим новый меш с учетом обновленных блоков
        Node newMesh = renderer.buildMesh(chunk, defaultMaterial, chunksData);

        // Сохраняем и прикрепляем в мир
        chunksMeshes.put(key, newMesh);
        rootNode.attachChild(newMesh);
    }
}
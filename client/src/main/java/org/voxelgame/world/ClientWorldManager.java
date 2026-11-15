package org.voxelgame.world;

import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import org.voxelgame.blocks.Blocks;
import org.voxelgame.net.GameSession;
import org.voxelgame.proto.BlockDelta;
import org.voxelgame.proto.ChunkDeltaPacket;
import org.voxelgame.renderer.ChunkMeshBuilder;
import org.voxelgame.renderer.ChunkMeshResult;

import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Менеджер мира на стороне клиента с асинхронным построением мешей (Worker Thread Pool).
 * Тяжёлые вычисления процедурной генерации и геометрии вокселей выполняются в пуле фоновых потоков,
 * гарантируя плавный фреймрейт без микрофризов на главном потоке рендеринга.
 */
public class ClientWorldManager implements WorldManager {

    private static final Logger LOG = Logger.getLogger(ClientWorldManager.class.getName());

    private final TerrainGenerator generator;
    private final Node rootNode;
    private final Material defaultMaterial;
    private final WorldConfig config = WorldConfig.overworld();
    private GameSession session;

    // Дальность прорисовки (в чанках)
    private int renderDistance = 3;
    private int unloadDistance = 4;

    // Лимит применения готовых мешей за один кадр рендеринга
    private static final int MAX_MESHES_APPLIED_PER_FRAME = 4;
    private static final int MAX_CHUNKS_UNLOADED_PER_FRAME = 2;

    // Потокобезопасные структуры данных мира
    private final Map<String, Chunk> chunksData = new ConcurrentHashMap<>();
    private final Map<String, Node> chunksMeshes = new ConcurrentHashMap<>();
    private final Map<String, Integer> chunkRevisions = new ConcurrentHashMap<>();
    private final Set<String> buildingChunks = ConcurrentHashMap.newKeySet();
    private final Set<String> deltaRequestedChunks = ConcurrentHashMap.newKeySet();

    // Пул фоновых потоков-воркеров и очередь готовых результатов
    private final ExecutorService meshWorkerPool;
    private final ConcurrentLinkedQueue<ChunkMeshResult> readyMeshes = new ConcurrentLinkedQueue<>();

    // Флаг вычисления Voxel Ambient Occlusion
    private volatile boolean aoEnabled = true;

    public ClientWorldManager(Node rootNode, Material material) {
        this(rootNode, material, 1231123);
    }

    public ClientWorldManager(Node rootNode, Material material, int seed) {
        this.rootNode = rootNode;
        this.defaultMaterial = material;
        this.generator = new TerrainGenerator(seed);

        int workers = Math.max(2, Runtime.getRuntime().availableProcessors() - 1);
        AtomicInteger threadCount = new AtomicInteger(1);
        this.meshWorkerPool = Executors.newFixedThreadPool(workers, r -> {
            Thread t = new Thread(r, "ChunkMeshWorker-" + threadCount.getAndIncrement());
            t.setDaemon(true);
            return t;
        });
        LOG.info("ClientWorldManager initialized with " + workers + " async mesh worker threads.");
    }

    public void setSession(GameSession session) {
        this.session = session;
    }

    @Override
    public WorldConfig getConfig() {
        return config;
    }

    /**
     * Основной метод обновления, вызываемый в каждом кадре рендеринга (simpleUpdate).
     */
    public void update(Vector3f playerPos) {
        int playerChunkX = (int) Math.floor(playerPos.x / Chunk.SIZE);
        int playerChunkZ = (int) Math.floor(playerPos.z / Chunk.SIZE);

        // 1. Асинхронное планирование загрузки новых чанков вокруг игрока
        for (int d = 0; d <= renderDistance; d++) {
            for (int x = playerChunkX - d; x <= playerChunkX + d; x++) {
                for (int z = playerChunkZ - d; z <= playerChunkZ + d; z++) {
                    if (Math.abs(x - playerChunkX) == d || Math.abs(z - playerChunkZ) == d) {
                        String chunkKey = x + "_" + z;
                        if (!chunksData.containsKey(chunkKey) && buildingChunks.add(chunkKey)) {
                            scheduleChunkGenerationAndBuild(x, z, chunkKey);
                        }
                    }
                }
            }
        }

        // 2. Применение готовых мешей в главном потоке jME (подключение геометрии к rootNode)
        int applied = 0;
        ChunkMeshResult result;
        while (applied < MAX_MESHES_APPLIED_PER_FRAME && (result = readyMeshes.poll()) != null) {
            String key = result.chunkX() + "_" + result.chunkZ();
            Integer currentRev = chunkRevisions.get(key);

            // Проверяем, что меш соответствует актуальной ревизии чанка
            if (currentRev != null && currentRev.intValue() == result.revision()) {
                boolean isFirstMesh = !chunksMeshes.containsKey(key);

                Node oldMesh = chunksMeshes.remove(key);
                if (oldMesh != null) {
                    oldMesh.removeFromParent();
                }

                if (result.mesh() != null) {
                    Node chunkNode = new Node("ChunkNode_" + key);
                    Geometry chunkGeometry = new Geometry("ChunkGeo", result.mesh());
                    chunkGeometry.setMaterial(defaultMaterial);
                    chunkNode.attachChild(chunkGeometry);

                    chunkNode.setLocalTranslation(
                            result.chunkX() * Chunk.SIZE,
                            0,
                            result.chunkZ() * Chunk.SIZE
                    );

                    chunksMeshes.put(key, chunkNode);
                    rootNode.attachChild(chunkNode);
                }

                // Запрашиваем дельты с сервера для нового чанка (только один раз)
                if (session != null && deltaRequestedChunks.add(key)) {
                    session.requestChunkDelta(result.chunkX(), result.chunkZ());
                }

                // При первом появлении чанка уведомляем соседей пересчитать стыки
                if (isFirstMesh) {
                    notifyNeighborsToRebuildSeam(result.chunkX(), result.chunkZ());
                }

                applied++;
            }
        }

        // 3. Выгрузка далёких чанков
        int chunksUnloadedThisFrame = 0;
        Iterator<Map.Entry<String, Chunk>> iterator = chunksData.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, Chunk> entry = iterator.next();
            Chunk chunk = entry.getValue();

            int cx = (int) chunk.getPosition().x;
            int cz = (int) chunk.getPosition().z;

            if (Math.abs(cx - playerChunkX) > unloadDistance || Math.abs(cz - playerChunkZ) > unloadDistance) {
                String key = entry.getKey();
                Node chunkMesh = chunksMeshes.remove(key);
                if (chunkMesh != null) {
                    chunkMesh.removeFromParent();
                }
                chunkRevisions.remove(key);
                deltaRequestedChunks.remove(key);
                iterator.remove();

                chunksUnloadedThisFrame++;
                if (chunksUnloadedThisFrame >= MAX_CHUNKS_UNLOADED_PER_FRAME) {
                    break;
                }
            }
        }
    }

    /**
     * Уведомляет соседей о появлении нового чанка, чтобы они пересчитали Culling на стыках.
     */
    private void notifyNeighborsToRebuildSeam(int cx, int cz) {
        rebuildNeighborIfLoaded(cx - 1, cz);
        rebuildNeighborIfLoaded(cx + 1, cz);
        rebuildNeighborIfLoaded(cx, cz - 1);
        rebuildNeighborIfLoaded(cx, cz + 1);
    }

    private void rebuildNeighborIfLoaded(int cx, int cz) {
        String key = cx + "_" + cz;
        if (chunksData.containsKey(key)) {
            scheduleChunkRebuild(cx, cz);
        }
    }

    public boolean isAoEnabled() {
        return aoEnabled;
    }

    /**
     * Включает или выключает Voxel Ambient Occlusion и перерисовывает все чанки мира.
     */
    public void setAoEnabled(boolean enabled) {
        if (this.aoEnabled != enabled) {
            this.aoEnabled = enabled;
            LOG.info("Voxel Ambient Occlusion toggled: " + (enabled ? "ENABLED" : "DISABLED"));
            rebuildAllLoadedChunks();
        }
    }

    /**
     * Инициирует асинхронную перерисовку всех загруженных чанков.
     */
    public void rebuildAllLoadedChunks() {
        for (Chunk chunk : chunksData.values()) {
            int cx = (int) chunk.getPosition().x;
            int cz = (int) chunk.getPosition().z;
            scheduleChunkRebuild(cx, cz);
        }
    }

    /**
     * Планирует генерацию и первичное построение меша чанка в пуле фоновых потоков.
     */
    private void scheduleChunkGenerationAndBuild(int chunkX, int chunkZ, String key) {
        int rev = chunkRevisions.compute(key, (k, v) -> (v == null ? 1 : v + 1));
        meshWorkerPool.submit(() -> {
            try {
                // 1. Создаём и генерируем воксельные данные чанка в фоне
                Chunk chunk = chunksData.computeIfAbsent(key, k -> {
                    Chunk c = new Chunk(new Vector3f(chunkX, 0, chunkZ));
                    generator.generate(c);
                    return c;
                });

                // 2. Строим меш через потокобезопасный threadLocal билдер с учётом AO
                Mesh mesh = ChunkMeshBuilder.threadLocal().generateMesh(chunk, chunksData, aoEnabled);

                // 3. Отправляем в очередь главного потока
                readyMeshes.add(new ChunkMeshResult(chunkX, chunkZ, rev, mesh));
            } catch (Exception e) {
                LOG.log(Level.WARNING, "Error building chunk " + key, e);
            } finally {
                buildingChunks.remove(key);
            }
        });
    }

    /**
     * Планирует асинхронную перерисовку существующего чанка (например, после изменения блока).
     */
    private void scheduleChunkRebuild(int chunkX, int chunkZ) {
        String key = chunkX + "_" + chunkZ;
        Chunk chunk = chunksData.get(key);
        if (chunk == null) return;

        int rev = chunkRevisions.compute(key, (k, v) -> (v == null ? 1 : v + 1));
        meshWorkerPool.submit(() -> {
            try {
                Mesh mesh = ChunkMeshBuilder.threadLocal().generateMesh(chunk, chunksData, aoEnabled);
                readyMeshes.add(new ChunkMeshResult(chunkX, chunkZ, rev, mesh));
            } catch (Exception e) {
                LOG.log(Level.WARNING, "Error rebuilding chunk " + key, e);
            }
        });
    }

    /**
     * Применяет дельту изменённых блоков к сгенерированному чанку
     * и при наличии изменений асинхронно перестраивает его меш.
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
            scheduleChunkRebuild(chunkX, chunkZ);
        }
    }

    public float getHighestBlockY(float globalX, float globalZ) {
        int chunkX = (int) Math.floor(globalX / Chunk.SIZE);
        int chunkZ = (int) Math.floor(globalZ / Chunk.SIZE);
        String chunkKey = chunkX + "_" + chunkZ;
        Chunk chunk = chunksData.get(chunkKey);
        if (chunk == null) return 64f;

        int localX = (int) Math.floor(globalX) - (chunkX * Chunk.SIZE);
        int localZ = (int) Math.floor(globalZ) - (chunkZ * Chunk.SIZE);
        localX = Math.max(0, Math.min(Chunk.SIZE - 1, localX));
        localZ = Math.max(0, Math.min(Chunk.SIZE - 1, localZ));

        int startY = Math.max(0, Math.min(Chunk.HEIGHT - 1, (int) Math.floor(Chunk.HEIGHT - 1)));
        for (int y = startY; y >= 0; y--) {
            if (chunk.getBlock(localX, y, localZ) != Blocks.AIR) {
                return (float) y;
            }
        }
        return 0f;
    }

    @Override
    public boolean isBlockSolid(float globalX, float globalY, float globalZ) {
        int chunkX = (int) Math.floor(globalX / Chunk.SIZE);
        int chunkZ = (int) Math.floor(globalZ / Chunk.SIZE);
        String chunkKey = chunkX + "_" + chunkZ;
        Chunk chunk = chunksData.get(chunkKey);

        if (chunk == null) {
            return true; // Незагруженный чанк считается твёрдым (безопасность физики)
        }

        int localX = (int) Math.floor(globalX) - (chunkX * Chunk.SIZE);
        int localZ = (int) Math.floor(globalZ) - (chunkZ * Chunk.SIZE);
        int localY = (int) Math.floor(globalY);

        if (localY < 0 || localY >= Chunk.HEIGHT) {
            return false;
        }

        localX = Math.max(0, Math.min(Chunk.SIZE - 1, localX));
        localZ = Math.max(0, Math.min(Chunk.SIZE - 1, localZ));
        short block = chunk.getBlock(localX, localY, localZ);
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

    @Override
    public void setBlock(int globalX, int globalY, int globalZ, short blockType) {
        if (globalY < 0 || globalY >= Chunk.HEIGHT) return;

        int chunkX = (int) Math.floor((float) globalX / Chunk.SIZE);
        int chunkZ = (int) Math.floor((float) globalZ / Chunk.SIZE);
        String chunkKey = chunkX + "_" + chunkZ;

        Chunk chunk = chunksData.get(chunkKey);
        if (chunk == null) return;

        int localX = globalX - (chunkX * Chunk.SIZE);
        int localZ = globalZ - (chunkZ * Chunk.SIZE);

        chunk.setBlock(localX, globalY, localZ, blockType);

        // Асинхронно перестраиваем сам чанк и при необходимости соседей на стыках
        scheduleChunkRebuild(chunkX, chunkZ);

        if (localX == 0) scheduleChunkRebuild(chunkX - 1, chunkZ);
        else if (localX == Chunk.SIZE - 1) scheduleChunkRebuild(chunkX + 1, chunkZ);

        if (localZ == 0) scheduleChunkRebuild(chunkX, chunkZ - 1);
        else if (localZ == Chunk.SIZE - 1) scheduleChunkRebuild(chunkX, chunkZ + 1);
    }

    public void cleanup() {
        meshWorkerPool.shutdownNow();
    }

    public Map<String, Chunk> getChunksData() {
        return chunksData;
    }

    public Map<String, Node> getChunksMeshes() {
        return chunksMeshes;
    }
}

package org.voxelgame.world;

import com.jme3.math.Vector3f;
import org.voxelgame.blocks.Blocks;
import org.voxelgame.proto.BlockDelta;
import org.voxelgame.proto.ChunkDeltaPacket;
import org.voxelgame.world.storage.InMemoryWorldStorage;
import org.voxelgame.world.storage.WorldMetadata;
import org.voxelgame.world.storage.WorldStorage;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

public class ServerWorldManager implements WorldManager {

    private static final Logger LOG = Logger.getLogger(ServerWorldManager.class.getName());

    private final TerrainGenerator generator;
    private final WorldConfig config;
    private final WorldStorage storage;
    private final Map<String, Chunk> chunks = new ConcurrentHashMap<>();
    private final Map<String, Map<Integer, Short>> chunkModifications = new ConcurrentHashMap<>();
    private final Set<String> dirtyChunks = ConcurrentHashMap.newKeySet();
    private BlockChangeListener blockChangeListener;

    public ServerWorldManager(WorldConfig config, int seed) {
        this(config, seed, new InMemoryWorldStorage(seed));
    }

    public ServerWorldManager(WorldConfig config, int seed, WorldStorage storage) {
        this.config = config;
        this.storage = storage != null ? storage : new InMemoryWorldStorage(seed);

        try {
            this.storage.init();
            WorldMetadata meta = this.storage.loadMetadata();
            if (meta == null) {
                meta = new WorldMetadata(seed, "World");
                this.storage.saveMetadata(meta);
            }
            this.generator = new TerrainGenerator(meta.getSeed());

            // Загружаем сохранённые изменения чанков
            Map<String, Map<Integer, Short>> loaded = this.storage.loadAllChunks();
            if (loaded != null) {
                for (Map.Entry<String, Map<Integer, Short>> e : loaded.entrySet()) {
                    this.chunkModifications.put(e.getKey(), new ConcurrentHashMap<>(e.getValue()));
                }
            }
            if (!this.chunkModifications.isEmpty()) {
                LOG.info("Loaded " + this.chunkModifications.size() + " modified chunk(s) from storage.");
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to initialize world storage", e);
        }
    }

    /** Ленивая генерация: чанк создаётся при первом обращении. */
    public Chunk getOrGenerateChunk(int chunkX, int chunkZ) {
        String key = chunkX + "_" + chunkZ;
        return chunks.computeIfAbsent(key, k -> {
            Chunk chunk = new Chunk(new Vector3f(chunkX, 0, chunkZ));
            generator.generate(chunk);

            // Применяем сохранённые модификации (из памяти или загруженные из хранилища)
            Map<Integer, Short> mods = chunkModifications.get(key);
            if (mods != null && !mods.isEmpty()) {
                for (Map.Entry<Integer, Short> entry : mods.entrySet()) {
                    int packed = entry.getKey();
                    int lx = (packed >> 4) & 0xF;
                    int ly = (packed >> 8) & 0xFF;
                    int lz = packed & 0xF;
                    chunk.setBlock(lx, ly, lz, entry.getValue());
                }
            }

            return chunk;
        });
    }

    @Override
    public boolean isBlockSolid(float gx, float gy, float gz) {
        int chunkX = (int) Math.floor(gx / Chunk.SIZE);
        int chunkZ = (int) Math.floor(gz / Chunk.SIZE);
        Chunk chunk = getOrGenerateChunk(chunkX, chunkZ);  // незагруженный чанк = твёрдый (безопасность физики)

        int localX = (int) Math.floor(gx) - chunkX * Chunk.SIZE;
        int localZ = (int) Math.floor(gz) - chunkZ * Chunk.SIZE;
        int localY = (int) Math.floor(gy);
        if (localY < 0 || localY >= Chunk.HEIGHT) return false;

        short block = chunk.getBlock(localX, localY, localZ);
        return Blocks.getBlockType(block).isSolid;
    }

    @Override
    public short getBlock(int gx, int gy, int gz) {
        if (gy < 0 || gy >= Chunk.HEIGHT) return Blocks.AIR;
        int chunkX = Math.floorDiv(gx, Chunk.SIZE);
        int chunkZ = Math.floorDiv(gz, Chunk.SIZE);
        Chunk chunk = getOrGenerateChunk(chunkX, chunkZ);
        return chunk.getBlock(Math.floorMod(gx, Chunk.SIZE), gy, Math.floorMod(gz, Chunk.SIZE));
    }

    public void setBlockChangeListener(BlockChangeListener listener) {
        this.blockChangeListener = listener;
    }

    @Override
    public void setBlock(int gx, int gy, int gz, short blockType) {
        if (gy < 0 || gy >= Chunk.HEIGHT) return;
        int chunkX = Math.floorDiv(gx, Chunk.SIZE);
        int chunkZ = Math.floorDiv(gz, Chunk.SIZE);
        Chunk chunk = getOrGenerateChunk(chunkX, chunkZ);
        int localX = Math.floorMod(gx, Chunk.SIZE);
        int localZ = Math.floorMod(gz, Chunk.SIZE);
        short current = chunk.getBlock(localX, gy, localZ);
        if (current == blockType) return;
        chunk.setBlock(localX, gy, localZ, blockType);

        // Сохраняем модификацию чанка для синхронизации новых игроков и персистентности
        int packed = (gy << 8) | (localX << 4) | localZ;
        String key = chunkX + "_" + chunkZ;
        chunkModifications.computeIfAbsent(key, k -> new ConcurrentHashMap<>())
                .put(packed, blockType);
        dirtyChunks.add(key);

        if (blockChangeListener != null) {
            blockChangeListener.onBlockChanged(gx, gy, gz, blockType);
        }
    }

    /**
     * Сохраняет все изменённые чанки и метаданные на диск/хранилище.
     */
    public synchronized void save() {
        if (dirtyChunks.isEmpty()) return;

        int savedCount = dirtyChunks.size();
        for (String key : dirtyChunks) {
            int underscore = key.lastIndexOf('_');
            if (underscore > 0) {
                int cx = Integer.parseInt(key.substring(0, underscore));
                int cz = Integer.parseInt(key.substring(underscore + 1));
                Map<Integer, Short> mods = chunkModifications.get(key);
                try {
                    storage.saveChunk(cx, cz, mods);
                } catch (Exception e) {
                    LOG.log(Level.WARNING, "Failed to save chunk " + key, e);
                }
            }
        }
        dirtyChunks.clear();
        LOG.info("Saved " + savedCount + " modified chunk(s) to storage.");

        try {
            WorldMetadata meta = storage.loadMetadata();
            if (meta != null) {
                meta.setLastSavedAt(System.currentTimeMillis());
                storage.saveMetadata(meta);
            }
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Failed to update world metadata", e);
        }
    }

    public WorldStorage getStorage() {
        return storage;
    }

    /**
     * Возвращает пакет с модификациями блоков для указанного чанка,
     * либо null, если в данном чанке ничего не менялось.
     */
    public ChunkDeltaPacket getChunkDeltaPacket(int chunkX, int chunkZ) {
        String key = chunkX + "_" + chunkZ;
        Map<Integer, Short> mods = chunkModifications.get(key);
        if (mods == null || mods.isEmpty()) {
            return null;
        }

        ChunkDeltaPacket.Builder builder = ChunkDeltaPacket.newBuilder()
                .setChunkX(chunkX)
                .setChunkZ(chunkZ);

        for (Map.Entry<Integer, Short> entry : mods.entrySet()) {
            int packed = entry.getKey();
            int lx = (packed >> 4) & 0xF;
            int ly = (packed >> 8) & 0xFF;
            int lz = packed & 0xF;
            builder.addDeltas(BlockDelta.newBuilder()
                    .setLocalX(lx)
                    .setY(ly)
                    .setLocalZ(lz)
                    .setBlockType(entry.getValue())
                    .build());
        }

        return builder.build();
    }

    @Override
    public WorldConfig getConfig() {
        return config;
    }

    /** Высота поверхности — для корректного спавна. */
    public float getHighestBlockY(float gx, float gz) {
        int chunkX = (int) Math.floor(gx / Chunk.SIZE);
        int chunkZ = (int) Math.floor(gz / Chunk.SIZE);
        Chunk chunk = getOrGenerateChunk(chunkX, chunkZ);
        int localX = Math.floorMod((int) gx, Chunk.SIZE);
        int localZ = Math.floorMod((int) gz, Chunk.SIZE);
        for (int y = Chunk.HEIGHT - 1; y >= 0; y--) {
            if (chunk.getBlock(localX, y, localZ) != Blocks.AIR) return y;
        }
        return 0;
    }
}
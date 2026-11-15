package org.voxelgame.world;

import com.jme3.math.Vector3f;
import org.voxelgame.blocks.Blocks;
import org.voxelgame.proto.BlockDelta;
import org.voxelgame.proto.ChunkDeltaPacket;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ServerWorldManager implements WorldManager {

    private final TerrainGenerator generator;
    private final WorldConfig config;
    private final Map<String, Chunk> chunks = new ConcurrentHashMap<>();
    private final Map<String, Map<Integer, Short>> chunkModifications = new ConcurrentHashMap<>();
    private BlockChangeListener blockChangeListener;

    public ServerWorldManager(WorldConfig config, int seed) {
        this.config = config;
        this.generator = new TerrainGenerator(seed);
    }

    /** Ленивая генерация: чанк создаётся при первом обращении. */
    public Chunk getOrGenerateChunk(int chunkX, int chunkZ) {
        String key = chunkX + "_" + chunkZ;
        return chunks.computeIfAbsent(key, k -> {
            Chunk chunk = new Chunk(new Vector3f(chunkX, 0, chunkZ));
            generator.generate(chunk);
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

        // Сохраняем модификацию чанка для синхронизации новых игроков
        int packed = (gy << 8) | (localX << 4) | localZ;
        chunkModifications.computeIfAbsent(chunkX + "_" + chunkZ, k -> new ConcurrentHashMap<>())
                .put(packed, blockType);

        if (blockChangeListener != null) {
            blockChangeListener.onBlockChanged(gx, gy, gz, blockType);
        }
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
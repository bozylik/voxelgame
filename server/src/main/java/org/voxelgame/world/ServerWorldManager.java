package org.voxelgame.world;

import com.jme3.math.Vector3f;
import org.voxelgame.blocks.Blocks;

import java.util.HashMap;
import java.util.Map;

public class ServerWorldManager implements WorldManager {

    private final TerrainGenerator generator;
    private final WorldConfig config;
    private final Map<String, Chunk> chunks = new HashMap<>();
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
        int chunkX = Math.floorDiv(gx, Chunk.SIZE);
        int chunkZ = Math.floorDiv(gz, Chunk.SIZE);
        Chunk chunk = chunks.get(chunkX + "_" + chunkZ);
        if (chunk == null || gy < 0 || gy >= Chunk.HEIGHT) return Blocks.AIR;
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
        Chunk chunk = chunks.get(chunkX + "_" + chunkZ);
        if (chunk == null) return;
        short current = chunk.getBlock(Math.floorMod(gx, Chunk.SIZE), gy, Math.floorMod(gz, Chunk.SIZE));
        if (current == blockType) return;
        chunk.setBlock(Math.floorMod(gx, Chunk.SIZE), gy, Math.floorMod(gz, Chunk.SIZE), blockType);
        if (blockChangeListener != null) {
            blockChangeListener.onBlockChanged(gx, gy, gz, blockType);
        }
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
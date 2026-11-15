package org.voxelgame.world.storage;

import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Хранилище мира в оперативной памяти (для тестов и временных сессий).
 */
public class InMemoryWorldStorage implements WorldStorage {

    private WorldMetadata metadata;
    private final Map<String, Map<Integer, Short>> chunks = new ConcurrentHashMap<>();

    public InMemoryWorldStorage() {
        this.metadata = null;
    }

    public InMemoryWorldStorage(int seed) {
        this.metadata = new WorldMetadata(seed, "InMemoryWorld");
    }

    @Override
    public void init() throws IOException {}

    @Override
    public WorldMetadata loadMetadata() throws IOException {
        return metadata;
    }

    @Override
    public void saveMetadata(WorldMetadata metadata) throws IOException {
        this.metadata = metadata;
    }

    @Override
    public void saveChunk(int chunkX, int chunkZ, Map<Integer, Short> modifications) throws IOException {
        String key = chunkX + "_" + chunkZ;
        if (modifications == null || modifications.isEmpty()) {
            chunks.remove(key);
        } else {
            chunks.put(key, new ConcurrentHashMap<>(modifications));
        }
    }

    @Override
    public Map<Integer, Short> loadChunk(int chunkX, int chunkZ) throws IOException {
        String key = chunkX + "_" + chunkZ;
        Map<Integer, Short> mods = chunks.get(key);
        return mods != null ? new HashMap<>(mods) : Collections.emptyMap();
    }

    @Override
    public Map<String, Map<Integer, Short>> loadAllChunks() throws IOException {
        Map<String, Map<Integer, Short>> result = new HashMap<>();
        for (Map.Entry<String, Map<Integer, Short>> e : chunks.entrySet()) {
            result.put(e.getKey(), new HashMap<>(e.getValue()));
        }
        return result;
    }

    @Override
    public void saveAll(Map<String, Map<Integer, Short>> allModifications) throws IOException {
        chunks.clear();
        if (allModifications != null) {
            for (Map.Entry<String, Map<Integer, Short>> e : allModifications.entrySet()) {
                chunks.put(e.getKey(), new ConcurrentHashMap<>(e.getValue()));
            }
        }
    }

    @Override
    public boolean hasChunk(int chunkX, int chunkZ) {
        return chunks.containsKey(chunkX + "_" + chunkZ);
    }
}

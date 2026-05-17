package org.voxelgame.world;

import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import org.voxelgame.renderer.ChunkRenderer;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

public class WorldManager {
    private TerrainGenerator generator;
    private ChunkRenderer renderer;
    private Node rootNode;
    private Material defaultMaterial;

    // Дальность прорисовки (в чанках)
    private int renderDistance = 12;
    private int unloadDistance = 14;
    // Максимальное количество чанков для загрузки в одном кадре
    private static final int MAX_CHUNKS_LOADED_PER_FRAME = 1;
    // Максимальное количество чанков для удаления в одном кадре
    private static final int MAX_CHUNKS_UNLOADED_PER_FRAME = 2; 

    // Наша база данных мира. Ключ - строковые координаты (например "1_5"), Значение - Чанк
    private Map<String, Chunk> chunksData = new HashMap<>();
    private Map<String, Node> chunksMeshes = new HashMap<>();

    public WorldManager(Node rootNode, Material material) {
        this.rootNode = rootNode;
        this.defaultMaterial = material;
        this.generator = new TerrainGenerator(12345);
        this.renderer = new ChunkRenderer();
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
    }
}
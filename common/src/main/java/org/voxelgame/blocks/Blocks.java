package org.voxelgame.blocks;

import java.util.HashMap;
import java.util.Map;

/**
 * Registry of fundamental block IDs used in the game.
 */
public class Blocks {
    public static final short AIR = 0;
    public static final short DIRT = 1;
    public static final short GRASS = 2;
    public static final short STONE = 3;
    public static final short SAND = 4;

    private static final Map<Short, BlockType> registry = new HashMap<>();

    static {
        // Воздуху текстуры не нужны, ставим 0,0
        registry.put(AIR, new BlockType(AIR, "Air", false, 0, 0));

        // Простые блоки (одна текстура со всех сторон)
        registry.put(DIRT, new BlockType(DIRT, "Dirt", true, 0, 0));
        registry.put(STONE, new BlockType(STONE, "Stone", true, 1, 0));

        // ДОБАВЛЯЕМ ПЕСОК (Пусть он будет на 2-й ячейке по X)
        registry.put(SAND, new BlockType(SAND, "Sand", true, 2, 0));

        // Сложный блок: Трава (используем второй конструктор с массивами!)
        registry.put(GRASS, new BlockType(GRASS, "Grass", true,
                new int[]{3, 0}, // Top (чисто зеленая)
                new int[]{4, 0}, // Side (переходная)
                new int[]{0, 0}  // Bottom (земля)
        ));
    }

    public static BlockType getBlockType(short id) {
        return registry.get(id);
    }
}
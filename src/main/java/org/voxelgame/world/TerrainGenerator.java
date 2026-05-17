package org.voxelgame.world;

import org.voxelgame.blocks.Blocks;
import org.voxelgame.utils.FastNoiseLite;

/**
 * Полностью переработанный генератор рельефа.
 *
 * Архитектура:
 *  1. Continentalness  — определяет, суша это или океан (очень крупный масштаб)
 *  2. Erosion          — определяет, насколько «сглажен» рельеф (горы vs равнины)
 *  3. PV (Peaks&Valleys) — финальные пики и долины поверх erosion
 *  4. Domain Warp      — деформирует координаты перед сэмплингом → убирает решёточный артефакт
 *  5. Cave Noise (3D)  — два слоя 3D-шума, перемноженных → «червячные» пещеры
 *  6. Spline mapping   — вместо линейного сложения используем кривые, как в MC 1.18+
 */
public class TerrainGenerator {

    // ── Поверхностные шумы (2D) ────────────────────────────────────────────
    private final FastNoiseLite continentalNoise;   // Суша / океан
    private final FastNoiseLite erosionNoise;       // Горы / равнины
    private final FastNoiseLite pvNoise;            // Пики и долины
    private final FastNoiseLite warpX;              // Domain warp по X
    private final FastNoiseLite warpZ;              // Domain warp по Z

    // ── Пещерные шумы (3D) ─────────────────────────────────────────────────
    private final FastNoiseLite cave1;
    private final FastNoiseLite cave2;

    // ── Константы ──────────────────────────────────────────────────────────
    private static final int   SEA_LEVEL        = 60;
    private static final int   SNOW_LEVEL       = 100;   // выше — снег/камень
    private static final float CAVE_THRESHOLD   = 0.18f; // порог для пещер
    private static final int   CAVE_MIN_Y       = 5;
    private static final int   CAVE_MAX_Y       = 55;

    public TerrainGenerator(int seed) {

        // Континентальность: очень крупный масштаб, плавные переходы
        continentalNoise = make(seed,     FastNoiseLite.NoiseType.OpenSimplex2, FastNoiseLite.FractalType.FBm, 4, 2.0f, 0.5f);
        // Эрозия: средний масштаб
        erosionNoise     = make(seed + 1, FastNoiseLite.NoiseType.OpenSimplex2, FastNoiseLite.FractalType.FBm, 3, 2.0f, 0.5f);
        // Пики и долины: используем Ridged для острых хребтов
        pvNoise          = make(seed + 2, FastNoiseLite.NoiseType.OpenSimplex2, FastNoiseLite.FractalType.Ridged, 3, 2.0f, 0.5f);
        // Warp-шумы (без фракталов, просто основной шум)
        warpX            = make(seed + 3, FastNoiseLite.NoiseType.OpenSimplex2, FastNoiseLite.FractalType.None, 1, 2.0f, 0.5f);
        warpZ            = make(seed + 4, FastNoiseLite.NoiseType.OpenSimplex2, FastNoiseLite.FractalType.None, 1, 2.0f, 0.5f);
        // Пещеры
        cave1            = make(seed + 5, FastNoiseLite.NoiseType.OpenSimplex2, FastNoiseLite.FractalType.None, 1, 2.0f, 0.5f);
        cave2            = make(seed + 6, FastNoiseLite.NoiseType.OpenSimplex2, FastNoiseLite.FractalType.None, 1, 2.0f, 0.5f);
    }

    // ── Публичный метод ────────────────────────────────────────────────────

    public void generate(Chunk chunk) {
        float chunkX = chunk.getPosition().x * Chunk.SIZE;
        float chunkZ = chunk.getPosition().z * Chunk.SIZE;

        for (int x = 0; x < Chunk.SIZE; x++) {
            for (int z = 0; z < Chunk.SIZE; z++) {

                float gx = x + chunkX;
                float gz = z + chunkZ;

                // 1. Domain Warp — смещаем координаты для «органичного» вида
                float warpStrength = 15f;
                float wx = gx + warpX.GetNoise(gx * 0.01f, gz * 0.01f) * warpStrength;
                float wz = gz + warpZ.GetNoise(gx * 0.01f + 100f, gz * 0.01f + 100f) * warpStrength;

                // 2. Сэмплируем три базовых слоя (значения примерно в [-1, 1])
                float c  = continentalNoise.GetNoise(wx * 0.003f, wz * 0.003f);
                float e  = erosionNoise.GetNoise    (wx * 0.008f, wz * 0.008f);
                float pv = pvNoise.GetNoise         (wx * 0.015f, wz * 0.015f);

                // 3. Spline-маппинг → итоговая высота
                int targetHeight = computeHeight(c, e, pv);

                // 4. Заполняем колонку блоками
                fillColumn(chunk, x, z, (int)gx, (int)gz, targetHeight, c);
            }
        }
    }

    // ── Вычисление высоты через «сплайны» ─────────────────────────────────

    /**
     * Имитация Minecraft 1.18 spline-системы через простые кривые.
     */
    private int computeHeight(float c, float e, float pv) {

        // A. Базовая высота из континентальности (крупная форма рельефа)
        float baseHeight = continentalSpline(c);

        // B. Горный усилитель: чем ниже erosion и выше c, тем выше горы
        float mountainFactor = 0f;
        if (c > 0.0f) {
            float cFactor = clamp01(c / 0.6f);
            float eFactor = clamp01((-e + 0.2f) / 0.8f);
            mountainFactor = cFactor * eFactor;
        }

        // C. Пики: Ridged шум даёт острые хребты. Значение из [-1..1] переводим в [0..1]
        float pvNorm = clamp01((pv + 1f) / 2f);
        float peakBonus = pvNorm * pvNorm * mountainFactor * 30f;

        // D. Равнинное сглаживание: при высокой эрозии сплющиваем рельеф
        float flatFactor = clamp01((e - 0.1f) / 0.6f);
        float result = lerp(baseHeight + peakBonus, SEA_LEVEL + 5f, flatFactor * clamp01(c + 0.2f));

        return clamp((int) result, 1, Chunk.HEIGHT - 1);
    }

    /**
     * Кривая: continentalness → базовая высота.
     */
    private float continentalSpline(float c) {
        if (c < -0.4f)  return lerp(30f, 45f,  (c + 1.0f) / 0.6f);
        if (c < 0.0f)   return lerp(45f, 60f,  (c + 0.4f) / 0.4f);
        if (c < 0.4f)   return lerp(60f, 70f,  c / 0.4f);
        if (c < 0.7f)   return lerp(70f, 85f,  (c - 0.4f) / 0.3f);
        return               lerp(85f, 110f, (c - 0.7f) / 0.3f);
    }

    // ── Заполнение колонки ─────────────────────────────────────────────────

    private void fillColumn(Chunk chunk, int x, int z, int gx, int gz, int surfaceY, float continentalness) {
        int maxY = Math.max(surfaceY, SEA_LEVEL);
        for (int y = 0; y <= maxY; y++) {

            // Бедрок на самом дне
            if (y == 0) {
                chunk.setBlock(x, y, z, Blocks.STONE);
                continue;
            }

            if (y <= surfaceY) {
                // Под поверхностью — проверяем, не пещера ли здесь
                if (isCave(gx, y, gz)) {
                    continue; // Оставляем воздух
                }

                // Твёрдые блоки
                if (y < surfaceY - 3) {
                    chunk.setBlock(x, y, z, Blocks.STONE);
                } else if (y < surfaceY) {
                    chunk.setBlock(x, y, z, Blocks.DIRT);
                } else {
                    // Поверхностный блок
                    chunk.setBlock(x, y, z, (short) surfaceBlock(surfaceY, continentalness));
                }
            } else {
                // Вода (пока нет блока воды, просто оставляем закомментированным)
                // if (y <= SEA_LEVEL) {
                //     chunk.setBlock(x, y, z, Blocks.WATER);
                // }
            }
        }
    }

    /**
     * Какой блок ставить на поверхность.
     */
    private int surfaceBlock(int y, float c) {
        if (y <= SEA_LEVEL + 2 && c < 0.0f) {
            return Blocks.SAND;
        }
        if (y >= SNOW_LEVEL) {
            return Blocks.STONE; // Можно заменить на снег
        }
        return Blocks.GRASS;
    }

    // ── Пещеры ─────────────────────────────────────────────────────────────

    private boolean isCave(int gx, int gy, int gz) {
        if (gy <= CAVE_MIN_Y || gy >= CAVE_MAX_Y) return false;

        float scale = 0.05f;
        float v1 = cave1.GetNoise(gx * scale, gy * scale * 1.5f, gz * scale);
        float v2 = cave2.GetNoise(gx * scale + 317f, gy * scale * 1.5f + 317f, gz * scale + 317f);

        float cave = v1 * v1 + v2 * v2;

        float ceilFade = 1f - clamp01((gy - (CAVE_MAX_Y - 12)) / 12f);
        float threshold = CAVE_THRESHOLD * ceilFade;

        return cave < threshold;
    }

    // ── Утилиты ────────────────────────────────────────────────────────────

    private static FastNoiseLite make(int seed, FastNoiseLite.NoiseType type,
                                      FastNoiseLite.FractalType fractal,
                                      int octaves, float lacunarity, float gain) {
        FastNoiseLite n = new FastNoiseLite(seed);
        // Устанавливаем частоту 1.0, чтобы наши множители (0.003f и т.д.) работали как задумано,
        // иначе по умолчанию они умножались бы еще на 0.01, делая рельеф абсолютно плоским
        n.SetFrequency(1.0f);
        n.SetNoiseType(type);
        n.SetFractalType(fractal);
        n.SetFractalOctaves(octaves);
        n.SetFractalLacunarity(lacunarity);
        n.SetFractalGain(gain);
        return n;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
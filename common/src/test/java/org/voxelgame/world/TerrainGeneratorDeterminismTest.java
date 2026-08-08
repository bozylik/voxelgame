package org.voxelgame.world;

import com.jme3.math.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class TerrainGeneratorDeterminismTest {

    /** Один seed, два независимых генератора — миры обязаны совпасть поблочно. */
    @Test
    void sameSeedProducesIdenticalChunks() {
        int seed = 1231123;
        for (int cx = -1; cx <= 1; cx++) {
            for (int cz = -1; cz <= 1; cz++) {
                Chunk a = generate(seed, cx, cz);
                Chunk b = generate(seed, cx, cz);
                assertEquals(a.checksum(), b.checksum(),
                        "Чанк (" + cx + "," + cz + ") недетерминирован при одном seed");
            }
        }
    }

    /** Разные seed — разные миры (генератор реально использует seed). */
    @Test
    void differentSeedsProduceDifferentChunks() {
        Chunk a = generate(1, 0, 0);
        Chunk b = generate(2, 0, 0);
        assertNotEquals(a.checksum(), b.checksum(),
                "Разные seed дали одинаковый мир — генератор игнорирует seed");
    }

    private Chunk generate(int seed, int cx, int cz) {
        TerrainGenerator g = new TerrainGenerator(seed);
        Chunk c = new Chunk(new Vector3f(cx, 0, cz));
        g.generate(c);
        return c;
    }
}
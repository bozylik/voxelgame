package org.voxelgame.aoi;

import org.junit.jupiter.api.Test;
import org.voxelgame.player.PlayerState;

import static org.junit.jupiter.api.Assertions.*;

class AoiManagerTest {

    @Test
    void testPlayerWithinAoiRadius() {
        AoiManager aoi = new AoiManager(80.0f, 96.0f);

        PlayerState observer = new PlayerState();
        observer.setPosition(0, 50, 0);

        PlayerState nearby = new PlayerState();
        nearby.setPosition(30, 50, 40); // Расстояние = sqrt(900 + 1600) = 50 <= 80

        assertTrue(aoi.isInterestedInPlayer(observer, nearby));
    }

    @Test
    void testPlayerOutsideAoiRadius() {
        AoiManager aoi = new AoiManager(80.0f, 96.0f);

        PlayerState observer = new PlayerState();
        observer.setPosition(0, 50, 0);

        PlayerState distant = new PlayerState();
        distant.setPosition(70, 50, 70); // Расстояние = sqrt(4900 + 4900) ≈ 98.99 > 80

        assertFalse(aoi.isInterestedInPlayer(observer, distant));
    }

    @Test
    void testVerticalDifferenceDoesNotAffectAoi() {
        AoiManager aoi = new AoiManager(80.0f, 96.0f);

        PlayerState observer = new PlayerState();
        observer.setPosition(0, 10, 0);

        PlayerState cliffPlayer = new PlayerState();
        cliffPlayer.setPosition(0, 150, 0); // Большая разница по высоте, но в той же точке по XZ

        assertTrue(aoi.isInterestedInPlayer(observer, cliffPlayer),
                "Players with same horizontal coordinates must be mutually visible regardless of height");
    }

    @Test
    void testBlockAoiFiltering() {
        AoiManager aoi = new AoiManager(80.0f, 96.0f);

        PlayerState observer = new PlayerState();
        observer.setPosition(100, 50, 100);

        // Блок в 20 блоках от наблюдателя
        assertTrue(aoi.isInterestedInBlock(observer, 120, 50, 100));

        // Блок в 200 блоках от наблюдателя
        assertFalse(aoi.isInterestedInBlock(observer, 300, 50, 100));
    }
}

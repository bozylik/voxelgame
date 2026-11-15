package org.voxelgame.aoi;

import org.voxelgame.player.PlayerState;

/**
 * Менеджер зоны интереса (Area of Interest, AOI).
 * Фильтрует сетевой трафик, гарантируя, что клиенты получают обновления
 * позиций других игроков и событий изменения блоков только в пределах радиуса видимости.
 */
public class AoiManager {

    /** Радиус видимости других игроков по умолчанию (в блоках, ~5 чанков). */
    public static final float DEFAULT_PLAYER_RADIUS = 80.0f;

    /** Радиус актуальности событий изменения блоков по умолчанию (в блоках, ~6 чанков). */
    public static final float DEFAULT_BLOCK_RADIUS = 96.0f;

    private final float playerRadius;
    private final float playerRadiusSq;
    private final float blockRadius;
    private final float blockRadiusSq;

    public AoiManager() {
        this(DEFAULT_PLAYER_RADIUS, DEFAULT_BLOCK_RADIUS);
    }

    public AoiManager(float playerRadius, float blockRadius) {
        this.playerRadius = playerRadius;
        this.playerRadiusSq = playerRadius * playerRadius;
        this.blockRadius = blockRadius;
        this.blockRadiusSq = blockRadius * blockRadius;
    }

    /**
     * Проверяет, находится ли целевой игрок (target) в зоне интереса наблюдателя (observer).
     * Используется 2D-расстояние (XZ), чтобы перепады высот (горы/пещеры) не приводили к мерцанию видимости.
     */
    public boolean isInterestedInPlayer(PlayerState observer, PlayerState target) {
        if (observer == null || target == null) return false;

        float dx = observer.getX() - target.getX();
        float dz = observer.getZ() - target.getZ();
        return (dx * dx + dz * dz) <= playerRadiusSq;
    }

    /**
     * Проверяет, находится ли блок с координатами (blockX, blockY, blockZ)
     * в зоне интереса наблюдателя (observer).
     */
    public boolean isInterestedInBlock(PlayerState observer, int blockX, int blockY, int blockZ) {
        if (observer == null) return false;

        float dx = observer.getX() - (blockX + 0.5f);
        float dz = observer.getZ() - (blockZ + 0.5f);
        return (dx * dx + dz * dz) <= blockRadiusSq;
    }

    public float getPlayerRadius() {
        return playerRadius;
    }

    public float getBlockRadius() {
        return blockRadius;
    }
}

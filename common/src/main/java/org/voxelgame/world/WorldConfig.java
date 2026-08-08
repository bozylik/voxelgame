package org.voxelgame.world;

/**
 * Параметры симуляции, зависящие от мира/измерения.
 * Не зависят от jME3. Одинаковы на клиенте и сервере.
 */
public class WorldConfig {

    public float gravity        = 28.0f;   // ускорение свободного падения
    public float maxFallSpeed   = -50.0f;  // предел скорости падения
    public float speedMultiplier = 1.0f;   // множитель скорости (вода=0.6, спринт-зона=1.5)
    public float jumpMultiplier  = 1.0f;   // множитель силы прыжка
    public boolean hasGravity    = true;   // false → невесомость

    // ─── Пресеты ───────────────────────────────────────────────
    public static WorldConfig overworld() {
        return new WorldConfig();
    }

    public static WorldConfig space() {
        WorldConfig c = new WorldConfig();
        c.hasGravity = false;
        c.jumpMultiplier = 3.0f;
        return c;
    }

    public static WorldConfig underwater() {
        WorldConfig c = new WorldConfig();
        c.gravity = 8.0f;
        c.maxFallSpeed = -5.0f;
        c.speedMultiplier = 0.6f;
        c.jumpMultiplier = 1.4f;
        return c;
    }
}
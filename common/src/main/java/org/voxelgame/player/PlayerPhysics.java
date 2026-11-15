package org.voxelgame.player;

import com.jme3.math.FastMath;
import org.voxelgame.world.WorldConfig;
import org.voxelgame.world.WorldManager;

/**
 * Детерминированная физика игрока. Работает с PlayerState + WorldManager.
 * Не знает о Camera, InputManager, Node.
 *
 * Параметры симуляции (гравитация, множители) берутся из WorldConfig мира,
 * параметры игрока (скорость, сила прыжка, хитбокс) — из PlayerState.
 * Один и тот же код выполняется на клиенте (предсказание) и на сервере (авторитет).
 */
public class PlayerPhysics {

    /** Микрозазор для предотвращения залипания на границах блоков. */
    private static final float EPSILON = 0.001f;

    /** Зонд для проверки опоры под ногами. Заметно больше EPSILON, иначе
     *  сжатие хитбокса в checkCollision компенсирует зонд и onGround будет осциллировать. */
    private static final float GROUND_PROBE = 0.05f;

    public static void step(PlayerState state, InputCommand cmd, WorldManager world) {
        WorldConfig config = world.getConfig();   // параметры мира
        float tpf = cmd.tpf;
        float r = state.getRadius();
        float h = state.getHalfHeight();

        // ─── Горизонталь (скорость игрока × множитель мира) ────
        float dirX = 0, dirZ = 0;
        if (cmd.forward)  { dirX += cmd.camDirX;  dirZ += cmd.camDirZ;  }
        if (cmd.backward) { dirX -= cmd.camDirX;  dirZ -= cmd.camDirZ;  }
        if (cmd.left)     { dirX += cmd.camLeftX; dirZ += cmd.camLeftZ; }
        if (cmd.right)    { dirX -= cmd.camLeftX; dirZ -= cmd.camLeftZ; }

        float len = FastMath.sqrt(dirX * dirX + dirZ * dirZ);
        if (len > 0) { dirX /= len; dirZ /= len; }

        float speed = state.getWalkSpeed() * config.speedMultiplier;   // × множитель мира
        float dx = dirX * speed * tpf;
        float dz = dirZ * speed * tpf;

        // ─── Вертикаль (гравитация/прыжок из конфига) ──────────
        float vy = state.getVy();
        if (state.isOnGround()) {
            vy = 0f;
            if (cmd.jump) {
                vy = state.getJumpForce() * config.jumpMultiplier;     // × множитель мира
                state.setOnGround(false);
            }
        } else if (config.hasGravity) {                                // флаг мира
            vy -= config.gravity * tpf;                                // гравитация мира
            if (vy < config.maxFallSpeed) {
                vy = config.maxFallSpeed;                              // предел падения мира
            }
        }

        float dy = vy * tpf;

        // ─── Перемещение с коллизиями ──────────────────────────
        moveSafely(state, dx, dy, dz, r, h, world);

        state.setVy(vy);
    }

    private static void moveSafely(PlayerState state,
                                   float dx, float dy, float dz,
                                   float r, float h,
                                   WorldManager world) {

        // ─── Ось X ─────────────────────────────────────────────
        if (dx != 0) {
            state.move(dx, 0, 0);
            if (checkCollision(state, r, h, world)) {
                if (dx > 0) {
                    int blockX = (int) FastMath.floor(state.getX() + r);
                    state.setPosition(blockX - r - EPSILON, state.getY(), state.getZ());
                } else {
                    int blockX = (int) FastMath.floor(state.getX() - r);
                    state.setPosition(blockX + 1.0f + r + EPSILON, state.getY(), state.getZ());
                }
            }
        }

        // ─── Ось Z ─────────────────────────────────────────────
        if (dz != 0) {
            state.move(0, 0, dz);
            if (checkCollision(state, r, h, world)) {
                if (dz > 0) {
                    int blockZ = (int) FastMath.floor(state.getZ() + r);
                    state.setPosition(state.getX(), state.getY(), blockZ - r - EPSILON);
                } else {
                    int blockZ = (int) FastMath.floor(state.getZ() - r);
                    state.setPosition(state.getX(), state.getY(), blockZ + 1.0f + r + EPSILON);
                }
            }
        }

        // ─── Ось Y ─────────────────────────────────────────────
        if (dy != 0) {
            state.setOnGround(false);
            state.move(0, dy, 0);

            if (checkCollision(state, r, h, world)) {
                if (dy < 0) {
                    // Приземление
                    state.setOnGround(true);
                    state.setVy(0f);
                    int blockY = (int) FastMath.floor(state.getY() - h);
                    state.setPosition(state.getX(), blockY + 1.0f + h, state.getZ());
                } else {
                    // Удар головой
                    state.setVy(0f);
                    int blockY = (int) FastMath.floor(state.getY() + h);
                    state.setPosition(state.getX(), blockY - h - EPSILON, state.getZ());
                }
            }
        } else {
            // dy == 0: игрок стоит. Зондом вниз проверяем, есть ли опора под ногами.
            // Зонд GROUND_PROBE > EPSILON, чтобы сжатие хитбокса в checkCollision
            // не компенсировало зонд (иначе onGround осциллировал бы true/false).
            state.move(0, -GROUND_PROBE, 0);
            if (checkCollision(state, r, h, world)) {
                state.setOnGround(true);
            } else {
                state.setOnGround(false);
            }
            state.move(0, GROUND_PROBE, 0);   // вернуть обратно
        }
    }

    /**
     * AABB-проверка пересечения хитбокса игрока с твёрдыми блоками.
     * Хитбокс сжимается на EPSILON, чтобы скольжение по граням не вызывало залипания.
     */
    private static boolean checkCollision(PlayerState state,
                                          float r, float h,
                                          WorldManager world) {
        float px = state.getX();
        float py = state.getY();
        float pz = state.getZ();

        float minX = px - r + EPSILON;
        float maxX = px + r - EPSILON;
        float minY = py - h + EPSILON;
        float maxY = py + h - EPSILON;
        float minZ = pz - r + EPSILON;
        float maxZ = pz + r - EPSILON;

        int startX = (int) FastMath.floor(minX);
        int endX   = (int) FastMath.floor(maxX);
        int startY = (int) FastMath.floor(minY);
        int endY   = (int) FastMath.floor(maxY);
        int startZ = (int) FastMath.floor(minZ);
        int endZ   = (int) FastMath.floor(maxZ);

        for (int x = startX; x <= endX; x++) {
            for (int y = startY; y <= endY; y++) {
                for (int z = startZ; z <= endZ; z++) {
                    if (world.isBlockSolid(x, y, z)) {
                        if (maxX > x && minX < x + 1.0f &&
                                maxY > y && minY < y + 1.0f &&
                                maxZ > z && minZ < z + 1.0f) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    /**
     * Проверяет, пересекается ли хитбокс игрока с воксельным блоком по координатам (bx, by, bz).
     */
    public static boolean intersectsBlock(PlayerState state, int bx, int by, int bz) {
        float r = state.getRadius();
        float h = state.getHalfHeight();
        float px = state.getX();
        float py = state.getY();
        float pz = state.getZ();

        float minX = px - r + EPSILON;
        float maxX = px + r - EPSILON;
        float minY = py - h + EPSILON;
        float maxY = py + h - EPSILON;
        float minZ = pz - r + EPSILON;
        float maxZ = pz + r - EPSILON;

        return maxX > bx && minX < (bx + 1.0f) &&
               maxY > by && minY < (by + 1.0f) &&
               maxZ > bz && minZ < (bz + 1.0f);
    }
}
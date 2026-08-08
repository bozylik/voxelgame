package org.voxelgame.world;

public final class BlockRaycaster {

    public static final float STEP = 0.1f;
    public static final float DEFAULT_MAX_REACH = 5.0f;

    private BlockRaycaster() {}

    public static RaycastResult raycastSolidBlock(WorldManager worldManager,
                                                  float originX, float originY, float originZ,
                                                  float dirX, float dirY, float dirZ) {
        return raycastSolidBlock(worldManager, originX, originY, originZ, dirX, dirY, dirZ, DEFAULT_MAX_REACH);
    }

    public static RaycastResult raycastSolidBlock(WorldManager world,
                                   float originX, float originY, float originZ,
                                   float dirX, float dirY, float dirZ,
                                   float maxReach) {
        // Повторяем структуру исходного обхода: сначала сдвиг, потом проверка,
        // чтобы НЕ проверять клетку, в которой стоит сама камера.
        float px = originX, py = originY, pz = originZ;

        for (float d = 0; d < maxReach; d += STEP) {
            px += dirX * STEP;
            py += dirY * STEP;
            pz += dirZ * STEP;

            int bx = (int) Math.floor(px);
            int by = (int) Math.floor(py);
            int bz = (int) Math.floor(pz);

            if (world.isBlockSolid(bx, by, bz)) {
                return new RaycastResult(bx, by, bz);
            }
        }
        return null; // за maxReach ничего твёрдого не нашли
    }


    public record RaycastResult(int x, int y, int z) {}


}

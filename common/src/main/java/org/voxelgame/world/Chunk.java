package org.voxelgame.world;

import com.jme3.math.Vector3f;

/**
 * Represents a discrete 3D section of the voxel world (a Chunk).
 * This class acts purely as a data container for block IDs and does not handle
 * any rendering or mesh generation logic.
 */
public class Chunk {

    /**
     * The width and depth of the chunk in blocks (X and Z axes).
     */
    public static final int SIZE = 16;

    /**
     * The maximum height of the chunk in blocks (Y axis).
     */
    public static final int HEIGHT = 256;

    /**
     * 3D array storing the block IDs.
     * Using 'short' allows for 65,536 unique block types.
     */
    private final short[][][] blocks;

    /**
     * The grid coordinate of this chunk in the infinite world.
     * For example, position (1, 0, 0) means it starts at world X = 16.
     */
    private final Vector3f position;

    /**
     * Constructs a new empty Chunk at the specified grid coordinate.
     *
     * @param position The chunk's grid position in the world.
     */
    public Chunk(Vector3f position) {
        this.position = position;
        this.blocks = new short[SIZE][HEIGHT][SIZE];
    }

    /**
     * Places a block at the specified local coordinates within this chunk.
     * If the coordinates are outside the chunk's boundaries, the operation is ignored.
     *
     * @param x         The local X coordinate (0 to SIZE - 1).
     * @param y         The local Y coordinate (0 to HEIGHT - 1).
     * @param z         The local Z coordinate (0 to SIZE - 1).
     * @param blockType The ID of the block to place.
     */
    public void setBlock(int x, int y, int z, short blockType) {
        if (isWithinBounds(x, y, z)) {
            blocks[x][y][z] = blockType;
        }
    }

    /**
     * Retrieves the block ID at the specified local coordinates.
     *
     * @param x The local X coordinate (0 to SIZE - 1).
     * @param y The local Y coordinate (0 to HEIGHT - 1).
     * @param z The local Z coordinate (0 to SIZE - 1).
     * @return The block ID, or 0 (Air) if the coordinates are out of bounds.
     */
    public short getBlock(int x, int y, int z) {
        if (isWithinBounds(x, y, z)) {
            return blocks[x][y][z];
        }
        return 0;
    }

    /**
     * Checks if the given local coordinates are strictly inside this chunk.
     *
     * @param x The local X coordinate.
     * @param y The local Y coordinate.
     * @param z The local Z coordinate.
     * @return true if the coordinates are within bounds, false otherwise.
     */
    private boolean isWithinBounds(int x, int y, int z) {
        return x >= 0 && x < SIZE && y >= 0 && y < HEIGHT && z >= 0 && z < SIZE;
    }

    /**
     * Gets the chunk's grid coordinate in the world.
     *
     * @return The Vector3f representing the chunk's position.
     */
    public Vector3f getPosition() {
        return position;
    }

    /** Контрольная сумма данных блоков — для проверки детерминизма и целостности. */
    public long checksum() {
        long h = 0x9E3779B97F4A7C15L;
        for (int x = 0; x < SIZE; x++)
            for (int y = 0; y < HEIGHT; y++)
                for (int z = 0; z < SIZE; z++)
                    h = h * 31 + blocks[x][y][z];
        return h;
    }
}
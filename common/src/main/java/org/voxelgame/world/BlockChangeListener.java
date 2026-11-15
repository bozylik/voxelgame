package org.voxelgame.world;

@FunctionalInterface
public interface BlockChangeListener {
    void onBlockChanged(int x, int y, int z, short blockType);
}

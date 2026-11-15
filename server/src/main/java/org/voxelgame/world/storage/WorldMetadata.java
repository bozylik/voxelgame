package org.voxelgame.world.storage;

/**
 * Метаданные сохранённого мира: сид, версия формата, временные метки.
 */
public class WorldMetadata {

    private final int seed;
    private final String worldName;
    private final int version;
    private final long createdAt;
    private long lastSavedAt;

    public WorldMetadata(int seed, String worldName, int version, long createdAt, long lastSavedAt) {
        this.seed = seed;
        this.worldName = worldName != null ? worldName : "World";
        this.version = version;
        this.createdAt = createdAt;
        this.lastSavedAt = lastSavedAt;
    }

    public WorldMetadata(int seed, String worldName) {
        this(seed, worldName, 1, System.currentTimeMillis(), System.currentTimeMillis());
    }

    public int getSeed() {
        return seed;
    }

    public String getWorldName() {
        return worldName;
    }

    public int getVersion() {
        return version;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public long getLastSavedAt() {
        return lastSavedAt;
    }

    public void setLastSavedAt(long lastSavedAt) {
        this.lastSavedAt = lastSavedAt;
    }

    @Override
    public String toString() {
        return "WorldMetadata{" +
                "seed=" + seed +
                ", worldName='" + worldName + '\'' +
                ", version=" + version +
                ", createdAt=" + createdAt +
                ", lastSavedAt=" + lastSavedAt +
                '}';
    }
}

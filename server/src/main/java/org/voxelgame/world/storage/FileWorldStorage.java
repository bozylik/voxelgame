package org.voxelgame.world.storage;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Файловое бинарное хранилище мира.
 * Сохраняет метаданные мира (world.meta) и модификации чанков (chunks/chunk_X_Z.dat)
 * с гарантией атомарности записи через временные файлы.
 */
public class FileWorldStorage implements WorldStorage {

    private static final Logger LOG = Logger.getLogger(FileWorldStorage.class.getName());

    public static final int META_MAGIC = 0x56584D54;   // "VXMT" (Voxel Meta)
    public static final int CHUNK_MAGIC = 0x5658434B;  // "VXCK" (Voxel Chunk)
    public static final int FORMAT_VERSION = 1;

    private final Path rootDir;
    private final Path chunksDir;
    private final Path metaFile;

    public FileWorldStorage(Path rootDir) {
        this.rootDir = Objects.requireNonNull(rootDir, "rootDir cannot be null");
        this.chunksDir = rootDir.resolve("chunks");
        this.metaFile = rootDir.resolve("world.meta");
    }

    @Override
    public void init() throws IOException {
        if (!Files.exists(rootDir)) {
            Files.createDirectories(rootDir);
        }
        if (!Files.exists(chunksDir)) {
            Files.createDirectories(chunksDir);
        }
    }

    @Override
    public WorldMetadata loadMetadata() throws IOException {
        if (!Files.exists(metaFile)) {
            return null;
        }

        try (DataInputStream dis = new DataInputStream(new BufferedInputStream(Files.newInputStream(metaFile)))) {
            int magic = dis.readInt();
            if (magic != META_MAGIC) {
                throw new IOException("Invalid metadata magic: " + Integer.toHexString(magic));
            }
            int version = dis.readInt();
            if (version > FORMAT_VERSION) {
                throw new IOException("Unsupported metadata version: " + version);
            }
            int seed = dis.readInt();
            long createdAt = dis.readLong();
            long lastSavedAt = dis.readLong();
            String worldName = dis.readUTF();

            return new WorldMetadata(seed, worldName, version, createdAt, lastSavedAt);
        }
    }

    @Override
    public void saveMetadata(WorldMetadata metadata) throws IOException {
        init();
        Path tempFile = rootDir.resolve("world.meta.tmp");

        try (DataOutputStream dos = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tempFile)))) {
            dos.writeInt(META_MAGIC);
            dos.writeInt(FORMAT_VERSION);
            dos.writeInt(metadata.getSeed());
            dos.writeLong(metadata.getCreatedAt());
            dos.writeLong(metadata.getLastSavedAt());
            dos.writeUTF(metadata.getWorldName());
            dos.flush();
        }

        atomicMove(tempFile, metaFile);
    }

    @Override
    public void saveChunk(int chunkX, int chunkZ, Map<Integer, Short> modifications) throws IOException {
        init();
        Path targetFile = getChunkPath(chunkX, chunkZ);

        if (modifications == null || modifications.isEmpty()) {
            // Если изменений нет, удаляем файл, если он существовал
            Files.deleteIfExists(targetFile);
            return;
        }

        Path tempFile = chunksDir.resolve(targetFile.getFileName() + ".tmp");

        try (DataOutputStream dos = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tempFile)))) {
            dos.writeInt(CHUNK_MAGIC);
            dos.writeInt(FORMAT_VERSION);
            dos.writeInt(chunkX);
            dos.writeInt(chunkZ);
            dos.writeInt(modifications.size());

            for (Map.Entry<Integer, Short> entry : modifications.entrySet()) {
                dos.writeInt(entry.getKey());
                dos.writeShort(entry.getValue());
            }
            dos.flush();
        }

        atomicMove(tempFile, targetFile);
    }

    private static class ChunkData {
        final int chunkX;
        final int chunkZ;
        final Map<Integer, Short> modifications;

        ChunkData(int chunkX, int chunkZ, Map<Integer, Short> modifications) {
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
            this.modifications = modifications;
        }
    }

    @Override
    public Map<Integer, Short> loadChunk(int chunkX, int chunkZ) throws IOException {
        Path chunkFile = getChunkPath(chunkX, chunkZ);
        if (!Files.exists(chunkFile)) {
            return Collections.emptyMap();
        }

        return readChunkFile(chunkFile).modifications;
    }

    @Override
    public Map<String, Map<Integer, Short>> loadAllChunks() throws IOException {
        if (!Files.exists(chunksDir)) {
            return Collections.emptyMap();
        }

        Map<String, Map<Integer, Short>> result = new HashMap<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(chunksDir, "chunk_*_*.dat")) {
            for (Path path : stream) {
                try {
                    ChunkData data = readChunkFile(path);
                    result.put(data.chunkX + "_" + data.chunkZ, data.modifications);
                } catch (Exception e) {
                    LOG.log(Level.WARNING, "Failed to read chunk file: " + path, e);
                }
            }
        }
        return result;
    }

    @Override
    public void saveAll(Map<String, Map<Integer, Short>> allModifications) throws IOException {
        if (allModifications == null) return;
        for (Map.Entry<String, Map<Integer, Short>> entry : allModifications.entrySet()) {
            String key = entry.getKey();
            int underscore = key.lastIndexOf('_');
            if (underscore > 0) {
                int cx = Integer.parseInt(key.substring(0, underscore));
                int cz = Integer.parseInt(key.substring(underscore + 1));
                saveChunk(cx, cz, entry.getValue());
            }
        }
    }

    @Override
    public boolean hasChunk(int chunkX, int chunkZ) {
        return Files.exists(getChunkPath(chunkX, chunkZ));
    }

    private Path getChunkPath(int chunkX, int chunkZ) {
        return chunksDir.resolve("chunk_" + chunkX + "_" + chunkZ + ".dat");
    }

    private ChunkData readChunkFile(Path path) throws IOException {
        try (DataInputStream dis = new DataInputStream(new BufferedInputStream(Files.newInputStream(path)))) {
            int magic = dis.readInt();
            if (magic != CHUNK_MAGIC) {
                throw new IOException("Invalid chunk magic: " + Integer.toHexString(magic) + " in " + path);
            }
            int version = dis.readInt();
            if (version > FORMAT_VERSION) {
                throw new IOException("Unsupported chunk format version: " + version);
            }
            int cx = dis.readInt();
            int cz = dis.readInt();
            int count = dis.readInt();

            Map<Integer, Short> modifications = new HashMap<>(count);
            for (int i = 0; i < count; i++) {
                int packed = dis.readInt();
                short blockType = dis.readShort();
                modifications.put(packed, blockType);
            }
            return new ChunkData(cx, cz, modifications);
        }
    }

    private void atomicMove(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public Path getRootDir() {
        return rootDir;
    }
}

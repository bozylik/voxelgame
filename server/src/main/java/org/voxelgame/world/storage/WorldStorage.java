package org.voxelgame.world.storage;

import java.io.Closeable;
import java.io.IOException;
import java.util.Map;

/**
 * Интерфейс постоянного хранилища мира (персистентность).
 */
public interface WorldStorage extends Closeable {

    /**
     * Инициализация хранилища (создание директорий, открытие файлов/соединений).
     */
    void init() throws IOException;

    /**
     * Загрузка метаданных мира. Возвращает null, если мир ещё не сохранялся.
     */
    WorldMetadata loadMetadata() throws IOException;

    /**
     * Сохранение метаданных мира.
     */
    void saveMetadata(WorldMetadata metadata) throws IOException;

    /**
     * Сохранение модификаций конкретного чанка.
     *
     * @param chunkX         X координата чанка
     * @param chunkZ         Z координата чанка
     * @param modifications  карта (упакованная локальная координата -> тип блока)
     */
    void saveChunk(int chunkX, int chunkZ, Map<Integer, Short> modifications) throws IOException;

    /**
     * Загрузка модификаций конкретного чанка. Возвращает пустую карту, если изменений нет.
     */
    Map<Integer, Short> loadChunk(int chunkX, int chunkZ) throws IOException;

    /**
     * Загрузка модификаций всех ранее сохранённых чанков.
     * Ключ внешней карты: "chunkX_chunkZ".
     */
    Map<String, Map<Integer, Short>> loadAllChunks() throws IOException;

    /**
     * Сохранение всех переданных модификаций.
     */
    void saveAll(Map<String, Map<Integer, Short>> allModifications) throws IOException;

    /**
     * Проверка наличия сохранённых изменений для указанного чанка.
     */
    boolean hasChunk(int chunkX, int chunkZ);

    @Override
    default void close() throws IOException {}
}

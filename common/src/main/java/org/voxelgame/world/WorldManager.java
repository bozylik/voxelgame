package org.voxelgame.world;

/**
 * Контракт доступа к миру. Не зависит от jME3.
 * Реализуется клиентом (ClientWorldManager — с рендером)
 * и сервером (ServerWorldManager — без рендера).
 */
public interface WorldManager {

    /**
     * Твёрдый ли блок по глобальным координатам.
     * Незагруженный чанк считается твёрдым (безопасность физики).
     */
    boolean isBlockSolid(float globalX, float globalY, float globalZ);

    /**
     * ID блока по глобальным координатам (0 = воздух).
     */
    short getBlock(int globalX, int globalY, int globalZ);

    /**
     * Установить блок. Поведение зависит от реализации:
     * клиент — перерисовывает меш, сервер — рассылает пакет.
     */
    void setBlock(int globalX, int globalY, int globalZ, short blockType);

    WorldConfig getConfig();
}
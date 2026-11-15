package org.voxelgame.renderer;

import com.jme3.scene.Mesh;

/**
 * Неизменяемый контейнер результата асинхронного построения меша чанка.
 * Передаётся из фонового потока воркера в главный поток рендеринга.
 *
 * @param chunkX   Координата чанка по X
 * @param chunkZ   Координата чанка по Z
 * @param revision Номер ревизии (версия изменений чанка на момент начала генерации)
 * @param mesh     Построенный 3D-меш (или null, если чанк полностью прозрачен/воздух)
 */
public record ChunkMeshResult(int chunkX, int chunkZ, int revision, Mesh mesh) {}

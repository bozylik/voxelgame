package org.voxelgame.net;

import org.voxelgame.player.InputCommand;
import org.voxelgame.player.PlayerState;

/**
 * Абстракция «куда уходят намерения игрока».
 * Контроллер говорит намерениями (sendCommand / sendBreakRequest),
 * а НЕ действиями — решение принимает реализация сессии.
 *
 *  - LocalGameSession  — одиночка: применяет сразу, в том же потоке.
 *  - RemoteGameSession — сеть (позже): отправляет пакеты на сервер.
 *
 * Контроллер зависит только от этого интерфейса и не знает, в каком режиме работает.
 */
public interface GameSession {

    /** «Я нажал клавиши за этот кадр» — физика применится внутри сессии. */
    void sendCommand(InputCommand cmd);

    /** «Хочу сломать блок по координатам» — запись в мир делегируется сессии. */
    void sendBreakRequest(int x, int y, int z);

    /** «Хочу установить блок по координатам» — запись в мир делегируется сессии. */
    default void sendPlaceRequest(int x, int y, int z, short blockType) {}

    /** Текущее локальное состояние игрока. */
    PlayerState getLocalState();

    /** Обновление сессии в основном потоке клиента (например, применение сетевых изменений мира). */
    default void update(float tpf) {}

    /** Запрос изменений (дельты) для конкретного чанка. */
    default void requestChunkDelta(int chunkX, int chunkZ) {}
}
package org.voxelgame.net;

import org.voxelgame.player.InputCommand;
import org.voxelgame.player.PlayerPhysics;
import org.voxelgame.player.PlayerState;
import org.voxelgame.world.WorldManager;

/**
 * Сессия одиночной игры: клиент сам себе авторитет.
 * Намерения применяются СИНХРОННО, в том же потоке, без сети.
 *
 * Физика вызывается именно здесь (один раз за команду) — контроллер её больше не трогает,
 * поэтому двойного применения не возникает.
 */
public class LocalGameSession implements GameSession {

    private final PlayerState state;
    private final WorldManager world;

    public LocalGameSession(PlayerState state, WorldManager world) {
        this.state = state;
        this.world = world;
    }

    @Override
    public void sendCommand(InputCommand cmd) {
        // Авторитетная физика прямо сейчас (в одиночке «сервер» живёт здесь же)
        PlayerPhysics.step(state, cmd, world);
    }

    @Override
    public void sendBreakRequest(int x, int y, int z) {
        // Ломаем напрямую — мы и есть источник истины
        world.setBlock(x, y, z, (short) 0);
    }

    @Override
    public void sendPlaceRequest(int x, int y, int z, short blockType) {
        world.setBlock(x, y, z, blockType);
    }

    @Override
    public PlayerState getLocalState() {
        return state;
    }
}
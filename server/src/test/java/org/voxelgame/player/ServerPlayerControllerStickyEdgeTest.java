package org.voxelgame.player;

import org.junit.jupiter.api.Test;
import org.voxelgame.world.ServerWorldManager;
import org.voxelgame.world.WorldConfig;

import static org.junit.jupiter.api.Assertions.*;

class ServerPlayerControllerStickyEdgeTest {

    /** Сценарий: игрок нажал прыжок (#41) и отпустил к (#43), пачка пришла разом.
     *  Без sticky edge прыжок бы потерялся. С ним — срабатывает. */
    @Test
    void jumpSurvivesJitterBundle() {
        ServerWorldManager world = new ServerWorldManager(WorldConfig.overworld(), 1);
        PlayerState state = new PlayerState();
        state.setPosition(8.5f, world.getHighestBlockY(8.5f, 8.5f) + 1f, 8.5f);
        ServerPlayerController ctrl = new ServerPlayerController(state, world);

        // Ставим игрока на землю
        state.setOnGround(true);

        // Эмулируем пачку из трёх команд: прыжок был в первой, в последних уже отпущен
        InputCommand c1 = new InputCommand(); c1.sequenceId = 41; c1.jump = true;
        InputCommand c2 = new InputCommand(); c2.sequenceId = 42; c2.jump = false;
        InputCommand c3 = new InputCommand(); c3.sequenceId = 43; c3.jump = false;
        ctrl.enqueueCommand(c1);
        ctrl.enqueueCommand(c2);
        ctrl.enqueueCommand(c3);

        ctrl.processPendingCommands(1f / 20);

        // Прыжок должен был сработать: vy > 0 и onGround=false
        assertTrue(state.getVy() > 0, "jump должен был сработать из пачки");
        assertFalse(state.isOnGround(), "после прыжка игрок не на земле");
        assertEquals(43, ctrl.getLastAckedCmd(), "ack должен указывать на свежайшую команду");
    }

    /** Проверка, что без пачки (одна команда) поведение штатное. */
    @Test
    void singleJumpCommandWorks() {
        ServerWorldManager world = new ServerWorldManager(WorldConfig.overworld(), 1);
        PlayerState state = new PlayerState();
        state.setPosition(8.5f, world.getHighestBlockY(8.5f, 8.5f) + 1f, 8.5f);
        state.setOnGround(true);
        ServerPlayerController ctrl = new ServerPlayerController(state, world);

        InputCommand c = new InputCommand(); c.sequenceId = 1; c.jump = true;
        ctrl.enqueueCommand(c);
        ctrl.processPendingCommands(1f / 20);

        assertTrue(state.getVy() > 0);
    }

    /** При пустой очереди гравитация работает, lastAckedCmd не сбрасывается. */
    @Test
    void emptyQueueDoesNotResetAck() {
        ServerWorldManager world = new ServerWorldManager(WorldConfig.overworld(), 1);
        PlayerState state = new PlayerState();
        state.setPosition(8.5f, 100f, 8.5f);
        ServerPlayerController ctrl = new ServerPlayerController(state, world);

        // Сначала легитимная команда с sequenceId=7
        InputCommand c = new InputCommand(); c.sequenceId = 7;
        ctrl.enqueueCommand(c);
        ctrl.processPendingCommands(1f / 20);
        assertEquals(7, ctrl.getLastAckedCmd());

        // Теперь тик без команд — ack НЕ должен сброситься в 0
        ctrl.processPendingCommands(1f / 20);
        assertEquals(7, ctrl.getLastAckedCmd(), "холостой тик не должен сбрасывать ack");
    }
}
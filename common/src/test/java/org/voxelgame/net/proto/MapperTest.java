package org.voxelgame.net.proto;

import org.junit.jupiter.api.Test;
import org.voxelgame.player.InputCommand;
import org.voxelgame.player.PlayerState;
import org.voxelgame.proto.InputCommandPacket;
import org.voxelgame.proto.StatePacket;

import static org.junit.jupiter.api.Assertions.*;

class MapperTest {

    @Test
    void stateRoundTrip() {
        PlayerState src = new PlayerState();
        src.setPosition(1.5f, 64.9f, -3.2f);
        src.setVelocity(0f, -9.8f, 4.3f);
        src.setOnGround(true);

        StatePacket packet = StateMapper.toPacket(src, 42);

        PlayerState dst = new PlayerState();
        StateMapper.applyTo(packet, dst);

        assertEquals(1.5f, dst.getX(), 1e-5);
        assertEquals(64.9f, dst.getY(), 1e-5);
        assertEquals(-3.2f, dst.getZ(), 1e-5);
        assertEquals(-9.8f, dst.getVy(), 1e-5);
        assertTrue(dst.isOnGround());
    }

    @Test
    void commandRoundTrip() {
        InputCommand src = new InputCommand();
        src.sequenceId = 100;
        src.forward = true;
        src.jump = true;
        src.camDirX = 0.7f; src.camDirZ = 0.7f;
        src.camLeftX = -0.7f; src.camLeftZ = 0.7f;
        src.tpf = 0.016f;   // должно потеряться

        InputCommandPacket packet = CommandMapper.toPacket(src);
        InputCommand dst = CommandMapper.fromPacket(packet);

        assertEquals(100, dst.sequenceId);
        assertTrue(dst.forward);
        assertTrue(dst.jump);
        assertFalse(dst.backward);
        assertEquals(0.7f, dst.camDirX, 1e-5);
        // tpf намеренно не передаётся: на сервере его выставит игровой цикл
        assertEquals(0f, dst.tpf, 1e-9);
    }
}
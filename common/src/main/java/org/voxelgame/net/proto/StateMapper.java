package org.voxelgame.net.proto;

import org.voxelgame.player.PlayerState;
import org.voxelgame.proto.StatePacket;

/** Мост между игровой моделью (PlayerState) и сетевым форматом (StatePacket). */
public final class StateMapper {

    private StateMapper() {}

    /** Сервер пакует актуальное состояние игрока для отправки клиенту. */
    public static StatePacket toPacket(PlayerState s, int sequenceId) {
        return StatePacket.newBuilder()
                .setSequenceId(sequenceId)
                .setX(s.getX())
                .setY(s.getY())
                .setZ(s.getZ())
                .setVx(s.getVx())
                .setVy(s.getVy())
                .setVz(s.getVz())
                .setOnGround(s.isOnGround())
                .build();
    }

    /** Клиент применяет присланное сервером состояние к своему PlayerState. */
    public static void applyTo(StatePacket p, PlayerState s) {
        s.setPosition(p.getX(), p.getY(), p.getZ());
        s.setVelocity(p.getVx(), p.getVy(), p.getVz());
        s.setOnGround(p.getOnGround());
    }
}
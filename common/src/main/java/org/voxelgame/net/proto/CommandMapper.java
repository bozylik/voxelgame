package org.voxelgame.net.proto;

import org.voxelgame.player.InputCommand;
import org.voxelgame.proto.InputCommandPacket;

/** Мост между командой ввода и сетевым форматом. */
public final class CommandMapper {

    private CommandMapper() {}

    /** Клиент пакует команду для отправки серверу.
     *  ВАЖНО: tpf намеренно НЕ копируется — сервер использует свой фиксированный шаг. */
    public static InputCommandPacket toPacket(InputCommand c) {
        return InputCommandPacket.newBuilder()
                .setSequenceId(c.sequenceId)
                .setForward(c.forward)
                .setBackward(c.backward)
                .setLeft(c.left)
                .setRight(c.right)
                .setJump(c.jump)
                .setCamDirX(c.camDirX)
                .setCamDirZ(c.camDirZ)
                .setCamLeftX(c.camLeftX)
                .setCamLeftZ(c.camLeftZ)
                .build();
    }

    /** Сервер распаковывает команду клиента.
     *  tpf НЕ восстанавливается — его выставит игровой цикл сервера. */
    public static InputCommand fromPacket(InputCommandPacket p) {
        InputCommand c = new InputCommand();
        c.sequenceId = p.getSequenceId();
        c.forward    = p.getForward();
        c.backward   = p.getBackward();
        c.left       = p.getLeft();
        c.right      = p.getRight();
        c.jump       = p.getJump();
        c.camDirX    = p.getCamDirX();
        c.camDirZ    = p.getCamDirZ();
        c.camLeftX   = p.getCamLeftX();
        c.camLeftZ   = p.getCamLeftZ();
        return c;
    }
}
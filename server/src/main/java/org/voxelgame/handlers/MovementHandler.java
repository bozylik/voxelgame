package org.voxelgame.handlers;

import com.google.protobuf.InvalidProtocolBufferException;
import org.voxelgame.GameServer;
import org.voxelgame.net.PacketEnvelope;
import org.voxelgame.net.proto.CommandMapper;
import org.voxelgame.player.InputCommand;
import org.voxelgame.player.ServerPlayerController;
import org.voxelgame.proto.InputCommandPacket;

import java.util.logging.Logger;

/**
 * Обработчик команд ввода: принимает INPUT от клиента,
 * парсит protobuf, маппит в InputCommand и кладёт в очередь игрока.
 */
public class MovementHandler {

    private static final Logger LOG = Logger.getLogger(MovementHandler.class.getName());

    private final GameServer server;

    public MovementHandler(GameServer server) {
        this.server = server;
    }

    public void handleInput(PacketEnvelope env) throws InvalidProtocolBufferException {
        // 1. Находим игрока по адресу отправителя
        ServerPlayerController ctrl = server.getPlayerBySession(env.sender);
        if (ctrl == null) {
            LOG.warning("INPUT from unregistered session: " + env.sender);
            return;
        }

        // 2. Парсим protobuf
        InputCommandPacket packet = InputCommandPacket.parseFrom(env.body);

        // 3. Маппим в InputCommand (tpf НЕ восстанавливается — сервер выставит свой)
        InputCommand cmd = CommandMapper.fromPacket(packet);

        // 4. Кладём в очередь игрока
        ctrl.enqueueCommand(cmd);
    }
}
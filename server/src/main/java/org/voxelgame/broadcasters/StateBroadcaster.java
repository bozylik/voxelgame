package org.voxelgame.broadcasters;

import org.voxelgame.GameServer;
import org.voxelgame.net.PacketType;
import org.voxelgame.net.UdpTransport;
import org.voxelgame.net.proto.StateMapper;
import org.voxelgame.player.ServerPlayerController;
import org.voxelgame.proto.StatePacket;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Рассылает авторитетное состояние игрока каждому подключённому клиенту.
 * Отвечает только за исходящий трафик STATE.
 */
public class StateBroadcaster {

    private static final Logger LOG = Logger.getLogger(StateBroadcaster.class.getName());

    private final GameServer server;
    private final UdpTransport transport;

    public StateBroadcaster(GameServer server, UdpTransport transport) {
        this.server = server;
        this.transport = transport;
    }

    public void broadcastToAll() {
        for (Map.Entry<String, ServerPlayerController> entry : server.getPlayers().entrySet()) {
            String playerId = entry.getKey();
            InetSocketAddress addr = server.getSessionAddress(playerId);
            if (addr == null) continue;

            try {
                ServerPlayerController ctrl = entry.getValue();
                StatePacket packet = StateMapper.toPacket(ctrl.getState(), ctrl.getLastAckedCmd());
                transport.send(PacketType.STATE, packet.toByteArray(), addr);
            } catch (IOException e) {
                LOG.warning("Failed to send STATE to " + playerId + ": " + e.getMessage());
            }
        }
    }
}
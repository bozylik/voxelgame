package org.voxelgame.broadcasters;

import org.voxelgame.GameServer;
import org.voxelgame.aoi.AoiManager;
import org.voxelgame.net.PacketType;
import org.voxelgame.net.UdpTransport;
import org.voxelgame.player.PlayerState;
import org.voxelgame.player.ServerPlayerController;
import org.voxelgame.proto.PlayerPosition;
import org.voxelgame.proto.PlayersUpdatePacket;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Обработчик рассылки позиций всех игроков каждому клиенту.
 * Отвечает за построение PlayersUpdatePacket и отправку.
 */
public class PlayersUpdateBroadcaster {

    private static final Logger LOG = Logger.getLogger(PlayersUpdateBroadcaster.class.getName());

    private final GameServer server;
    private final UdpTransport transport;
    private final AoiManager aoiManager;

    public PlayersUpdateBroadcaster(GameServer server, UdpTransport transport) {
        this(server, transport, new AoiManager());
    }

    public PlayersUpdateBroadcaster(GameServer server, UdpTransport transport, AoiManager aoiManager) {
        this.server = server;
        this.transport = transport;
        this.aoiManager = aoiManager != null ? aoiManager : new AoiManager();
    }

    /**
     * Рассылает позиции других игроков каждому подключённому клиенту
     * с фильтрацией по зоне видимости (Area of Interest).
     */
    public void broadcastPositions() {
        Map<String, ServerPlayerController> players = server.getPlayers();

        for (Map.Entry<String, ServerPlayerController> entry : players.entrySet()) {
            String playerId = entry.getKey();
            InetSocketAddress addr = server.getSessionAddress(playerId);
            if (addr == null) continue;

            try {
                ServerPlayerController observer = entry.getValue();
                // Собираем позиции других игроков в пределах AOI
                PlayersUpdatePacket packet = buildUpdatePacket(playerId, observer.getState(), players);
                transport.send(PacketType.PLAYERS_UPDATE, packet.toByteArray(), addr);
            } catch (IOException e) {
                LOG.warning("Failed to send PLAYERS_UPDATE to " + playerId + ": " + e.getMessage());
            }
        }
    }

    /**
     * Строит пакет с позициями игроков в пределах зоны интереса (AOI) наблюдателя.
     */
    public PlayersUpdatePacket buildUpdatePacket(
            String excludePlayerId,
            PlayerState observerState,
            Map<String, ServerPlayerController> players
    ) {
        PlayersUpdatePacket.Builder builder = PlayersUpdatePacket.newBuilder();

        for (Map.Entry<String, ServerPlayerController> entry : players.entrySet()) {
            if (entry.getKey().equals(excludePlayerId)) continue;

            PlayerState s = entry.getValue().getState();
            // Фильтрация по радиусу видимости (Area of Interest)
            if (!aoiManager.isInterestedInPlayer(observerState, s)) {
                continue;
            }

            builder.addPlayers(PlayerPosition.newBuilder()
                    .setPlayerId(entry.getKey())
                    .setX(s.getX())
                    .setY(s.getY())
                    .setZ(s.getZ())
                    .setVx(s.getVx())
                    .setVy(s.getVy())
                    .setVz(s.getVz())
                    .setOnGround(s.isOnGround())
                    .build());
        }

        return builder.build();
    }
}
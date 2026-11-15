package org.voxelgame.handlers;

import org.voxelgame.GameServer;
import org.voxelgame.net.PacketEnvelope;
import org.voxelgame.net.PacketType;
import org.voxelgame.net.UdpTransport;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.logging.Logger;

public class SessionHandler {

    private static final Logger LOG = Logger.getLogger(SessionHandler.class.getName());

    private final GameServer server;
    private final UdpTransport transport;
    private final int seed;
    private final float spawnX, spawnY, spawnZ;

    public SessionHandler(GameServer server, UdpTransport transport,
                          int seed, float spawnX, float spawnY, float spawnZ) {
        this.server = server;
        this.transport = transport;
        this.seed = seed;
        this.spawnX = spawnX;
        this.spawnY = spawnY;
        this.spawnZ = spawnZ;
    }

    public void handleHello(PacketEnvelope env) throws IOException {
        // 1. Генерируем ID игрока (пока просто адрес)
        String playerId = env.sender.toString();

        // 2. Создаём игрока на спавне
        server.addPlayer(playerId, spawnX, spawnY, spawnZ);

        // 3. Регистрируем сессию
        server.registerSession(env.sender, playerId);

        LOG.info("HELLO from " + env.sender + " → player created, sending HELLO_ACK");

        // 4. Отправляем HELLO_ACK (seed + спавн)
        ByteBuffer buf = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(seed);
        buf.putFloat(spawnX);
        buf.putFloat(spawnY);
        buf.putFloat(spawnZ);

        transport.send(PacketType.HELLO_ACK, buf.array(), env.sender);
    }

    public void handleDisconnect(PacketEnvelope env) {
        LOG.info("DISCONNECT received from " + env.sender);
        server.removePlayerBySession(env.sender);
    }
}
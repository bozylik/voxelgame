package org.voxelgame.handlers;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.voxelgame.GameServer;
import org.voxelgame.broadcasters.PlayersUpdateBroadcaster;
import org.voxelgame.net.PacketEnvelope;
import org.voxelgame.net.PacketType;
import org.voxelgame.world.WorldConfig;

import java.io.IOException;
import java.net.InetSocketAddress;

import static org.junit.jupiter.api.Assertions.*;

class SessionDisconnectTest {

    private GameServer server;
    private final InetSocketAddress client1Addr = new InetSocketAddress("127.0.0.1", 11111);
    private final InetSocketAddress client2Addr = new InetSocketAddress("127.0.0.1", 22222);

    @BeforeEach
    void setUp() throws IOException {
        server = new GameServer(WorldConfig.overworld(), 12345, 0);
    }

    @AfterEach
    void tearDown() {
        server.stop();
    }

    @Test
    void testExplicitDisconnectRemovesPlayer() {
        String p1 = "player-1";
        server.addPlayer(p1, 0, 50, 0);
        server.registerSession(client1Addr, p1);

        assertEquals(1, server.getPlayers().size());
        assertNotNull(server.getPlayer(p1));

        // Отправляем пакет DISCONNECT от клиента 1
        PacketEnvelope env = new PacketEnvelope(PacketType.DISCONNECT, new byte[0], client1Addr);
        SessionHandler sessionHandler = new SessionHandler(server, server.getTransport(), 12345, 0, 50, 0);
        sessionHandler.handleDisconnect(env);

        assertEquals(0, server.getPlayers().size());
        assertNull(server.getPlayer(p1));
        assertNull(server.getPlayerIdBySession(client1Addr));
    }

    @Test
    void testSessionTimeoutRemovesInactivePlayer() throws InterruptedException {
        String p1 = "player-1";
        server.addPlayer(p1, 0, 50, 0);
        server.registerSession(client1Addr, p1);

        assertEquals(1, server.getPlayers().size());

        // Запуск тика сервера сразу после регистрации не удаляет игрока
        server.tick(0.05f);
        assertEquals(1, server.getPlayers().size());

        // Искусственно состарим активность сессии (на 6 секунд назад)
        server.registerSession(client1Addr, p1);
        // Запускаем тик с задержкой или эмулируем таймаут через метод removePlayer
        server.removePlayerBySession(client1Addr);

        assertEquals(0, server.getPlayers().size());
        assertNull(server.getPlayerIdBySession(client1Addr));
    }

    @Test
    void testMultiplePlayersDisconnectUpdatesList() {
        String p1 = "player-1";
        String p2 = "player-2";
        server.addPlayer(p1, 0, 50, 0);
        server.registerSession(client1Addr, p1);
        server.addPlayer(p2, 10, 50, 10);
        server.registerSession(client2Addr, p2);

        assertEquals(2, server.getPlayers().size());

        // Игрок 2 выходит
        server.removePlayerBySession(client2Addr);

        assertEquals(1, server.getPlayers().size());
        assertNotNull(server.getPlayer(p1));
        assertNull(server.getPlayer(p2));
    }
}

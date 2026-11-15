package org.voxelgame.broadcasters;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.voxelgame.GameServer;
import org.voxelgame.aoi.AoiManager;
import org.voxelgame.proto.PlayersUpdatePacket;
import org.voxelgame.world.WorldConfig;

import java.io.IOException;
import java.net.InetSocketAddress;

import static org.junit.jupiter.api.Assertions.*;

class PlayersUpdateAoiTest {

    private GameServer server;
    private PlayersUpdateBroadcaster broadcaster;

    @BeforeEach
    void setUp() throws IOException {
        AoiManager aoi = new AoiManager(50.0f, 60.0f); // Радиус AOI = 50 блоков
        server = new GameServer(WorldConfig.overworld(), 12345, 0, null, aoi);
        broadcaster = new PlayersUpdateBroadcaster(server, server.getTransport(), aoi);
    }

    @AfterEach
    void tearDown() {
        server.stop();
    }

    @Test
    void testOnlyNearbyPlayersIncludedInUpdatePacket() {
        // Игрок 1: центр (0, 50, 0)
        String p1 = "player-1";
        server.addPlayer(p1, 0, 50, 0);
        server.registerSession(new InetSocketAddress("127.0.0.1", 1111), p1);

        // Игрок 2: рядом (20, 50, 20) -> расстояние ~28 блоков (меньше 50)
        String p2 = "player-2";
        server.addPlayer(p2, 20, 50, 20);
        server.registerSession(new InetSocketAddress("127.0.0.1", 2222), p2);

        // Игрок 3: далеко (500, 50, 500) -> расстояние ~707 блоков (сильно больше 50)
        String p3 = "player-3";
        server.addPlayer(p3, 500, 50, 500);
        server.registerSession(new InetSocketAddress("127.0.0.1", 3333), p3);

        // Формируем пакет для Игрока 1
        PlayersUpdatePacket updateForP1 = broadcaster.buildUpdatePacket(p1, server.getPlayer(p1).getState(), server.getPlayers());

        // Должен содержать только Игрока 2 (Игрок 3 отфильтрован по AOI)
        assertEquals(1, updateForP1.getPlayersCount());
        assertEquals(p2, updateForP1.getPlayers(0).getPlayerId());

        // Формируем пакет для далёкого Игрока 3
        PlayersUpdatePacket updateForP3 = broadcaster.buildUpdatePacket(p3, server.getPlayer(p3).getState(), server.getPlayers());

        // Для Игрока 3 никого нет рядом (0 игроков в пакете)
        assertEquals(0, updateForP3.getPlayersCount());
    }
}

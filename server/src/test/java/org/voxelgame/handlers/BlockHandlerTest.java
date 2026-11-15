package org.voxelgame.handlers;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.voxelgame.GameServer;
import org.voxelgame.blocks.Blocks;
import org.voxelgame.net.PacketEnvelope;
import org.voxelgame.net.PacketType;
import org.voxelgame.player.ServerPlayerController;
import org.voxelgame.proto.BreakBlockPacket;
import org.voxelgame.world.WorldConfig;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class BlockHandlerTest {

    private GameServer server;
    private BlockHandler handler;
    private final InetSocketAddress clientAddr = new InetSocketAddress("127.0.0.1", 12345);
    private final String playerId = "test-player";

    @BeforeEach
    void setUp() throws IOException {
        server = new GameServer(WorldConfig.overworld(), 12345, 0);
        handler = new BlockHandler(server);

        server.addPlayer(playerId, 8.5f, 50.0f, 8.5f);
        server.registerSession(clientAddr, playerId);
    }

    @AfterEach
    void tearDown() {
        server.stop();
    }

    @Test
    void testBreakBlockWithinReach() throws Exception {
        // Устанавливаем твёрдый блок рядом с игроком
        server.getWorld().setBlock(8, 49, 8, (short) 1);
        assertEquals((short) 1, server.getWorld().getBlock(8, 49, 8));

        // Игрок отправляет пакет на ломание (8, 49, 8)
        BreakBlockPacket packet = BreakBlockPacket.newBuilder()
                .setX(8).setY(49).setZ(8)
                .build();
        PacketEnvelope env = new PacketEnvelope(PacketType.BREAK_BLOCK, packet.toByteArray(), clientAddr);

        handler.handleBreak(env);

        // Блок должен стать воздухом
        assertEquals(Blocks.AIR, server.getWorld().getBlock(8, 49, 8));
    }

    @Test
    void testBreakBlockOutOfReachRejected() throws Exception {
        // Устанавливаем блок далеко (на расстоянии > 10 блоков)
        server.getWorld().setBlock(8, 70, 8, (short) 1);

        BreakBlockPacket packet = BreakBlockPacket.newBuilder()
                .setX(8).setY(70).setZ(8)
                .build();
        PacketEnvelope env = new PacketEnvelope(PacketType.BREAK_BLOCK, packet.toByteArray(), clientAddr);

        handler.handleBreak(env);

        // Блок НЕ должен быть сломан
        assertEquals((short) 1, server.getWorld().getBlock(8, 70, 8));
    }

    @Test
    void testBlockChangeListenerTriggered() {
        AtomicInteger count = new AtomicInteger(0);
        server.getWorld().setBlockChangeListener((x, y, z, blockType) -> {
            count.incrementAndGet();
        });

        server.getWorld().setBlock(8, 49, 8, (short) 2);
        assertEquals(1, count.get());

        // Повторная установка того же типа не вызывает слушатель
        server.getWorld().setBlock(8, 49, 8, (short) 2);
        assertEquals(1, count.get());
    }
}

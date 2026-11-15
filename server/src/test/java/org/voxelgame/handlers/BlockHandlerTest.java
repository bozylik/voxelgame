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
import org.voxelgame.proto.ChunkDeltaPacket;
import org.voxelgame.proto.ChunkDeltaRequestPacket;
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

    @Test
    void testChunkDeltaRecordedAndRetrieved() {
        // Чанк (1, 2): x от 16 до 31, z от 32 до 47
        int gx = 17;
        int gy = 64;
        int gz = 33;
        short newType = 5;

        // До изменения дельт нет
        assertNull(server.getWorld().getChunkDeltaPacket(1, 2));

        // Модифицируем блок
        server.getWorld().setBlock(gx, gy, gz, newType);

        ChunkDeltaPacket packet = server.getWorld().getChunkDeltaPacket(1, 2);
        assertNotNull(packet);
        assertEquals(1, packet.getChunkX());
        assertEquals(2, packet.getChunkZ());
        assertEquals(1, packet.getDeltasCount());

        var delta = packet.getDeltas(0);
        assertEquals(1, delta.getLocalX());
        assertEquals(64, delta.getY());
        assertEquals(1, delta.getLocalZ());
        assertEquals(newType, delta.getBlockType());
    }

    @Test
    void testHandleChunkDeltaRequest() throws Exception {
        // Модифицируем блок в чанке (0, 0)
        server.getWorld().setBlock(2, 50, 3, (short) 7);

        ChunkDeltaRequestPacket request = ChunkDeltaRequestPacket.newBuilder()
                .setChunkX(0)
                .setChunkZ(0)
                .build();
        PacketEnvelope env = new PacketEnvelope(PacketType.CHUNK_DELTA_REQUEST, request.toByteArray(), clientAddr);

        assertDoesNotThrow(() -> handler.handleChunkDeltaRequest(env));

        // Запрос дельт для неизмененного чанка тоже отрабатывает без ошибок
        ChunkDeltaRequestPacket emptyReq = ChunkDeltaRequestPacket.newBuilder()
                .setChunkX(99)
                .setChunkZ(99)
                .build();
        PacketEnvelope emptyEnv = new PacketEnvelope(PacketType.CHUNK_DELTA_REQUEST, emptyReq.toByteArray(), clientAddr);
        assertDoesNotThrow(() -> handler.handleChunkDeltaRequest(emptyEnv));
    }
}

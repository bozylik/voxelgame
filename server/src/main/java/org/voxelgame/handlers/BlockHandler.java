package org.voxelgame.handlers;

import com.google.protobuf.InvalidProtocolBufferException;
import org.voxelgame.GameServer;
import org.voxelgame.blocks.Blocks;
import org.voxelgame.net.PacketEnvelope;
import org.voxelgame.net.PacketType;
import org.voxelgame.player.PlayerPhysics;
import org.voxelgame.player.ServerPlayerController;
import org.voxelgame.proto.BreakBlockPacket;
import org.voxelgame.proto.ChunkDeltaPacket;
import org.voxelgame.proto.ChunkDeltaRequestPacket;
import org.voxelgame.proto.PlaceBlockPacket;
import org.voxelgame.world.BlockRaycaster;
import org.voxelgame.world.Chunk;

import java.io.IOException;
import java.util.logging.Logger;

/**
 * Обработчик действий с блоками: ломание/установка.
 */
public class BlockHandler {

    private static final Logger LOG = Logger.getLogger(BlockHandler.class.getName());
    private static final float MAX_REACH = BlockRaycaster.DEFAULT_MAX_REACH + 1.0f; // запас на задержку сети
    private static final float MAX_REACH_SQ = MAX_REACH * MAX_REACH;

    private final GameServer server;

    public BlockHandler(GameServer server) {
        this.server = server;
    }

    public void handleBreak(PacketEnvelope env) throws InvalidProtocolBufferException {
        ServerPlayerController ctrl = server.getPlayerBySession(env.sender);
        if (ctrl == null) {
            LOG.warning("BREAK_BLOCK from unregistered session: " + env.sender);
            return;
        }

        BreakBlockPacket packet = BreakBlockPacket.parseFrom(env.body);
        int bx = packet.getX();
        int by = packet.getY();
        int bz = packet.getZ();

        // 1. Проверяем валидность блока в мире
        short currentBlock = server.getWorld().getBlock(bx, by, bz);
        if (currentBlock == Blocks.AIR) {
            return;
        }

        // 2. Валидация дистанции игрока
        float px = ctrl.getState().getX();
        float py = ctrl.getState().getY() + ctrl.getState().getHalfHeight();
        float pz = ctrl.getState().getZ();

        float dx = px - (bx + 0.5f);
        float dy = py - (by + 0.5f);
        float dz = pz - (bz + 0.5f);
        float distSq = dx * dx + dy * dy + dz * dz;

        if (distSq > MAX_REACH_SQ) {
            LOG.warning("Player " + server.getPlayerIdBySession(env.sender) +
                    " tried to break block out of reach (distSq=" + distSq + ")");
            // Отправляем текущее состояние блока обратно клиенту для отката предсказания
            server.sendBlockChanged(env.sender, bx, by, bz, currentBlock);
            return;
        }

        // 3. Устанавливаем воздух (ServerWorldManager уведомит слушателя и разошлёт пакет всем клиентам)
        server.getWorld().setBlock(bx, by, bz, Blocks.AIR);
    }

    public void handlePlace(PacketEnvelope env) throws InvalidProtocolBufferException {
        ServerPlayerController ctrl = server.getPlayerBySession(env.sender);
        if (ctrl == null) {
            LOG.warning("PLACE_BLOCK from unregistered session: " + env.sender);
            return;
        }

        PlaceBlockPacket packet = PlaceBlockPacket.parseFrom(env.body);
        int bx = packet.getX();
        int by = packet.getY();
        int bz = packet.getZ();
        short blockType = (short) packet.getBlockType();

        // 1. Проверяем валидность типа блока
        if (blockType <= Blocks.AIR || Blocks.getBlockType(blockType) == null || !Blocks.getBlockType(blockType).isSolid) {
            LOG.warning("Player " + server.getPlayerIdBySession(env.sender) + " sent invalid blockType=" + blockType);
            return;
        }

        // 2. Проверяем границы высоты
        if (by < 0 || by >= Chunk.HEIGHT) {
            return;
        }

        // 3. Проверяем, что целевая позиция свободна (воздух)
        if (server.getWorld().getBlock(bx, by, bz) != Blocks.AIR) {
            server.sendBlockChanged(env.sender, bx, by, bz, server.getWorld().getBlock(bx, by, bz));
            return;
        }

        // 4. Валидация дистанции игрока
        float px = ctrl.getState().getX();
        float py = ctrl.getState().getY() + ctrl.getState().getHalfHeight();
        float pz = ctrl.getState().getZ();

        float dx = px - (bx + 0.5f);
        float dy = py - (by + 0.5f);
        float dz = pz - (bz + 0.5f);
        float distSq = dx * dx + dy * dy + dz * dz;

        if (distSq > MAX_REACH_SQ) {
            LOG.warning("Player " + server.getPlayerIdBySession(env.sender) +
                    " tried to place block out of reach (distSq=" + distSq + ")");
            server.sendBlockChanged(env.sender, bx, by, bz, Blocks.AIR);
            return;
        }

        // 5. Проверяем, что блок не ставится внутрь игроков
        for (ServerPlayerController player : server.getPlayers().values()) {
            if (PlayerPhysics.intersectsBlock(player.getState(), bx, by, bz)) {
                server.sendBlockChanged(env.sender, bx, by, bz, Blocks.AIR);
                return;
            }
        }

        // 6. Устанавливаем блок в мир (ServerWorldManager уведомит слушателя и разошлёт пакет всем клиентам)
        server.getWorld().setBlock(bx, by, bz, blockType);
    }

    public void handleChunkDeltaRequest(PacketEnvelope env) throws InvalidProtocolBufferException {
        ChunkDeltaRequestPacket request = ChunkDeltaRequestPacket.parseFrom(env.body);
        ChunkDeltaPacket deltaPacket = server.getWorld().getChunkDeltaPacket(request.getChunkX(), request.getChunkZ());

        if (deltaPacket != null && deltaPacket.getDeltasCount() > 0) {
            try {
                server.getTransport().send(PacketType.CHUNK_DELTA, deltaPacket.toByteArray(), env.sender);
            } catch (IOException e) {
                LOG.warning("Failed to send CHUNK_DELTA to " + env.sender + ": " + e.getMessage());
            }
        }
    }
}

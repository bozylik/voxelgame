package org.voxelgame.handlers;

import com.google.protobuf.InvalidProtocolBufferException;
import org.voxelgame.GameServer;
import org.voxelgame.blocks.Blocks;
import org.voxelgame.net.PacketEnvelope;
import org.voxelgame.net.PacketType;
import org.voxelgame.player.ServerPlayerController;
import org.voxelgame.proto.BreakBlockPacket;
import org.voxelgame.proto.ChunkDeltaPacket;
import org.voxelgame.proto.ChunkDeltaRequestPacket;
import org.voxelgame.world.BlockRaycaster;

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

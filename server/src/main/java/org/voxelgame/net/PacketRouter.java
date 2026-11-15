package org.voxelgame.net;

import org.voxelgame.GameServer;
import org.voxelgame.handlers.BlockHandler;
import org.voxelgame.handlers.MovementHandler;
import org.voxelgame.handlers.SessionHandler;

import java.util.Queue;
import java.util.logging.Logger;

public class PacketRouter {

    private static final Logger LOG = Logger.getLogger(PacketRouter.class.getName());

    private final GameServer server;
    private final SessionHandler sessionHandler;
    private final MovementHandler movementHandler;
    private final BlockHandler blockHandler;

    public PacketRouter(GameServer server, SessionHandler sessionHandler, MovementHandler movementHandler, BlockHandler blockHandler) {
        this.server = server;
        this.sessionHandler = sessionHandler;
        this.movementHandler = movementHandler;
        this.blockHandler = blockHandler;
    }

    public void dispatch(Queue<PacketEnvelope> incoming) {
        PacketEnvelope env;
        while ((env = incoming.poll()) != null) {
            try {
                if (env.sender != null) {
                    server.touchSession(env.sender);
                }
                switch (env.type) {
                    case HELLO:
                        sessionHandler.handleHello(env);
                        break;
                    case INPUT:
                        movementHandler.handleInput(env);
                        break;
                    case BREAK_BLOCK:
                        blockHandler.handleBreak(env);
                        break;
                    case PLACE_BLOCK:
                        blockHandler.handlePlace(env);
                        break;
                    case CHUNK_DELTA_REQUEST:
                        blockHandler.handleChunkDeltaRequest(env);
                        break;
                    case DISCONNECT:
                        sessionHandler.handleDisconnect(env);
                        break;
                    case HELLO_ACK:
                    case STATE:
                    case BLOCK_CHANGED:
                    case PLAYERS_UPDATE:
                    case CHUNK:
                    case CHUNK_DELTA:
                        LOG.warning("Server received " + env.type + " (unexpected)");
                        break;
                    default:
                        LOG.warning("Unknown packet type: " + env.type);
                }
            } catch (Exception e) {
                LOG.severe("Error handling packet " + env.type + ": " + e.getMessage());
            }
        }
    }
}
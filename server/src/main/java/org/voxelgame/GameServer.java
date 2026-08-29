package org.voxelgame;

import org.voxelgame.handlers.MovementHandler;
import org.voxelgame.handlers.SessionHandler;
import org.voxelgame.net.PacketRouter;
import org.voxelgame.net.PacketType;
import org.voxelgame.net.UdpTransport;
import org.voxelgame.net.proto.StateMapper;
import org.voxelgame.player.InputCommand;
import org.voxelgame.player.PlayerState;
import org.voxelgame.player.ServerPlayerController;
import org.voxelgame.proto.StatePacket;
import org.voxelgame.world.ServerWorldManager;
import org.voxelgame.world.WorldConfig;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

public class GameServer {

    public static final int PORT = 7777;
    public static final int SEED = 1231123;
    private static final float MAX_FRAME_TIME = 0.25f;

    private final ServerWorldManager world;
    private static final Logger LOG = Logger.getLogger(GameServer.class.getName());
    private final Map<String, ServerPlayerController> players = new ConcurrentHashMap<>();
    private final Map<InetSocketAddress, String> sessionToPlayer = new ConcurrentHashMap<>();
    private final Map<String, InetSocketAddress> playerToSession = new ConcurrentHashMap<>();
    private final UdpTransport transport;
    private final PacketRouter router;
    private volatile boolean running = true;

    public GameServer(WorldConfig config, int seed) throws IOException {
        this.world = new ServerWorldManager(config, seed);
        this.transport = new UdpTransport(PORT);

        float spawnY = world.getHighestBlockY(8.5f, 8.5f) + 2f;
        SessionHandler sessionHandler = new SessionHandler(this, transport, seed, 8.5f, spawnY, 8.5f);
        MovementHandler movementHandler = new MovementHandler(this);
        this.router = new PacketRouter(sessionHandler, movementHandler);

        // TODO: добавить MovementHandler, BlockHandler в router
    }

    public ServerPlayerController addPlayer(String id, float x, float y, float z) {
        PlayerState state = new PlayerState();
        state.setPosition(x, y, z);
        ServerPlayerController controller = new ServerPlayerController(state, world);
        players.put(id, controller);
        return controller;
    }

    public void enqueueCommand(String playerId, InputCommand cmd) {
        ServerPlayerController c = players.get(playerId);
        if (c != null) c.enqueueCommand(cmd);
    }

    /** Один игровой тик: разбор пакетов + физика всех игроков. */
    public void tick(float tpf) {
        // Разбор пакетов перед физикой
        router.dispatch(transport.getIncoming());

        // Физика всех игроков
        for (ServerPlayerController c : players.values()) {
            c.processPendingCommands(tpf);
        }

        // ← НОВОЕ: рассылка состояния каждому игроку
        for (Map.Entry<String, ServerPlayerController> entry : players.entrySet()) {
            String playerId = entry.getKey();
            ServerPlayerController ctrl = entry.getValue();
            InetSocketAddress addr = getSessionAddress(playerId);
            if (addr == null) continue;   // ещё не подключён

            try {
                StatePacket packet = StateMapper.toPacket(ctrl.getState(), ctrl.getLastAckedCmd());
                transport.send(PacketType.STATE, packet.toByteArray(), addr);
            } catch (IOException e) {
                LOG.warning("Failed to send STATE to " + playerId + ": " + e.getMessage());
            }
        }
    }

    /** Реальный цикл сервера (фиксированный тикрейт). */
    public void run() {
        long lastTick = System.nanoTime();
        long lastHeartbeat = lastTick;
        int tickCount = 0;
        float accumulator = 0f;

        while (running) {
            long now = System.nanoTime();
            float elapsed = (now - lastTick) / 1_000_000_000f;
            lastTick = now;

            // Защита от спирали
            if (elapsed > MAX_FRAME_TIME) {
                elapsed = MAX_FRAME_TIME;
            }

            accumulator += elapsed;

            // Фиксированные тики
            while (accumulator >= Simulation.TICK_DURATION) {
                tick(Simulation.TICK_DURATION);
                tickCount++;
                accumulator -= Simulation.TICK_DURATION;
            }

            // Heartbeat раз в секунду
            if ((now - lastHeartbeat) >= 1_000_000_000L) {
                lastHeartbeat = now;
                System.out.printf("[heartbeat] alive, ticks=%d, players=%d%n",
                        tickCount, players.size());
            }

            try { Thread.sleep(1); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
        }
    }

    public void stop() {
        running = false;
        transport.stop();
    }

    public void registerSession(InetSocketAddress address, String playerId) {
        sessionToPlayer.put(address, playerId);
        playerToSession.put(playerId, address);
    }

    public String getPlayerIdBySession(InetSocketAddress address) {
        return sessionToPlayer.get(address);
    }

    public ServerPlayerController getPlayerBySession(InetSocketAddress address) {
        String id = sessionToPlayer.get(address);
        return id != null ? players.get(id) : null;
    }

    // Новый метод
    public InetSocketAddress getSessionAddress(String playerId) {
        return playerToSession.get(playerId);
    }

    public ServerWorldManager getWorld() { return world; }
    public Map<String, ServerPlayerController> getPlayers() { return players; }
    public UdpTransport getTransport() { return transport; }

    // ─── Запуск сервера с сетью ────────────────────────────────
    public static void main(String[] args) {
        try {
            GameServer server = new GameServer(WorldConfig.overworld(), SEED);
            System.out.println("Server started on port " + PORT + ", seed=" + SEED);
            System.out.println("Waiting for client connections...");

            // Запуск с сетью (блокирующий)
            server.run();

        } catch (IOException e) {
            System.err.println("Failed to start server: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }
}
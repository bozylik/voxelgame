package org.voxelgame;

import org.voxelgame.aoi.AoiManager;
import org.voxelgame.broadcasters.StateBroadcaster;
import org.voxelgame.handlers.BlockHandler;
import org.voxelgame.handlers.MovementHandler;
import org.voxelgame.broadcasters.PlayersUpdateBroadcaster;  // ← НОВОЕ
import org.voxelgame.handlers.SessionHandler;
import org.voxelgame.net.PacketRouter;
import org.voxelgame.net.PacketType;
import org.voxelgame.net.UdpTransport;
import org.voxelgame.net.proto.StateMapper;
import org.voxelgame.player.InputCommand;
import org.voxelgame.player.PlayerState;
import org.voxelgame.player.ServerPlayerController;
import org.voxelgame.proto.BlockChangedPacket;
import org.voxelgame.proto.StatePacket;
import org.voxelgame.world.ServerWorldManager;
import org.voxelgame.world.WorldConfig;
import org.voxelgame.world.storage.FileWorldStorage;
import org.voxelgame.world.storage.WorldStorage;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

public class GameServer {

    public static final int PORT = 7777;
    public static final int SEED = 1231123;
    public static final Path DEFAULT_SAVE_DIR = Path.of("world_save");
    private static final float MAX_FRAME_TIME = 0.25f;
    private static final long AUTOSAVE_INTERVAL_NS = 30_000_000_000L; // Автосохранение каждые 30 секунд

    private final ServerWorldManager world;
    private static final Logger LOG = Logger.getLogger(GameServer.class.getName());
    private final Map<String, ServerPlayerController> players = new ConcurrentHashMap<>();
    private final Map<InetSocketAddress, String> sessionToPlayer = new ConcurrentHashMap<>();
    private final Map<String, InetSocketAddress> playerToSession = new ConcurrentHashMap<>();
    private final Map<InetSocketAddress, Long> sessionLastActivity = new ConcurrentHashMap<>();
    private static final long SESSION_TIMEOUT_MS = 5000; // 5 сек без пакетов = таймаут

    private final UdpTransport transport;
    private final PacketRouter router;
    private final StateBroadcaster stateBroadcaster;
    private final PlayersUpdateBroadcaster playersUpdateBroadcaster;
    private final AoiManager aoiManager;
    private volatile boolean running = true;

    public GameServer(WorldConfig config, int seed) throws IOException {
        this(config, seed, PORT, DEFAULT_SAVE_DIR);
    }

    public GameServer(WorldConfig config, int seed, int port) throws IOException {
        this(config, seed, port, (WorldStorage) null);
    }

    public GameServer(WorldConfig config, int seed, int port, Path saveDir) throws IOException {
        this(config, seed, port, saveDir != null ? new FileWorldStorage(saveDir) : null);
    }

    public GameServer(WorldConfig config, int seed, int port, WorldStorage storage) throws IOException {
        this(config, seed, port, storage, new AoiManager());
    }

    public GameServer(WorldConfig config, int seed, int port, WorldStorage storage, AoiManager aoiManager) throws IOException {
        this.world = new ServerWorldManager(config, seed, storage);
        this.world.setBlockChangeListener(this::broadcastBlockChanged);
        this.transport = new UdpTransport(port);
        this.aoiManager = aoiManager != null ? aoiManager : new AoiManager();

        float spawnY = world.getHighestBlockY(8.5f, 8.5f) + 2f;
        SessionHandler sessionHandler = new SessionHandler(this, transport, seed, 8.5f, spawnY, 8.5f);
        MovementHandler movementHandler = new MovementHandler(this);
        BlockHandler blockHandler = new BlockHandler(this);
        this.router = new PacketRouter(this, sessionHandler, movementHandler, blockHandler);

        this.stateBroadcaster = new StateBroadcaster(this, transport);
        this.playersUpdateBroadcaster = new PlayersUpdateBroadcaster(this, transport, this.aoiManager);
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

    /** Один игровой тик: разбор пакетов + физика всех игроков + рассылка состояний. */
    public void tick(float tpf) {
        // 1. Разбор входящих пакетов
        router.dispatch(transport.getIncoming());

        // 2. Проверка таймаутов неактивных сессий
        checkSessionTimeouts();

        // 3. Физика всех игроков
        for (ServerPlayerController c : players.values()) {
            c.processPendingCommands(tpf);
        }

        // 4. Рассылка исходящих пакетов
        stateBroadcaster.broadcastToAll();
        playersUpdateBroadcaster.broadcastPositions();
    }

    /** Реальный цикл сервера (фиксированный тикрейт). */
    public void run() {
        long lastTick = System.nanoTime();
        long lastHeartbeat = lastTick;
        long lastAutosave = lastTick;
        int tickCount = 0;
        float accumulator = 0f;

        while (running) {
            long now = System.nanoTime();
            float elapsed = (now - lastTick) / 1_000_000_000f;
            lastTick = now;

            if (elapsed > MAX_FRAME_TIME) {
                elapsed = MAX_FRAME_TIME;
            }

            accumulator += elapsed;

            while (accumulator >= Simulation.TICK_DURATION) {
                tick(Simulation.TICK_DURATION);
                tickCount++;
                accumulator -= Simulation.TICK_DURATION;
            }

            if ((now - lastHeartbeat) >= 1_000_000_000L) {
                lastHeartbeat = now;
                System.out.printf("[heartbeat] alive, ticks=%d, players=%d%n",
                        tickCount, players.size());
            }

            if ((now - lastAutosave) >= AUTOSAVE_INTERVAL_NS) {
                lastAutosave = now;
                world.save();
            }

            try { Thread.sleep(1); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
        }
    }

    public void stop() {
        running = false;
        world.save();
        try {
            world.getStorage().close();
        } catch (Exception ignored) {}
        for (InetSocketAddress addr : sessionToPlayer.keySet()) {
            try {
                transport.send(PacketType.DISCONNECT, new byte[0], addr);
            } catch (Exception ignored) {}
        }
        players.clear();
        sessionToPlayer.clear();
        playerToSession.clear();
        sessionLastActivity.clear();
        transport.stop();
    }

    public void registerSession(InetSocketAddress address, String playerId) {
        sessionToPlayer.put(address, playerId);
        playerToSession.put(playerId, address);
        sessionLastActivity.put(address, System.currentTimeMillis());
    }

    public void touchSession(InetSocketAddress address) {
        sessionLastActivity.put(address, System.currentTimeMillis());
    }

    public void removePlayer(String playerId) {
        InetSocketAddress addr = playerToSession.remove(playerId);
        if (addr != null) {
            sessionToPlayer.remove(addr);
            sessionLastActivity.remove(addr);
        }
        players.remove(playerId);
        LOG.info("Player removed: " + playerId + ", remaining players: " + players.size());
    }

    public void removePlayerBySession(InetSocketAddress address) {
        String playerId = sessionToPlayer.get(address);
        if (playerId != null) {
            removePlayer(playerId);
        } else {
            sessionLastActivity.remove(address);
        }
    }

    private void checkSessionTimeouts() {
        long now = System.currentTimeMillis();
        for (Map.Entry<InetSocketAddress, Long> entry : sessionLastActivity.entrySet()) {
            if (now - entry.getValue() > SESSION_TIMEOUT_MS) {
                InetSocketAddress addr = entry.getKey();
                String playerId = sessionToPlayer.get(addr);
                LOG.info("Session timed out: " + addr + (playerId != null ? " (" + playerId + ")" : ""));
                if (playerId != null) {
                    removePlayer(playerId);
                } else {
                    sessionLastActivity.remove(addr);
                }
            }
        }
    }

    public String getPlayerIdBySession(InetSocketAddress address) {
        return sessionToPlayer.get(address);
    }

    public ServerPlayerController getPlayerBySession(InetSocketAddress address) {
        String id = sessionToPlayer.get(address);
        return id != null ? players.get(id) : null;
    }

    public InetSocketAddress getSessionAddress(String playerId) {
        return playerToSession.get(playerId);
    }

    public ServerWorldManager getWorld() { return world; }
    public Map<String, ServerPlayerController> getPlayers() { return players; }
    public ServerPlayerController getPlayer(String id) { return players.get(id); }
    public UdpTransport getTransport() { return transport; }
    public AoiManager getAoiManager() { return aoiManager; }

    public void broadcastBlockChanged(int x, int y, int z, short blockType) {
        BlockChangedPacket packet = BlockChangedPacket.newBuilder()
                .setX(x)
                .setY(y)
                .setZ(z)
                .setBlockType(blockType)
                .build();
        byte[] body = packet.toByteArray();
        for (Map.Entry<InetSocketAddress, String> entry : sessionToPlayer.entrySet()) {
            InetSocketAddress addr = entry.getKey();
            String playerId = entry.getValue();
            ServerPlayerController ctrl = players.get(playerId);
            if (ctrl == null) continue;

            // Фильтрация событий блоков по зоне интереса (AOI)
            if (!aoiManager.isInterestedInBlock(ctrl.getState(), x, y, z)) {
                continue;
            }

            try {
                transport.send(PacketType.BLOCK_CHANGED, body, addr);
            } catch (IOException e) {
                LOG.warning("Failed to send BLOCK_CHANGED to " + addr + ": " + e.getMessage());
            }
        }
    }

    public void sendBlockChanged(InetSocketAddress destination, int x, int y, int z, short blockType) {
        BlockChangedPacket packet = BlockChangedPacket.newBuilder()
                .setX(x)
                .setY(y)
                .setZ(z)
                .setBlockType(blockType)
                .build();
        try {
            transport.send(PacketType.BLOCK_CHANGED, packet.toByteArray(), destination);
        } catch (IOException e) {
            LOG.warning("Failed to send BLOCK_CHANGED to " + destination + ": " + e.getMessage());
        }
    }

    public static void main(String[] args) {
        try {
            GameServer server = new GameServer(WorldConfig.overworld(), SEED);
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                System.out.println("\n[Server] Shutdown hook triggered, saving world state...");
                server.stop();
                System.out.println("[Server] World saved successfully. Goodbye!");
            }));

            System.out.println("Server started on port " + PORT + ", seed=" + SEED);
            System.out.println("Save directory: " + DEFAULT_SAVE_DIR.toAbsolutePath());
            System.out.println("Waiting for client connections...");
            server.run();
        } catch (IOException e) {
            System.err.println("Failed to start server: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }
}
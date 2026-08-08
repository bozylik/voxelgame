package org.voxelgame;

import org.voxelgame.player.InputCommand;
import org.voxelgame.player.PlayerState;
import org.voxelgame.player.ServerPlayerController;
import org.voxelgame.world.ServerWorldManager;
import org.voxelgame.world.WorldConfig;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class GameServer {

    private final ServerWorldManager world;
    private final Map<String, ServerPlayerController> players = new ConcurrentHashMap<>();
    private volatile boolean running = true;

    public GameServer(WorldConfig config, int seed) {
        this.world = new ServerWorldManager(config, seed);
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

    /** Один игровой тик: физика всех игроков. */
    public void tick(float tpf) {
        for (ServerPlayerController c : players.values()) {
            c.processPendingCommands(tpf);
        }
        // TODO: обновление мира (мобы, предметы и т.п.)
    }

    /** Реальный цикл сервера (фиксированный тикрейт). */
    public void run() {
        long lastTick = System.nanoTime();
        while (running) {
            long now = System.nanoTime();
            float elapsed = (now - lastTick) / 1_000_000_000f;
            if (elapsed >= Simulation.TICK_DURATION) {
                lastTick = now;
                tick(Simulation.TICK_DURATION);
            }
            try { Thread.sleep(1); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
        }
    }

    public void stop() { running = false; }
    public ServerWorldManager getWorld() { return world; }
    public Map<String, ServerPlayerController> getPlayers() { return players; }

    // ─── Headless-проверка ядра (временная) ────────────────────
    public static void main(String[] args) {
        GameServer server = new GameServer(WorldConfig.overworld(), 1231123);

        float spawnX = 8.5f, spawnZ = 8.5f;
        float spawnY = server.getWorld().getHighestBlockY(spawnX, spawnZ) + 50f;
        ServerPlayerController player = server.addPlayer("test", spawnX, spawnY, spawnZ);

        System.out.println("server started (headless). spawn: y=" + spawnY);

        // 3 секунды симуляции (60 тиков) без ввода — игрок должен упасть и приземлиться
        for (int i = 0; i < 100; i++) {
            server.tick(Simulation.TICK_DURATION);
            if (i % 10 == 0) {
                PlayerState s = player.getState();
                System.out.printf("tick %2d | y=%.3f | onGround=%b%n", i, s.getY(), s.isOnGround());
            }
        }
        System.out.println("result: onGround=" + player.getState().isOnGround() + " " + player.getState().getY());
    }
}
package org.voxelgame.net;

import com.google.protobuf.InvalidProtocolBufferException;
import org.voxelgame.Simulation;
import org.voxelgame.blocks.Blocks;
import org.voxelgame.net.proto.CommandMapper;
import org.voxelgame.net.proto.StateMapper;
import org.voxelgame.player.InputCommand;
import org.voxelgame.player.PlayerPhysics;
import org.voxelgame.player.PlayerState;
import org.voxelgame.player.RemotePlayerManager;
import org.voxelgame.proto.BlockChangedPacket;
import org.voxelgame.proto.BreakBlockPacket;
import org.voxelgame.proto.PlaceBlockPacket;
import org.voxelgame.proto.ChunkDeltaPacket;
import org.voxelgame.proto.ChunkDeltaRequestPacket;
import org.voxelgame.proto.InputCommandPacket;
import org.voxelgame.proto.StatePacket;
import org.voxelgame.world.ClientWorldManager;
import org.voxelgame.world.WorldManager;
import org.voxelgame.proto.PlayersUpdatePacket;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.LinkedList;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.logging.Logger;

/**
 * Сетевая сессия с Client-Side Prediction и Reconciliation.
 *
 * Prediction: применяет команду локально сразу (мгновенный отклик).
 * Reconciliation: при получении STATE от сервера сверяет и корректирует.
 * Replay: переигрывает неподтверждённые команды поверх серверного состояния.
 */
public class RemoteGameSession implements GameSession {

    private static final Logger LOG = Logger.getLogger(RemoteGameSession.class.getName());

    private final PlayerState state;
    private final WorldManager world;  // ← НОВОЕ: для локальной физики
    private final DatagramSocket socket;
    private final InetSocketAddress serverAddress;

    private int seed;
    private float spawnX, spawnY, spawnZ;
    private boolean connected = false;

    /** Поток приёма пакетов от сервера. */
    private Thread receiverThread;
    private volatile boolean running = true;
    private volatile Runnable onReconciliation;

    public record BlockChange(int x, int y, int z, short blockType) {}

    private RemotePlayerManager playerManager;
    // ─── Потокобезопасные буферы для prediction/reconciliation ───
    private final Queue<InputCommand> pendingInputs = new ConcurrentLinkedQueue<>();
    private final Queue<BlockChange> pendingBlockChanges = new ConcurrentLinkedQueue<>();
    private final Queue<ChunkDeltaPacket> pendingChunkDeltas = new ConcurrentLinkedQueue<>();
    private volatile StatePacket pendingStatePacket;
    private volatile PlayersUpdatePacket pendingPlayersUpdate;

    public RemoteGameSession(PlayerState state, WorldManager world, String host, int port) throws IOException {
        this.state = state;
        this.world = world;  // ← сохраняем для prediction
        this.socket = new DatagramSocket();
        this.serverAddress = new InetSocketAddress(host, port);

        // Сначала подключаемся (main thread читает сокет)
        connect();

        // Потом запускаем receiver (он начнёт читать STATE)
        startReceiver();
    }

    /** Отправляет HELLO и ждёт HELLO_ACK (seed + спавн). */
    private void connect() throws IOException {
        // Отправляем HELLO (тип=0, пустое тело)
        byte[] hello = new byte[]{ (byte) PacketType.HELLO.getCode() };
        socket.send(new DatagramPacket(hello, hello.length, serverAddress));
        LOG.info("Sent HELLO to " + serverAddress);

        // Ждём HELLO_ACK (с таймаутом 3 сек), игнорируя другие пакеты
        byte[] buf = new byte[1024];
        socket.setSoTimeout(3000);

        try {
            while (true) {
                DatagramPacket resp = new DatagramPacket(buf, buf.length);
                socket.receive(resp);

                int type = buf[0] & 0xFF;

                // Игнорируем все пакеты, кроме HELLO_ACK
                if (type != PacketType.HELLO_ACK.getCode()) {
                    LOG.fine("Ignoring packet type=" + type + ", waiting for HELLO_ACK");
                    continue;
                }

                // Получили HELLO_ACK — парсим
                ByteBuffer body = ByteBuffer.wrap(buf, 1, resp.getLength() - 1)
                        .order(ByteOrder.LITTLE_ENDIAN);
                seed = body.getInt();
                spawnX = body.getFloat();
                spawnY = body.getFloat();
                spawnZ = body.getFloat();

                LOG.info(String.format("Connected: seed=%d, spawn=(%.1f, %.1f, %.1f)",
                        seed, spawnX, spawnY, spawnZ));

                // Применяем спавн к состоянию
                state.setPosition(spawnX, spawnY, spawnZ);
                connected = true;
                break;  // выходим из цикла
            }
        } catch (IOException e) {
            LOG.severe("Failed to connect: " + e.getMessage());
            throw e;
        } finally {
            socket.setSoTimeout(0);  // убираем таймаут
        }
    }

    /** Поток приёма сетевых пакетов от сервера. */
    private void startReceiver() {
        receiverThread = new Thread(() -> {
            byte[] buf = new byte[4096];
            while (running) {
                try {
                    DatagramPacket packet = new DatagramPacket(buf, buf.length);
                    socket.receive(packet);

                    if (packet.getLength() < 1) continue;

                    int type = buf[0] & 0xFF;
                    if (type == PacketType.STATE.getCode()) {
                        byte[] body = new byte[packet.getLength() - 1];
                        System.arraycopy(buf, 1, body, 0, body.length);
                        try {
                            pendingStatePacket = StatePacket.parseFrom(body);
                        } catch (InvalidProtocolBufferException e) {
                            LOG.warning("Failed to parse STATE: " + e.getMessage());
                        }
                    }

                    if (type == PacketType.PLAYERS_UPDATE.getCode()) {
                        byte[] body = new byte[packet.getLength() - 1];
                        System.arraycopy(buf, 1, body, 0, body.length);
                        try {
                            pendingPlayersUpdate = PlayersUpdatePacket.parseFrom(body);
                        } catch (InvalidProtocolBufferException e) {
                            LOG.warning("Failed to parse PLAYERS_UPDATE: " + e.getMessage());
                        }
                    }

                    if (type == PacketType.BLOCK_CHANGED.getCode()) {
                        byte[] body = new byte[packet.getLength() - 1];
                        System.arraycopy(buf, 1, body, 0, body.length);
                        handleBlockChanged(body);
                    }

                    if (type == PacketType.CHUNK_DELTA.getCode()) {
                        byte[] body = new byte[packet.getLength() - 1];
                        System.arraycopy(buf, 1, body, 0, body.length);
                        try {
                            pendingChunkDeltas.add(ChunkDeltaPacket.parseFrom(body));
                        } catch (InvalidProtocolBufferException e) {
                            LOG.warning("Failed to parse CHUNK_DELTA: " + e.getMessage());
                        }
                    }

                    if (type == PacketType.DISCONNECT.getCode()) {
                        LOG.info("Received DISCONNECT from server");
                        connected = false;
                    }
                } catch (IOException e) {
                    if (running) {
                        LOG.warning("Receive error: " + e.getMessage());
                    }
                }
            }
        }, "RemoteGameSession-Receiver");
        receiverThread.setDaemon(true);
        receiverThread.start();
    }

    /**
     * Потокобезопасная сверка в главном потоке: Reconciliation + Replay.
     *
     * 1. Удаляем подтверждённые команды из буфера.
     * 2. Проверяем replay на отдельном testState, не дёргая локальную физику, если всё сходится.
     * 3. Корректируем только при реальном расхождении (> 5 см).
     */
    private void reconcile(StatePacket packet) {
        int ackedId = packet.getSequenceId();

        // 1. Удаляем подтверждённые команды
        while (!pendingInputs.isEmpty() && pendingInputs.peek().sequenceId <= ackedId) {
            pendingInputs.poll();
        }

        // 2. Симулируем replay на отдельном объекте, чтобы не нарушать плавность при совпадении
        PlayerState testState = new PlayerState();
        StateMapper.applyTo(packet, testState);

        for (InputCommand cmd : pendingInputs) {
            PlayerPhysics.step(testState, cmd, world);
        }

        // 3. Проверяем реальное расхождение
        float dx = testState.getX() - state.getX();
        float dy = testState.getY() - state.getY();
        float dz = testState.getZ() - state.getZ();
        float distSq = dx * dx + dy * dy + dz * dz;

        // Порог: 0.05 блока (5 см). В пределах микропогрешности локальное состояние не трогаем!
        float threshold = 0.05f;
        if (distSq > threshold * threshold) {
            state.setPosition(testState.getX(), testState.getY(), testState.getZ());
            state.setVelocity(testState.getVx(), testState.getVy(), testState.getVz());
            state.setOnGround(testState.isOnGround());

            Runnable cb = onReconciliation;
            if (cb != null) {
                cb.run();
            }
        }
    }

    /**
     * НОВОЕ: Prediction + отправка на сервер.
     *
     * 1. Сохраняем команду в буфер (для replay).
     * 2. Применяем команду локально (prediction — мгновенный отклик).
     * 3. Отправляем команду на сервер.
     */
    @Override
    public void sendCommand(InputCommand cmd) {
        if (!connected) return;

        // 1. Сохраняем в буфер (для replay при reconciliation)
        pendingInputs.add(cmd);

        // 2. Prediction: применяем команду локально СРАЗУ
        PlayerPhysics.step(state, cmd, world);

        // 3. Отправляем на сервер
        try {
            InputCommandPacket packet = CommandMapper.toPacket(cmd);
            byte[] body = packet.toByteArray();
            byte[] full = new byte[1 + body.length];
            full[0] = (byte) PacketType.INPUT.getCode();
            System.arraycopy(body, 0, full, 1, body.length);

            socket.send(new DatagramPacket(full, full.length, serverAddress));
        } catch (IOException e) {
            LOG.warning("Failed to send INPUT: " + e.getMessage());
        }
    }

    private void handleBlockChanged(byte[] body) {
        try {
            BlockChangedPacket packet = BlockChangedPacket.parseFrom(body);
            pendingBlockChanges.add(new BlockChange(
                    packet.getX(),
                    packet.getY(),
                    packet.getZ(),
                    (short) packet.getBlockType()
            ));
        } catch (InvalidProtocolBufferException e) {
            LOG.warning("Failed to parse BLOCK_CHANGED: " + e.getMessage());
        }
    }

    @Override
    public void update(float tpf) {
        // 1. Применяем сетевые изменения блоков
        BlockChange change;
        while ((change = pendingBlockChanges.poll()) != null) {
            if (world.getBlock(change.x(), change.y(), change.z()) != change.blockType()) {
                world.setBlock(change.x(), change.y(), change.z(), change.blockType());
            }
        }

        // 2. Обновление позиций других игроков и удаление отключившихся
        PlayersUpdatePacket playersPacket = pendingPlayersUpdate;
        if (playersPacket != null) {
            pendingPlayersUpdate = null;
            if (playerManager != null) {
                playerManager.updateFromPacket(playersPacket);
            }
        }

        // 3. Сверка состояния с сервером (Reconciliation) в главном потоке
        StatePacket statePacket = pendingStatePacket;
        if (statePacket != null) {
            pendingStatePacket = null;
            reconcile(statePacket);
        }

        // 4. Применяем дельты чанков (изменения, сделанные другими игроками)
        ChunkDeltaPacket deltaPacket;
        while ((deltaPacket = pendingChunkDeltas.poll()) != null) {
            if (world instanceof ClientWorldManager cwm) {
                cwm.applyChunkDelta(deltaPacket);
            }
        }
    }

    @Override
    public void requestChunkDelta(int chunkX, int chunkZ) {
        try {
            ChunkDeltaRequestPacket request = ChunkDeltaRequestPacket.newBuilder()
                    .setChunkX(chunkX)
                    .setChunkZ(chunkZ)
                    .build();
            byte[] body = request.toByteArray();
            byte[] full = new byte[1 + body.length];
            full[0] = (byte) PacketType.CHUNK_DELTA_REQUEST.getCode();
            System.arraycopy(body, 0, full, 1, body.length);

            socket.send(new DatagramPacket(full, full.length, serverAddress));
        } catch (IOException e) {
            LOG.warning("Failed to send CHUNK_DELTA_REQUEST: " + e.getMessage());
        }
    }

    @Override
    public void sendBreakRequest(int x, int y, int z) {
        // 1. Клиентское предсказание (Client-side Prediction):
        // немедленно скрываем блок на экране игрока
        world.setBlock(x, y, z, Blocks.AIR);

        // 2. Отправка намерения на сервер
        try {
            BreakBlockPacket packet = BreakBlockPacket.newBuilder()
                    .setX(x)
                    .setY(y)
                    .setZ(z)
                    .build();
            byte[] body = packet.toByteArray();
            byte[] full = new byte[1 + body.length];
            full[0] = (byte) PacketType.BREAK_BLOCK.getCode();
            System.arraycopy(body, 0, full, 1, body.length);

            socket.send(new DatagramPacket(full, full.length, serverAddress));
        } catch (IOException e) {
            LOG.warning("Failed to send BREAK_BLOCK: " + e.getMessage());
        }
    }

    @Override
    public void sendPlaceRequest(int x, int y, int z, short blockType) {
        // 1. Клиентское предсказание (Client-side Prediction):
        // немедленно отображаем установленный блок
        world.setBlock(x, y, z, blockType);

        // 2. Отправка намерения на сервер
        try {
            PlaceBlockPacket packet = PlaceBlockPacket.newBuilder()
                    .setX(x)
                    .setY(y)
                    .setZ(z)
                    .setBlockType(blockType)
                    .build();
            byte[] body = packet.toByteArray();
            byte[] full = new byte[1 + body.length];
            full[0] = (byte) PacketType.PLACE_BLOCK.getCode();
            System.arraycopy(body, 0, full, 1, body.length);

            socket.send(new DatagramPacket(full, full.length, serverAddress));
        } catch (IOException e) {
            LOG.warning("Failed to send PLACE_BLOCK: " + e.getMessage());
        }
    }

    public void disconnect() {
        running = false;
        try {
            byte[] packet = new byte[]{ (byte) PacketType.DISCONNECT.getCode() };
            socket.send(new DatagramPacket(packet, packet.length, serverAddress));
        } catch (Exception e) {
            LOG.warning("Failed to send DISCONNECT packet: " + e.getMessage());
        }
        socket.close();
        LOG.info("Disconnected");
    }

    public int getSeed() { return seed; }
    public float getSpawnX() { return spawnX; }
    public float getSpawnY() { return spawnY; }
    public float getSpawnZ() { return spawnZ; }

    @Override
    public PlayerState getLocalState() {
        return state;
    }

    public void setOnReconciliation(Runnable callback) {
        this.onReconciliation = callback;
    }

    public void setPlayerManager(RemotePlayerManager manager) {
        this.playerManager = manager;
    }
}
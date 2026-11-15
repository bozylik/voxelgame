package org.voxelgame.player;

import com.jme3.math.FastMath;
import org.voxelgame.Simulation;
import org.voxelgame.world.WorldManager;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

public class ServerPlayerController {

    private final PlayerState state;
    private final WorldManager world;

    // Потокобезопасная очередь: сетевой поток кладёт, игровой поток забирает.
    private final Queue<InputCommand> commandQueue = new ConcurrentLinkedQueue<>();
    private int lastAckedCmd = 0;

    // Позиция ДО шага — для античита по фактическому перемещению.
    private float prevX, prevY, prevZ;

    // Счётчик тиков без команд (защита от ложной холостой физики при кратковременном сетевом джиттере)
    private int emptyTicks = 0;

    public ServerPlayerController(PlayerState state, WorldManager world) {
        this.state = state;
        this.world = world;
    }

    /** Кладёт команду (позже — из сетевого потока). */
    public void enqueueCommand(InputCommand cmd) {
        commandQueue.add(cmd);
    }

    /** Обрабатывает ввод за один игровой тик. */
    public void processPendingCommands(float tpf) {
        int processed = 0;
        int maxCommandsPerTick = 10;
        InputCommand cmd;

        while ((cmd = commandQueue.poll()) != null) {
            cmd.tpf = Simulation.TICK_DURATION;
            prevX = state.getX();
            prevY = state.getY();
            prevZ = state.getZ();

            PlayerPhysics.step(state, cmd, world);
            lastAckedCmd = cmd.sequenceId;
            validateState(cmd.tpf);

            processed++;
            if (processed >= maxCommandsPerTick) {
                // Если накопился слишком большой хвост, сбрасываем остаток во избежание лавины
                commandQueue.clear();
                break;
            }
        }

        if (processed > 0) {
            emptyTicks = 0;
        } else {
            emptyTicks++;
            // Если команд нет долгое время (> 200мс / 4 тика), применяем холостую физику (гравитация/падение)
            if (emptyTicks > 4) {
                InputCommand idle = new InputCommand();
                idle.tpf = tpf;
                prevX = state.getX();
                prevY = state.getY();
                prevZ = state.getZ();
                PlayerPhysics.step(state, idle, world);
                validateState(tpf);
            }
        }
    }

    /** Античит: сервер — авторитет, проверяем фактическое перемещение. */
    private void validateState(float tpf) {
        float dx = state.getX() - prevX;
        float dy = state.getY() - prevY;
        float dz = state.getZ() - prevZ;
        float dist = FastMath.sqrt(dx * dx + dy * dy + dz * dz);

        // Максимум за тик: ходьба (с запасом) + терминальное падение + небольшой допуск.
        float maxHorizontal = state.getWalkSpeed() * 1.5f;
        float maxVertical   = Math.abs(world.getConfig().maxFallSpeed);
        float maxDist = (maxHorizontal + maxVertical) * tpf + 0.5f;

        if (dist > maxDist) {
            // Невозможное перемещение (телепорт/speedhack) → откат.
            state.setPosition(prevX, prevY, prevZ);
        }

        // Провал ниже мира → возврат на спавн.
        if (state.getY() < -10) {
            state.setPosition(state.getX(), 100, state.getZ());
            state.setVelocity(0, 0, 0);
        }
    }

    public PlayerState getState() { return state; }
    public int getLastAckedCmd() { return lastAckedCmd; }
}
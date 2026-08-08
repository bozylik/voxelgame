package org.voxelgame.player;

import com.jme3.math.FastMath;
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
        // Дренируем очередь: level — из свежайшей, edge — как ИЛИ по всей пачке.
        InputCommand latest = null;
        boolean jumpSeen = false;
        InputCommand cmd;

        while ((cmd = commandQueue.poll()) != null) {
            if (cmd.jump) jumpSeen = true;   // запоминаем edge даже из отбрасываемых
            latest = cmd;
        }

        boolean hadCommand = (latest != null);
        if (!hadCommand) {
            latest = new InputCommand();     // холостой ввод — гравитация работает
        }

        latest.tpf = tpf;                    // серверный фиксированный tpf; клиентскому не верим
        if (jumpSeen) latest.jump = true;    // восстанавливаем edge, потерянный в пачке

        // Позиция до шага — для античита.
        prevX = state.getX();
        prevY = state.getY();
        prevZ = state.getZ();

        PlayerPhysics.step(state, latest, world);   // ровно один шаг за тик

        if (hadCommand) {
            lastAckedCmd = latest.sequenceId;       // ack только для реальной команды
        }

        validateState(tpf);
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
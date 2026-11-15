package org.voxelgame.player;

import com.jme3.input.InputManager;
import com.jme3.input.KeyInput;
import com.jme3.input.MouseInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.input.controls.MouseButtonTrigger;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import org.voxelgame.Simulation;
import org.voxelgame.blocks.Blocks;
import org.voxelgame.net.GameSession;
import org.voxelgame.world.BlockRaycaster;
import org.voxelgame.world.ClientWorldManager;
import org.voxelgame.world.WorldManager;
import org.voxelgame.net.RemoteGameSession;

public class ClientPlayerController {

    private final PlayerState state;
    private final Player playerVisual;
    private final WorldManager world;     // только для ЧТЕНИЯ (рейкаст прицела)
    private final GameSession session;    // все ИЗМЕНЕНИЯ мира и физика — через неё

    private Camera cam;
    private int cmdCounter = 0;

    // ─── Фиксированный тикрейт (аккумулятор) ───────────────────
    private float accumulator = 0f;
    private volatile boolean needsResync = false;
    /** Защита от «спирали смерти» при лагах: не копим больше этого времени. */
    private static final float MAX_FRAME_TIME = 0.25f;

    // Позиции для интерполяции рендера между тиками
    private float prevX, prevY, prevZ;   // до последнего тика
    private float currX, currY, currZ;   // после последнего тика

    // Сырые флаги ввода
    private boolean isForward;
    private boolean isBackward;
    private boolean isLeft;
    private boolean isRight;
    private boolean isJumping;
    private boolean breakRequested;
    private boolean placeRequested;
    private short selectedBlockType = Blocks.STONE;
    private final ActionListener actionListener;

    public ClientPlayerController(PlayerState state, Player playerVisual,
                                  WorldManager world, GameSession session) {
        this.state = state;
        this.playerVisual = playerVisual;
        this.world = world;
        this.session = session;
        prevX = currX = state.getX();
        prevY = currY = state.getY();
        prevZ = currZ = state.getZ();

        if (session instanceof RemoteGameSession) {
            ((RemoteGameSession) session).setOnReconciliation(() -> needsResync = true);
        }

        this.actionListener = (name, isPressed, tpf) -> {
            switch (name) {
                case "Forward":     isForward  = isPressed; break;
                case "Backward":    isBackward = isPressed; break;
                case "Left":        isLeft     = isPressed; break;
                case "Right":       isRight    = isPressed; break;
                case "Jump":        if (isPressed) isJumping = true; break;
                case "BreakBlock":  if (isPressed) breakRequested = true; break;
                case "PlaceBlock":  if (isPressed) placeRequested = true; break;
                case "SelectDirt":  if (isPressed) selectedBlockType = Blocks.DIRT; break;
                case "SelectGrass": if (isPressed) selectedBlockType = Blocks.GRASS; break;
                case "SelectStone": if (isPressed) selectedBlockType = Blocks.STONE; break;
                case "SelectSand":  if (isPressed) selectedBlockType = Blocks.SAND; break;
                case "ToggleAO":
                    if (isPressed && this.world instanceof ClientWorldManager) {
                        ClientWorldManager cwm = (ClientWorldManager) this.world;
                        cwm.setAoEnabled(!cwm.isAoEnabled());
                    }
                    break;
            }
        };
    }

    public void initKeys(InputManager inputManager) {
        inputManager.addMapping("Forward",     new KeyTrigger(KeyInput.KEY_W));
        inputManager.addMapping("Backward",    new KeyTrigger(KeyInput.KEY_S));
        inputManager.addMapping("Left",        new KeyTrigger(KeyInput.KEY_A));
        inputManager.addMapping("Right",       new KeyTrigger(KeyInput.KEY_D));
        inputManager.addMapping("Jump",        new KeyTrigger(KeyInput.KEY_SPACE));
        inputManager.addMapping("BreakBlock",  new MouseButtonTrigger(MouseInput.BUTTON_LEFT));
        inputManager.addMapping("PlaceBlock",  new MouseButtonTrigger(MouseInput.BUTTON_RIGHT));
        inputManager.addMapping("SelectDirt",  new KeyTrigger(KeyInput.KEY_1));
        inputManager.addMapping("SelectGrass", new KeyTrigger(KeyInput.KEY_2));
        inputManager.addMapping("SelectStone", new KeyTrigger(KeyInput.KEY_3));
        inputManager.addMapping("SelectSand",  new KeyTrigger(KeyInput.KEY_4));
        inputManager.addMapping("ToggleAO",    new KeyTrigger(KeyInput.KEY_O));

        inputManager.addListener(actionListener,
                "Forward", "Backward", "Left", "Right", "Jump", "BreakBlock", "PlaceBlock",
                "SelectDirt", "SelectGrass", "SelectStone", "SelectSand", "ToggleAO");
    }

    public void update(float tpf, Camera cam) {
        this.cam = cam;

        // Если произошёл откат/реплей, смещаем интерполяционные позиции на дельту
        // с сохранением вектора движения (чтобы не замирать с нулевой скоростью)
        if (needsResync) {
            float dx = state.getX() - currX;
            float dy = state.getY() - currY;
            float dz = state.getZ() - currZ;
            prevX += dx;
            currX += dx;
            prevY += dy;
            currY += dy;
            prevZ += dz;
            currZ += dz;
            needsResync = false;
        }

        // ─── 1. Копим реальное время кадра ─────────────────────
        accumulator += tpf;
        if (accumulator > MAX_FRAME_TIME) {
            accumulator = MAX_FRAME_TIME;
        }

        // ─── 2. Тики симуляции ─────────────────────────────────
        while (accumulator >= Simulation.TICK_DURATION) {
            simulateTick();
            accumulator -= Simulation.TICK_DURATION;
        }

        // ─── 3. Рендер с интерполяцией ─────────────────────────
        float alpha = accumulator / Simulation.TICK_DURATION;
        float renderX = prevX + (currX - prevX) * alpha;
        float renderY = prevY + (currY - prevY) * alpha;
        float renderZ = prevZ + (currZ - prevZ) * alpha;

        playerVisual.syncVisual(renderX, renderY, renderZ);

        float eyeHeight = state.getHalfHeight() * 0.9f;
        cam.setLocation(new Vector3f(renderX, renderY + eyeHeight, renderZ));
    }

    /** Один тик симуляции: ввод → команда → сессия → ломание. Фиксированный шаг. */
    private void simulateTick() {
        // Позиция ДО тика — для интерполяции рендера
        prevX = state.getX();
        prevY = state.getY();
        prevZ = state.getZ();

        // Направления камеры на момент тика
        Vector3f camDir  = cam.getDirection().clone();
        Vector3f camLeft = cam.getLeft().clone();
        camDir.y  = 0; camDir.normalizeLocal();
        camLeft.y = 0; camLeft.normalizeLocal();

        // Команда с ФИКСИРОВАННЫМ tpf (не реальная дельта кадра!)
        InputCommand cmd = new InputCommand();
        cmd.sequenceId = cmdCounter++;
        cmd.forward    = isForward;
        cmd.backward   = isBackward;
        cmd.left       = isLeft;
        cmd.right      = isRight;
        cmd.jump       = isJumping;
        cmd.camDirX    = camDir.x;
        cmd.camDirZ    = camDir.z;
        cmd.camLeftX   = camLeft.x;
        cmd.camLeftZ   = camLeft.z;
        cmd.tpf        = Simulation.TICK_DURATION;   // ← фиксированный шаг

        // Edge-флаги сбрасываем В ТИКЕ, а не каждый кадр рендера —
        // иначе быстрый кадр рендера «съест» нажатие до того, как оно попадёт в команду.
        isJumping = false;

        session.sendCommand(cmd);

        if (breakRequested) {
            breakTargetBlock();
            breakRequested = false;   // сброс в тике
        }

        if (placeRequested) {
            placeTargetBlock();
            placeRequested = false;   // сброс в тике
        }

        // Позиция ПОСЛЕ тика
        currX = state.getX();
        currY = state.getY();
        currZ = state.getZ();
    }

    /** Рейкаст — ЧТЕНИЕ мира для прицела; запись делегируется сессии. */
    private void breakTargetBlock() {
        Vector3f pos = cam.getLocation();
        Vector3f dir = cam.getDirection();

        BlockRaycaster.RaycastResult hit = BlockRaycaster.raycastSolidBlock(
                world, pos.x, pos.y, pos.z, dir.x, dir.y, dir.z);

        if (hit != null) {
            session.sendBreakRequest(hit.x(), hit.y(), hit.z());
        }
    }

    /** Рейкаст для установки блока — размещение на соседней свободной грани. */
    private void placeTargetBlock() {
        Vector3f pos = cam.getLocation();
        Vector3f dir = cam.getDirection();

        BlockRaycaster.RaycastResult hit = BlockRaycaster.raycastSolidBlock(
                world, pos.x, pos.y, pos.z, dir.x, dir.y, dir.z);

        if (hit != null) {
            int px = hit.placeX();
            int py = hit.placeY();
            int pz = hit.placeZ();

            // Не ставим блок за границами высоты мира
            if (py < 0 || py >= 256) {
                return;
            }

            // Не ставим поверх уже существующего твердого блока
            if (world.isBlockSolid(px, py, pz)) {
                return;
            }

            // Не ставим блок внутрь хитбокса игрока
            if (PlayerPhysics.intersectsBlock(state, px, py, pz)) {
                return;
            }

            session.sendPlaceRequest(px, py, pz, selectedBlockType);
        }
    }

    public short getSelectedBlockType() {
        return selectedBlockType;
    }

    public void setSelectedBlockType(short selectedBlockType) {
        this.selectedBlockType = selectedBlockType;
    }

    public PlayerState getState() { return state; }
    public Player getPlayerVisual() { return playerVisual; }
}
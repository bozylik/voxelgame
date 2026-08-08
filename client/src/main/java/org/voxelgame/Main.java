package org.voxelgame;

import com.jme3.app.SimpleApplication;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.system.AppSettings;
import com.jme3.texture.Texture;

import org.voxelgame.player.Player;
import org.voxelgame.player.ClientPlayerController;
import org.voxelgame.player.PlayerState;          // ← добавлен (данные из common)
import org.voxelgame.world.ClientWorldManager;
import org.voxelgame.net.GameSession;
import org.voxelgame.net.LocalGameSession;

public class Main extends SimpleApplication {

    private PlayerState playerState;
    private Player playerVisual;
    private ClientPlayerController playerController;
    private ClientWorldManager worldManager;      // ← конкретный тип (нужен update)

    public static void main(String[] args) {
        Main app = new Main();
        AppSettings settings = new AppSettings(true);
        settings.setVSync(false);
        settings.setFrameRate(-1);
        settings.setResolution(1920, 1080);
        app.setSettings(settings);
        app.start();
    }

    @Override
    public void simpleInitApp() {
        // ─── Камера ────────────────────────────────────────────
        float aspect = (float) cam.getWidth() / cam.getHeight();
        cam.setFrustumPerspective(70f, aspect, 0.05f, 1000f);
        flyCam.setMoveSpeed(0f);
        viewPort.setBackgroundColor(new ColorRGBA(0.5f, 0.8f, 1f, 1f));

        // ─── Освещение ─────────────────────────────────────────
        AmbientLight ambient = new AmbientLight();
        ambient.setColor(ColorRGBA.White.mult(0.3f));
        rootNode.addLight(ambient);

        DirectionalLight sun = new DirectionalLight();
        sun.setDirection(new Vector3f(-1, -2, -3).normalizeLocal());
        sun.setColor(ColorRGBA.White.mult(0.8f));
        rootNode.addLight(sun);

        // ─── Мир ───────────────────────────────────────────────
        Texture terrainTex = assetManager.loadTexture("Textures/terrain.png");
        terrainTex.setMagFilter(Texture.MagFilter.Nearest);
        terrainTex.setMinFilter(Texture.MinFilter.NearestNoMipMaps);

        Material mat = new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md");
        mat.setTexture("DiffuseMap", terrainTex);
        mat.setBoolean("UseMaterialColors", true);
        mat.setColor("Ambient", ColorRGBA.White);
        mat.setColor("Diffuse", ColorRGBA.White);

        worldManager = new ClientWorldManager(rootNode, mat);   // ← реализация

        // ─── Игрок: данные → визуал → контроллер ───────────────
        playerState = new PlayerState();
        playerState.setPosition(0.5f, 100.0f, 0.5f);

        playerVisual = new Player(assetManager, playerState);
        rootNode.attachChild(playerVisual.getNode());

        // ClientWorldManager автоматически приводится к WorldManager (интерфейсу)
        // Сессия — канал намерений. В одиночке применяет физику/запись синхронно.
        GameSession session = new LocalGameSession(playerState, worldManager);

        playerController = new ClientPlayerController(
                playerState, playerVisual, worldManager, session);
        playerController.initKeys(inputManager);
    }

    @Override
    public void simpleUpdate(float tpf) {
        playerController.update(tpf, cam);
        worldManager.update(cam.getLocation());   // ← метод есть только в ClientWorldManager
    }
}
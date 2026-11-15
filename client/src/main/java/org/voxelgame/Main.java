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
import org.voxelgame.player.PlayerState;
import org.voxelgame.player.RemotePlayerManager;
import org.voxelgame.world.ClientWorldManager;
import org.voxelgame.net.GameSession;
import org.voxelgame.net.RemoteGameSession;

import java.io.IOException;

public class Main extends SimpleApplication {

    private PlayerState playerState;
    private Player playerVisual;
    private ClientPlayerController playerController;
    private ClientWorldManager worldManager;
    private RemoteGameSession session;  // ← новое поле
    private RemotePlayerManager playerManager;

    public static void main(String[] args) {
        Main app = new Main();
        AppSettings settings = new AppSettings(true);

        // Оконный режим
        settings.setFullscreen(false);           // ← оконный режим
        settings.setResolution(1280, 720);       // ← меньше, чем 1920x1080
        settings.setResizable(true);             // ← можно изменять размер
        settings.setVSync(false);
        settings.setFrameRate(-1);
        settings.setTitle("Voxel Game");         // ← заголовок окна

        app.setSettings(settings);
        app.setShowSettings(false);              // ← не показывать диалог настроек
        app.start();
    }
    @Override
    public void simpleInitApp() {
        setPauseOnLostFocus(false);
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
        mat.setBoolean("UseVertexColor", true);
        mat.setColor("Ambient", ColorRGBA.White);
        mat.setColor("Diffuse", ColorRGBA.White);

        worldManager = new ClientWorldManager(rootNode, mat);

        // ─── Игрок: данные → визуал ────────────────────────────
        playerState = new PlayerState();
        playerState.setPosition(0.5f, 100.0f, 0.5f);

        playerVisual = new Player(assetManager, playerState);
        rootNode.attachChild(playerVisual.getNode());

        // ─── Сетевая сессия ─────────────────────────────────────
        try {
            session = new RemoteGameSession(playerState, worldManager, "127.0.0.1", 7777);
            worldManager.setSession(session);

            // ✅ ИСПРАВЛЕНО: присваиваем полю класса, а не создаём локальную переменную
            playerManager = new RemotePlayerManager(rootNode, assetManager);
            session.setPlayerManager(playerManager);
        } catch (IOException e) {
            System.err.println("Failed to connect to server: " + e.getMessage());
            stop();
            return;
        }

        // ─── Контроллер ────────────────────────────────────────
        playerController = new ClientPlayerController(
                playerState, playerVisual, worldManager, session);
        playerController.initKeys(inputManager);
    }

    @Override
    public void simpleUpdate(float tpf) {
        if (session != null) {
            session.update(tpf);
        }
        if (playerController != null) {
            playerController.update(tpf, cam);
        }
        worldManager.update(cam.getLocation());

        if (playerManager != null) {
            playerManager.update(tpf);
        }
    }

    @Override
    public void destroy() {
        if (worldManager != null) {
            worldManager.cleanup();
        }
        if (session != null) {
            session.disconnect();
        }
        super.destroy();
    }
}
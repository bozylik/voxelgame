package org.voxelgame.player;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.shape.Box;

/**
 * Визуальное представление игрока в 3D-сцене.
 * НЕ содержит логики, физики, ввода.
 * Просто рисует Node в позиции из PlayerState.
 */
public class Player {

    private final Node playerNode;
    private final PlayerState state;  // Ссылка на данные (не владеет)

    /**
     * @param assetManager для создания меша/материала
     * @param state        данные игрока (позиция, hp и т.д.)
     */
    public Player(AssetManager assetManager, PlayerState state) {
        this.state = state;
        this.playerNode = new Node("Player");

        // Визуальный хитбокс (пока скрыт)
        Box hitbox = new Box(
                state.getRadius(),
                state.getHalfHeight(),
                state.getRadius()
        );
        Geometry geo = new Geometry("PlayerHitbox", hitbox);

        Material mat = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        mat.setColor("Color", ColorRGBA.Red);
        geo.setMaterial(mat);
        geo.setCullHint(CullHint.Always); // Скрыт

        playerNode.attachChild(geo);
    }

    // ─── Синхронизация визуала с данными ───────────────────────

    /** Синхронизация визуала с явно заданной (интерполированной) позицией. */
    public void syncVisual(float x, float y, float z) {
        playerNode.setLocalTranslation(x, y, z);
    }

    // ─── Доступ к Node (для rootNode.attachChild) ──────────────

    public Node getNode() {
        return playerNode;
    }

    // ─── Доступ к данным ───────────────────────────────────────

    public PlayerState getState() {
        return state;
    }
}
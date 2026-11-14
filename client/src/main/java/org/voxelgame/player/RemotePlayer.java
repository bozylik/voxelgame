package org.voxelgame.player;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;

public class RemotePlayer {
    private final String playerId;
    private final Node visualNode;

    // ← НОВОЕ: volatile для потокобезопасности
    private volatile float prevX, prevY, prevZ;
    private volatile float currX, currY, currZ;
    private volatile float currVx, currVy, currVz;
    private volatile long lastUpdateTime;
    private volatile boolean firstUpdate = true;  // ← НОВОЕ: флаг первого обновления

    private static final long INTERPOLATION_DELAY_MS = 100;

    public RemotePlayer(String playerId, Node parentNode, AssetManager assetManager) {
        this.playerId = playerId;
        this.visualNode = createVisual(assetManager);
        parentNode.attachChild(visualNode);
        lastUpdateTime = System.currentTimeMillis();
    }

    private Node createVisual(AssetManager assetManager) {
        Node node = new Node("RemotePlayer_" + playerId);
        Box box = new Box(0.4f, 0.9f, 0.4f);
        Geometry geo = new Geometry("RemotePlayerBody", box);

        Material mat = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        mat.setColor("Color", ColorRGBA.Blue);
        geo.setMaterial(mat);

        node.attachChild(geo);
        return node;
    }

    /**
     * Обновление от сервера.
     * Потокобезопасно благодаря volatile-полям.
     */
    public void updateFromServer(float x, float y, float z, float vx, float vy, float vz) {
        // ← НОВОЕ: при первом обновлении инициализируем обе позиции
        if (firstUpdate) {
            prevX = currX = x;
            prevY = currY = y;
            prevZ = currZ = z;
            firstUpdate = false;
        } else {
            prevX = currX;
            prevY = currY;
            prevZ = currZ;
        }

        currX = x;
        currY = y;
        currZ = z;
        currVx = vx;
        currVy = vy;
        currVz = vz;
        lastUpdateTime = System.currentTimeMillis();
    }

    /**
     * Вызывается каждый кадр из главного потока.
     * Интерполирует или экстраполирует позицию.
     */
    public void update(float tpf) {
        // ← НОВОЕ: если первое обновление ещё не пришло, ничего не делаем
        if (firstUpdate) {
            return;
        }

        long now = System.currentTimeMillis();
        long timeSinceUpdate = now - lastUpdateTime;

        float alpha = (float) timeSinceUpdate / INTERPOLATION_DELAY_MS;
        alpha = Math.min(alpha, 1.0f);

        float renderX, renderY, renderZ;

        if (alpha < 1.0f) {
            // Интерполяция между prev и curr
            renderX = prevX + (currX - prevX) * alpha;
            renderY = prevY + (currY - prevY) * alpha;
            renderZ = prevZ + (currZ - prevZ) * alpha;
        } else {
            // Экстраполяция: пакет давно не приходил
            float extraTime = (timeSinceUpdate - INTERPOLATION_DELAY_MS) / 1000f;
            extraTime = Math.min(extraTime, 0.5f);
            renderX = currX + currVx * extraTime;
            renderY = currY + currVy * extraTime;
            renderZ = currZ + currVz * extraTime;
        }

        visualNode.setLocalTranslation(renderX, renderY, renderZ);
    }

    public void remove() {
        visualNode.removeFromParent();
    }

    public String getPlayerId() {
        return playerId;
    }
}
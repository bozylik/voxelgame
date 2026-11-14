package org.voxelgame.player;

import com.jme3.asset.AssetManager;
import com.jme3.scene.Node;
import org.voxelgame.proto.PlayerPosition;
import org.voxelgame.proto.PlayersUpdatePacket;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class RemotePlayerManager {
    // В RemotePlayerManager.java
    private final Map<String, RemotePlayer> players = new ConcurrentHashMap<>();  // ← замени HashMap
    private final Node rootNode;
    private final AssetManager assetManager;  // ← нужно для createVisual

    public RemotePlayerManager(Node rootNode, AssetManager assetManager) {
        this.rootNode = rootNode;
        this.assetManager = assetManager;
    }

    public void updateFromPacket(PlayersUpdatePacket packet) {
        Set<String> currentIds = new HashSet<>();

        for (PlayerPosition pos : packet.getPlayersList()) {
            String id = pos.getPlayerId();
            currentIds.add(id);

            RemotePlayer player = players.get(id);
            if (player == null) {
                player = new RemotePlayer(id, rootNode, assetManager);
                players.put(id, player);
            }

            player.updateFromServer(
                    pos.getX(), pos.getY(), pos.getZ(),
                    pos.getVx(), pos.getVy(), pos.getVz()
            );
        }

        // Удаляем отключившихся
        players.entrySet().removeIf(entry -> {
            if (!currentIds.contains(entry.getKey())) {
                entry.getValue().remove();
                return true;
            }
            return false;
        });
    }

    public void update(float tpf) {
        for (RemotePlayer player : players.values()) {
            player.update(tpf);
        }
    }
}
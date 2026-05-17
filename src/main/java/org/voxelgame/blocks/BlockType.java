package org.voxelgame.blocks;

public class BlockType {
    public final short id;
    public final String name;
    public final boolean isSolid;

    private final int[] texTop;
    private final int[] texSide;
    private final int[] texBottom;

    public BlockType(short id, String name, boolean isSolid, int texX, int texY) {
        this.id = id;
        this.name = name;
        this.isSolid = isSolid;

        int[] defaultTex = new int[]{texX, texY};
        this.texTop = defaultTex;
        this.texSide = defaultTex;
        this.texBottom = defaultTex;
    }

    public BlockType(short id, String name, boolean isSolid, int[] texTop, int[] texSide, int[] texBottom) {
        this.id = id;
        this.name = name;
        this.isSolid = isSolid;

        this.texTop = texTop;
        this.texSide = texSide;
        this.texBottom = texBottom;
    }

    public int[] getTexture(String face) {
        if (face.equals("Top")) return texTop;
        if (face.equals("Bottom")) return texBottom;
        return texSide;
    }

}

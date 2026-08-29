package org.voxelgame.net.proto;

import org.junit.jupiter.api.Test;
import org.voxelgame.proto.BlockChangedPacket;
import org.voxelgame.proto.ChunkPacket;
import org.voxelgame.proto.InputCommandPacket;
import org.voxelgame.proto.StatePacket;

import static org.junit.jupiter.api.Assertions.*;

class ProtoSmokeTest {

    @Test
    void statePacketRoundTrip() throws Exception {
        StatePacket p = StatePacket.newBuilder()
                .setSequenceId(42)
                .setX(1.5f).setY(64.9f).setZ(-3.2f)
                .setVx(0f).setVy(-9.8f).setVz(4.3f)
                .setOnGround(true)
                .build();

        StatePacket parsed = StatePacket.parseFrom(p.toByteArray());
        assertEquals(42, parsed.getSequenceId());
        assertEquals(64.9f, parsed.getY(), 0.001f);
        assertTrue(parsed.getOnGround());
    }

    @Test
    void inputCommandPacketRoundTrip() throws Exception {
        InputCommandPacket p = InputCommandPacket.newBuilder()
                .setSequenceId(100)
                .setForward(true).setJump(true)
                .setCamDirX(0.7f).setCamDirZ(0.7f)
                .setCamLeftX(-0.7f).setCamLeftZ(0.7f)
                .build();

        InputCommandPacket parsed = InputCommandPacket.parseFrom(p.toByteArray());
        assertEquals(100, parsed.getSequenceId());
        assertTrue(parsed.getForward());
        assertTrue(parsed.getJump());
        assertFalse(parsed.getBackward());
        assertEquals(0.7f, parsed.getCamDirX(), 0.001f);
    }

    @Test
    void blockChangedPacketRoundTrip() throws Exception {
        BlockChangedPacket p = BlockChangedPacket.newBuilder()
                .setX(12).setY(64).setZ(-7)
                .setBlockType(0)   // AIR
                .build();

        BlockChangedPacket parsed = BlockChangedPacket.parseFrom(p.toByteArray());
        assertEquals(12, parsed.getX());
        assertEquals(64, parsed.getY());
        assertEquals(0, parsed.getBlockType());
    }

    @Test
    void chunkPacketRoundTrip() throws Exception {
        byte[] fakeRleData = new byte[]{1, 2, 3, 4, 5};
        ChunkPacket p = ChunkPacket.newBuilder()
                .setChunkX(0).setChunkZ(1)
                .setBlocks(com.google.protobuf.ByteString.copyFrom(fakeRleData))
                .build();

        ChunkPacket parsed = ChunkPacket.parseFrom(p.toByteArray());
        assertEquals(0, parsed.getChunkX());
        assertEquals(1, parsed.getChunkZ());
        assertArrayEquals(fakeRleData, parsed.getBlocks().toByteArray());
    }
}
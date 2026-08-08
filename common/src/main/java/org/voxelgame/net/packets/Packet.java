package org.voxelgame.net.packets;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

public interface Packet {
    byte getType();
    void write(DataOutputStream out) throws IOException;
    void read(DataInputStream in) throws IOException;
}
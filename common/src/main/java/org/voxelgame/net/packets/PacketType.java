package org.voxelgame.net.packets;

public final class PacketType {
    public static final byte INPUT_COMMAND     = 1;   // клиент → сервер
    public static final byte STATE             = 2;   // сервер → клиент
    public static final byte BLOCK_CHANGED     = 3;   // сервер → все
    public static final byte CHUNK_DATA        = 4;   // сервер → клиент
    public static final byte JOIN              = 5;   // клиент → сервер
    public static final byte WELCOME           = 6;   // сервер → клиент (seed, spawn)

    private PacketType() {}
}
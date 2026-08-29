package org.voxelgame.net;

import java.net.InetSocketAddress;

/** Принятый UDP-пакет: тип + protobuf-тело + адрес отправителя. */
public final class PacketEnvelope {
    public final PacketType type;
    public final byte[] body;
    public final InetSocketAddress sender;

    public PacketEnvelope(PacketType type, byte[] body, InetSocketAddress sender) {
        this.type = type;
        this.body = body;
        this.sender = sender;
    }
}
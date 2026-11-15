package org.voxelgame.net;

/**
 * Типы сетевых пакетов. Общий для клиента и сервера.
 * Формат UDP-пакета: [1 байт: тип] [N байт: protobuf-тело].
 */
public enum PacketType {
    HELLO(0),          // клиент → сервер: запрос подключения
    HELLO_ACK(1),      // сервер → клиент: seed + позиция спавна
    INPUT(2),          // клиент → сервер: InputCommandPacket
    STATE(3),          // сервер → клиент: StatePacket
    BLOCK_CHANGED(4),  // сервер → все: BlockChangedPacket
    CHUNK(5),          // сервер → клиент: ChunkPacket
    PLAYERS_UPDATE(6), // сервер → клиент: позиции других игроков
    BREAK_BLOCK(7),          // клиент → сервер: BreakBlockPacket
    DISCONNECT(8),           // клиент ↔ сервер: завершение сессии / выход
    CHUNK_DELTA_REQUEST(9),  // клиент → сервер: запрос изменений для чанка
    CHUNK_DELTA(10),         // сервер → клиент: ChunkDeltaPacket
    PLACE_BLOCK(11);         // клиент → сервер: PlaceBlockPacket

    private final int code;

    PacketType(int code) {
        this.code = code;
    }

    public int getCode() {
        return code;
    }

    /** Обратное преобразование: код → тип. */
    public static PacketType fromCode(int code) {
        for (PacketType type : values()) {
            if (type.code == code) return type;
        }
        throw new IllegalArgumentException("Unknown packet type code: " + code);
    }
}
package org.voxelgame.net;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.logging.Logger;

/**
 * UDP-транспорт: приём в отдельном потоке (очередь PacketEnvelope),
 * отправка — синхронная (вызывается из игрового цикла или хендлеров).
 */
public class UdpTransport {

    private static final Logger LOG = Logger.getLogger(UdpTransport.class.getName());
    private static final int BUFFER_SIZE = 4096;

    private final DatagramSocket socket;
    private final Queue<PacketEnvelope> incoming = new ConcurrentLinkedQueue<>();
    private volatile boolean running = true;

    public UdpTransport(int port) throws IOException {
        this.socket = new DatagramSocket(port);
        LOG.info("UDP transport started on port " + port);
        startReceiver();
    }

    /** Поток приёма: читает UDP-пакеты и кладёт в очередь. */
    private void startReceiver() {
        Thread receiver = new Thread(() -> {
            byte[] buffer = new byte[BUFFER_SIZE];
            while (running) {
                try {
                    DatagramPacket dp = new DatagramPacket(buffer, buffer.length);
                    socket.receive(dp);

                    if (dp.getLength() < 1) continue;  // пустой пакет

                    int typeCode = buffer[0] & 0xFF;   // первый байт — тип
                    PacketType type = PacketType.fromCode(typeCode);

                    byte[] body = new byte[dp.getLength() - 1];
                    System.arraycopy(buffer, 1, body, 0, body.length);

                    InetSocketAddress sender = new InetSocketAddress(dp.getAddress(), dp.getPort());
                    incoming.add(new PacketEnvelope(type, body, sender));
                } catch (IOException e) {
                    if (running) {
                        LOG.warning("Receive error: " + e.getMessage());
                    }
                }
            }
        }, "UdpReceiver");
        receiver.setDaemon(true);
        receiver.start();
    }

    /** Забирает принятые пакеты (вызывается игровым циклом или роутером). */
    public Queue<PacketEnvelope> getIncoming() {
        return incoming;
    }

    /** Отправляет пакет по UDP. */
    public void send(PacketType type, byte[] body, InetSocketAddress destination) throws IOException {
        byte[] packet = new byte[1 + body.length];
        packet[0] = (byte) type.getCode();
        System.arraycopy(body, 0, packet, 1, body.length);

        DatagramPacket dp = new DatagramPacket(packet, packet.length, destination);
        socket.send(dp);
    }

    public void stop() {
        running = false;
        socket.close();
        LOG.info("UDP transport stopped");
    }
}
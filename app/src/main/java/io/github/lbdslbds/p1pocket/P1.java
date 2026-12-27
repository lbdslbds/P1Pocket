package io.github.lbdslbds.p1pocket;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.IntConsumer;
import java.util.function.BiConsumer;

/** Paperang P1 serial framing, shared by RFCOMM and the BLE serial service. */
final class P1 {
    static final int INITIAL = 0x35769521;
    static final int SESSION = 0x06b8ef59;
    static final int CHUNK = 32 * Raster.STRIDE;
    private static final int OVERHEAD = 10;
    private static final int PRINT = 0, SET_CRC = 24, FEED = 26, PAPER = 44;

    interface Link extends AutoCloseable {
        void open() throws IOException, InterruptedException;
        // The caller may reuse the packet once write returns. Copy any data needed later.
        void write(byte[] packet) throws IOException, InterruptedException;
        default void pace(int rows) throws InterruptedException { }
        int readByte() throws IOException, InterruptedException;
        @Override void close();
    }

    static void print(Link link, Raster sheet, IntConsumer progress)
            throws IOException, InterruptedException {
        pages(link, 1, i -> sheet, (i, percent) -> progress.accept(percent));
    }

    interface Source {
        Raster page(int index) throws IOException, InterruptedException;
    }

    static void pages(Link link, int count, Source source, BiConsumer<Integer, Integer> progress)
            throws IOException, InterruptedException {
        parts(link, count, (i, j) -> new Piece(source.page(i), 1),
                (i, j, parts, n) -> progress.accept(i, n));
    }

    record Piece(Raster raster, int count) { }
    interface Parts {
        Piece get(int page, int part) throws IOException, InterruptedException;
    }
    interface Progress {
        void report(int page, int part, int parts, int percent);
    }

    /** Read one piece at a time. Different pages can have different aspect ratios. */
    static void parts(Link link, int count, Parts source, Progress progress)
            throws IOException, InterruptedException {
        boolean connected = false;
        for (int i = 0; i < count; i++) {
            int remaining = 1;
            for (int j = 0; j < remaining; j++) {
                if (Thread.interrupted()) throw new InterruptedException();
                Piece piece = source.get(i, j);
                if (Thread.interrupted()) throw new InterruptedException();
                int total = piece.count(), page = i, part = j;
                if (total < 1 || total > 192 || (j != 0 && total != remaining)) {
                    throw new IOException("文档已改变，请重新打开");
                }
                remaining = total;
                if (!piece.raster().hasInk()) {
                    progress.report(page, part, total, 100);
                    continue;
                }
                if (!connected) {
                    connect(link);
                    connected = true;
                }
                send(link, piece.raster(), n -> progress.report(page, part, total, n));
            }
        }
        if (!connected) throw new IOException("预览为空");
    }

    private static void connect(Link link) throws IOException, InterruptedException {
        link.open();
        byte[] value = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(INITIAL ^ SESSION).array();
        link.write(frame(buffer(value.length), SET_CRC, 0, INITIAL, value, 0));
        readReply(link);
        command(link, PAPER, (byte) 0);
    }

    private static void send(Link link, Raster sheet, IntConsumer progress)
            throws IOException, InterruptedException {
        progress.accept(0);
        // Both transports consume the bytes before returning. Reuse full packets locally,
        // allocating a shorter buffer only for a final partial packet.
        ByteBuffer packet = buffer(Math.min(CHUNK, sheet.bits.length));
        for (int p = 0; p < sheet.bits.length; p += CHUNK) {
            if (Thread.interrupted()) throw new InterruptedException();
            int count = Math.min(CHUNK, sheet.bits.length - p);
            if (packet.capacity() != count + OVERHEAD) packet = buffer(count);
            link.write(frame(packet, PRINT, p / CHUNK, SESSION, sheet.bits, p));
            link.pace(count / Raster.STRIDE);
            progress.accept((p + count) * 100 / sheet.bits.length);
        }
        if (Thread.interrupted()) throw new InterruptedException();
        // 300 P1 feed units leave a short margin at the tear bar.
        command(link, FEED, (byte) 0x2c, (byte) 0x01);
    }

    private static void command(Link link, int command, byte... payload)
            throws IOException, InterruptedException {
        link.write(frame(buffer(payload.length), command, 0, SESSION, payload, 0));
        readReply(link);
    }

    private static ByteBuffer buffer(int size) {
        return ByteBuffer.allocate(size + OVERHEAD).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static byte[] frame(ByteBuffer packet, int command, int index, int seed, byte[] payload, int start) {
        int size = packet.capacity() - OVERHEAD;
        packet.clear();
        return packet
                .put((byte) 2).put((byte) command).put((byte) index).putShort((short) size)
                .put(payload, start, size).putInt(checksum(seed, payload, start, size))
                .put((byte) 3).array();
    }

    // Standard reflected CRC-32 with a non-zero starting value (zlib convention).
    static int checksum(int seed, byte[] data, int start, int count) {
        int crc = ~seed;
        for (int n = start; n < start + count; n++) {
            crc ^= data[n] & 255;
            for (int i = 0; i < 8; i++) {
                crc = (crc >>> 1) ^ ((crc & 1) == 0 ? 0 : 0xedb88320);
            }
        }
        return ~crc;
    }

    // P1 firmware can send status reports alongside command replies. A frame is
    // proof of a responding serial peer, not proof that the motor finished.
    static void readReply(Link link) throws IOException, InterruptedException {
        for (int skipped = 0; skipped < 64; skipped++) {
            if (link.readByte() != 2) continue;
            link.readByte(); // operation
            link.readByte(); // index
            int length = link.readByte() | (link.readByte() << 8);
            if (length > 1024) break;
            for (int n = 0; n < length + 4; n++) link.readByte();
            if (link.readByte() == 3) return;
            break;
        }
        throw new IOException("没有收到有效的 P1 数据帧");
    }
}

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
    private static final int PRINT = 0, SET_CRC = 24, FEED = 26, PAPER = 44;

    interface Link extends AutoCloseable {
        void open() throws IOException, InterruptedException;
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
        boolean connected = false;
        for (int i = 0; i < count; i++) {
            if (Thread.interrupted()) throw new InterruptedException();
            Raster page = source.page(i);
            if (Thread.interrupted()) throw new InterruptedException();
            if (!page.hasInk()) {
                progress.accept(i, 100);
                continue;
            }
            if (!connected) {
                connect(link);
                connected = true;
            }
            int index = i;
            send(link, page, percent -> progress.accept(index, percent));
        }
        if (!connected) throw new IOException("预览为空");
    }

    private static void connect(Link link) throws IOException, InterruptedException {
        link.open();
        byte[] value = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(INITIAL ^ SESSION).array();
        link.write(frame(SET_CRC, 0, INITIAL, value, 0, value.length));
        readReply(link);
        command(link, PAPER, (byte) 0);
    }

    private static void send(Link link, Raster sheet, IntConsumer progress)
            throws IOException, InterruptedException {
        progress.accept(0);
        for (int p = 0; p < sheet.bits.length; p += CHUNK) {
            if (Thread.interrupted()) throw new InterruptedException();
            int count = Math.min(CHUNK, sheet.bits.length - p);
            link.write(frame(PRINT, p / CHUNK, SESSION, sheet.bits, p, count));
            link.pace(count / Raster.STRIDE);
            progress.accept((p + count) * 100 / sheet.bits.length);
        }
        if (Thread.interrupted()) throw new InterruptedException();
        // 300 P1 feed units leave a short margin at the tear bar.
        command(link, FEED, (byte) 0x2c, (byte) 0x01);
    }

    private static void command(Link link, int command, byte... payload)
            throws IOException, InterruptedException {
        link.write(frame(command, 0, SESSION, payload, 0, payload.length));
        readReply(link);
    }

    static byte[] frame(int command, int index, int seed, byte[] payload, int start, int size) {
        return ByteBuffer.allocate(size + 10).order(ByteOrder.LITTLE_ENDIAN)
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

package io.github.lbdslbds.p1pocket;

import static org.junit.Assert.*;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.IdentityHashMap;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class P1Test {
    private static final class Printer implements P1.Link {
        final List<byte[]> frames = new ArrayList<>();
        final IdentityHashMap<byte[], Boolean> dataBuffers = new IdentityHashMap<>();
        // Synthetic status frame includes an ETX inside the payload.
        byte[] reply = {2, 13, 0, 1, 0, 3, 0, 0, 0, 0, 3};
        int read;
        boolean opened;
        @Override public void open() { opened = true; }
        @Override public void write(byte[] bytes) {
            if (bytes[1] == 0) dataBuffers.put(bytes, true);
            frames.add(bytes.clone());
        }
        @Override public int readByte() throws IOException {
            if (reply.length == 0) throw new IOException("Disconnected");
            return reply[read++ % reply.length] & 255;
        }
        @Override public void close() { }
    }

    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder();
        for (byte b : bytes) out.append(String.format("%02x", b & 255));
        return out.toString();
    }

    @Test public void matchesIndependentZlibFixture() throws Exception {
        Printer p = new Printer();
        Raster sheet = new Raster(1);
        sheet.bits[0] = (byte) 0x80;
        P1.print(p, sheet, ignored -> { });
        assertTrue(p.opened);
        assertEquals(4, p.frames.size());
        // Expected bytes generated separately with Python struct.pack and zlib.crc32.
        assertEquals("0218000400787ace332c8980f003", hex(p.frames.get(0)));
        assertEquals("022c0001000032beb3c003", hex(p.frames.get(1)));
        assertEquals("020000300080" + "00".repeat(47) + "3dfd6c0303", hex(p.frames.get(2)));
        assertEquals("021a0002002c018b56235403", hex(p.frames.get(3)));
        assertEquals(3 * p.reply.length, p.read);
    }

    @Test public void chunksPreserveAllRowsAndSequenceNumbers() throws Exception {
        for (int h : new int[]{31, 32, 33, 64, 257, Raster.MAX_HEIGHT}) {
            Printer p = new Printer();
            Raster sheet = new Raster(h);
            for (int i = 0; i < sheet.bits.length; i++) sheet.bits[i] = (byte) (i * 17 + i / P1.CHUNK);
            List<Integer> progress = new ArrayList<>();
            P1.print(p, sheet, progress::add);
            assertEquals(Integer.valueOf(0), progress.get(0));
            assertEquals(Integer.valueOf(100), progress.get(progress.size() - 1));
            int pos = 0;
            for (int index = 0; index < p.frames.size() - 3; index++) {
                byte[] frame = p.frames.get(2 + index);
                assertEquals(0, frame[1]);
                assertEquals(index, frame[2] & 255);
                int length = (frame[3] & 255) + 256 * (frame[4] & 255);
                assertEquals(length + 10, frame.length);
                assertEquals(0, length % Raster.STRIDE);
                assertTrue(length <= P1.CHUNK);
                assertEquals(2, frame[0]);
                assertEquals(3, frame[frame.length - 1]);
                int crc = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN).getInt(5 + length);
                assertEquals(P1.checksum(P1.SESSION, sheet.bits, pos, length), crc);
                for (int j = 0; j < length; j++) assertEquals(sheet.bits[pos++], frame[j + 5]);
            }
            assertEquals(sheet.bits.length, pos);
        }
    }

    @Test public void fullDataFramesReuseOneBufferAndTailHasExactSize() throws Exception {
        for (int rows : new int[]{1, 32, 65, Raster.MAX_HEIGHT - 1, Raster.MAX_HEIGHT}) {
            Printer p = new Printer();
            Raster sheet = new Raster(rows);
            sheet.bits[0] = 1;
            P1.print(p, sheet, _ -> { });
            assertEquals((rows + 31) / 32 + 3, p.frames.size());
            assertEquals(rows > 32 && rows % 32 != 0 ? 2 : 1, p.dataBuffers.size());
            int lastRows = (rows - 1) % 32 + 1;
            assertEquals(lastRows * Raster.STRIDE + 10, p.frames.get(p.frames.size() - 2).length);
        }
    }

    @Test public void noPrintingIfHandshakeMissingOrMalformed() {
        for (byte[] reply : new byte[][]{{}, {0}, {2, 0, 0, 0, 5}, {2, 3, 0, 0, 0, 0, 0, 0, 0, 9}}) {
            Printer p = new Printer();
            p.reply = reply;
            Raster sheet = new Raster(1);
            sheet.bits[0] = 1;
            assertThrows(IOException.class, () -> P1.print(p, sheet, ignored -> { }));
            assertEquals(1, p.frames.size());
        }
    }

    @Test public void emptyContentDoesNotEvenConnect() {
        Printer p = new Printer();
        assertThrows(IOException.class, () -> P1.print(p, new Raster(2), ignored -> { }));
        assertFalse(p.opened);
    }

    @Test public void batchSkipsBlankSheetsAndOnlyOpensOnce() throws Exception {
        Printer p = new Printer();
        Raster filled = new Raster(32);
        filled.bits[0] = 1;
        List<Integer> totals = new ArrayList<>();
        P1.pages(p, 3, i -> i == 1 ? new Raster(12) : filled,
                (i, n) -> totals.add((i * 100 + n) / 3));
        assertEquals(List.of(0, 33, 66, 66, 100), totals);
        assertEquals(6, p.frames.size());
        assertEquals(1, p.frames.stream().filter(f -> f[1] == 24).count());
        assertEquals(2, p.frames.stream().filter(f -> f[1] == 26).count());
    }

    @Test public void batchCancellationNeverLoadsNextPage() {
        Printer p = new Printer();
        Raster filled = new Raster(50);
        filled.bits[0] = 1;
        assertThrows(InterruptedException.class, () -> P1.pages(p, 2, i -> {
            assertEquals(0, i);
            return filled;
        }, (i, n) -> { if (n > 0) Thread.currentThread().interrupt(); }));
        assertEquals(3, p.frames.size());
    }

    @Test public void splitPagesAreLazyAndOrdered() throws Exception {
        Printer printer = new Printer();
        List<Integer> loaded = new ArrayList<>();
        List<Integer> progress = new ArrayList<>();
        P1.parts(printer, 2, (page, part) -> {
            loaded.add(page * 10 + part);
            Raster r = new Raster(32);
            r.bits[0] = (byte) (part + 1);
            return new P1.Piece(r, page == 0 ? 2 : 3);
        }, (page, part, total, percent) -> progress.add((100 * page + (100 * part + percent) / total) / 2));
        assertEquals(List.of(0, 1, 10, 11, 12), loaded);
        assertEquals(List.of(0, 25, 25, 50, 50, 66, 66, 83, 83, 100), progress);
        assertEquals(5, printer.frames.stream().filter(f -> f[1] == 26).count());
    }

    @Test public void cancellationNeverRetriesOrFeeds() {
        Printer p = new Printer();
        Raster sheet = new Raster(48);
        sheet.bits[0] = 1;
        assertThrows(InterruptedException.class, () -> P1.print(p, sheet, value -> {
            if (value > 0) Thread.currentThread().interrupt();
        }));
        assertEquals(3, p.frames.size());
    }
}

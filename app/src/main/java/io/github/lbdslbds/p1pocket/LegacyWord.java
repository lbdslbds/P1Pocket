package io.github.lbdslbds.p1pocket;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.BitSet;

/** Bounded, read-only CFB / Word 97–2003 main story reader (MS-CFB and MS-DOC §2.4.1). */
final class LegacyWord {
    private static final int MAX = 6 * 1024 * 1024;
    private static final int END = -2;
    private final ByteBuffer file;
    private final int sector;
    private final int[] fat;
    private final Stream directory;
    private final Stream miniFat, miniData;

    static String read(InputStream stream) throws IOException {
        byte[] bytes = stream.readNBytes(MAX + 1);
        if (bytes.length > MAX) throw WordText.large();
        try {
            return new LegacyWord(bytes).text();
        } catch (IndexOutOfBoundsException | ArithmeticException malformed) {
            throw invalid();
        }
    }

    private static PaperText.Problem invalid() {
        return new PaperText.Problem("无法读取 DOC，请使用未加密的 Word 97–2003 文档或另存为 PDF");
    }

    private LegacyWord(byte[] bytes) {
        file = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (file.getLong(0) != 0xe11ab1a1e011cfd0L || file.getShort(32) != 6) throw invalid();
        int shift = file.getShort(30);
        if (shift != 9 && shift != 12) throw invalid();
        sector = 1 << shift;
        int n = file.getInt(44);
        if (n < 1 || n > 109) throw invalid();
        fat = new int[n * (sector / 4)];
        for (int i = 0; i < n; i++) {
            int off = offset(file.getInt(76 + i * 4));
            for (int j = 0; j < sector / 4; j++) fat[i * (sector / 4) + j] = file.getInt(off + j * 4);
        }
        directory = new Stream(file.getInt(48), -1, false);
        int count = file.getInt(64);
        if (count < 0 || count > MAX / sector) throw invalid();
        miniFat = new Stream(file.getInt(60), count * sector, false);
        miniData = new Stream(directory.i32(116), directory.i32(120), false);
    }

    private int offset(int id) {
        if (id < 0 || id >= file.capacity() / sector - 1) throw invalid();
        return (id + 1) * sector;
    }

    private final class Stream {
        final int unit, size;
        final int[] offsets;

        Stream(int id, int length, boolean mini) {
            unit = mini ? 64 : sector;
            if (length < -1 || length > MAX) throw invalid();
            int limit = length == -1 ? file.capacity() / sector : (length + unit - 1) / unit;
            int[] blocks = new int[limit];
            BitSet seen = new BitSet();
            int count = 0;
            while (count < limit && id != END) {
                if (id < 0 || id >= MAX / unit || seen.get(id)) throw invalid();
                seen.set(id);
                blocks[count++] = mini ? miniData.at(id * 64) : offset(id);
                id = mini ? miniFat.i32(id * 4) : fat[id];
            }
            if (length >= 0 && count < limit) throw invalid();
            size = length == -1 ? count * unit : length;
            offsets = Arrays.copyOf(blocks, count);
        }

        int at(int p) {
            if (p < 0 || p >= size) throw invalid();
            return offsets[p / unit] + p % unit;
        }
        int u8(int p) { return file.get(at(p)) & 255; }
        int u16(int p) { return u8(p) | u8(p + 1) << 8; }
        int i32(int p) { return u16(p) | u16(p + 2) << 16; }
        String string(int start, int length, Charset charset) {
            byte[] b = new byte[length];
            for (int i = 0; i < length; i++) b[i] = file.get(at(start + i));
            return new String(b, charset);
        }
    }

    private Stream find(String name) {
        for (int pos = 0; pos + 128 <= directory.size; pos += 128) {
            if (directory.u8(pos + 66) != 2 || directory.u16(pos + 64) != (name.length() + 1) * 2) continue;
            if (directory.string(pos, name.length() * 2, StandardCharsets.UTF_16LE).equals(name)) {
                int size = directory.i32(pos + 120);
                if (size <= 0) throw invalid();
                return new Stream(directory.i32(pos + 116), size, size < 4096);
            }
        }
        throw invalid();
    }

    private String text() {
        Stream word = find("WordDocument");
        int flags = word.u16(10);
        if (word.u16(0) != 0xa5ec || (flags & 0x8100) != 0) throw invalid();
        Stream table = find((flags & 0x200) != 0 ? "1Table" : "0Table");
        int chars = word.i32(76);
        if (chars < 0 || chars > WordText.LIMIT) throw WordText.large();
        int p = word.i32(418), length = word.i32(422);
        if (p < 0 || length < 9 || length > table.size - p) throw invalid();
        int end = p + length;
        while (p < end && table.u8(p) == 1) p += 3 + table.u16(p + 1);
        if (p + 5 > end || table.u8(p++) != 2) throw invalid();
        int size = table.i32(p);
        p += 4;
        if (size < 4 || size > end - p || (size - 4) % 12 != 0) throw invalid();
        int pieces = (size - 4) / 12;
        int desc = p + (pieces + 1) * 4;
        StringBuilder raw = new StringBuilder(chars);
        for (int i = 0; i < pieces && raw.length() < chars; i++) {
            int first = table.i32(p + i * 4);
            int last = Math.min(chars, table.i32(p + (i + 1) * 4));
            if (first != raw.length() || last <= first) throw invalid();
            int packed = table.i32(desc + i * 8 + 2);
            boolean ansi = (packed & 0x40000000) != 0;
            int start = packed & 0x3fffffff;
            raw.append(word.string(ansi ? start / 2 : start, (last - first) * (ansi ? 1 : 2),
                    ansi ? Charset.forName("windows-1252") : StandardCharsets.UTF_16LE));
        }
        if (raw.length() != chars) throw invalid();
        StringBuilder out = new StringBuilder(chars);
        int field = 0;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == 19) { field++; continue; }
            if (c == 20 || c == 21) { field = Math.max(0, field - 1); continue; }
            if (field > 0) continue;
            if (c == 7) out.append(" | ");
            else if (c == '\r' || c == '\n' || c == 11 || c == 12) out.append('\n');
            else if (c == '\t') out.append("    ");
            else if (c >= ' ') out.append(c);
        }
        return out.toString().strip();
    }
}

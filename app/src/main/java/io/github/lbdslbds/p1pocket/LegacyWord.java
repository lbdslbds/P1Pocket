package io.github.lbdslbds.p1pocket;

import android.graphics.BitmapFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Bounded, read-only CFB / Word 97–2003 main story reader (MS-CFB and MS-DOC §2.4.1). */
final class LegacyWord {
    private static final int MAX = 6 * 1024 * 1024;
    private static final int END = -2;
    private final ByteBuffer file;
    private final int sector;
    private final int[] fat;
    private final Stream directory;
    private final Stream miniFat, miniData;

    static WordFlow read(InputStream stream) throws IOException {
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

    private WordFlow text() {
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
        Map<Integer, WordFlow.Image> images = new HashMap<>();
        Stream data = null;
        boolean checkedData = false;
        for (int i = 0; i < pieces && raw.length() < chars; i++) {
            int first = table.i32(p + i * 4);
            int last = Math.min(chars, table.i32(p + (i + 1) * 4));
            if (first != raw.length() || last <= first) throw invalid();
            int packed = table.i32(desc + i * 8 + 2);
            boolean ansi = (packed & 0x40000000) != 0;
            int start = packed & 0x3fffffff;
            raw.append(word.string(ansi ? start / 2 : start, (last - first) * (ansi ? 1 : 2),
                    ansi ? Charset.forName("windows-1252") : StandardCharsets.UTF_16LE));
            for (int k = first; k < last; k++) {
                if (raw.charAt(k) != 1) continue;
                if (images.size() >= 256) throw WordText.large();
                int address = (ansi ? start / 2 : start) + (k - first) * (ansi ? 1 : 2);
                if (!checkedData) {
                    checkedData = true;
                    try { data = find("Data"); }
                    catch (PaperText.Problem | IndexOutOfBoundsException missing) { data = null; }
                }
                int pos = picturePosition(word, table, address);
                images.put(k, describe(data, pos));
            }
        }
        if (raw.length() != chars) throw invalid();
        return LegacyContent.parse(raw.toString(), images);
    }

    // Resolve the property run for this exact character. Never print unrelated embedded objects.
    private static int picturePosition(Stream word, Stream table, int address) {
        int p = word.i32(250), bytes = word.i32(254);
        if (p < 0 || bytes < 12 || bytes > table.size - p || (bytes - 4) % 8 != 0) return -1;
        int pages = (bytes - 4) / 8;
        int low = 0, high = pages;
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (table.i32(p + (mid + 1) * 4) <= address) low = mid + 1;
            else high = mid;
        }
        if (low >= pages || table.i32(p + low * 4) > address) return -1;
        int block = table.i32(p + (pages + 1 + low) * 4) & 0x3fffff;
        if (block >= word.size / 512) return -1;
        int fkp = block * 512, count = word.u8(fkp + 511);
        if (count > 101) return -1;
        for (int i = 0; i < count; i++) {
            if (address < word.i32(fkp + 4 * i) || address >= word.i32(fkp + 4 * i + 4)) continue;
            int run = 2 * word.u8(fkp + 4 * (count + 1) + i);
            if (run < (count + 1) * 4 + count) return -1;
            int pos = fkp + run + 1, end = pos + word.u8(fkp + run);
            if (end > fkp + 511) return -1;
            while (pos + 2 <= end) {
                int code = word.u16(pos);
                pos += 2;
                if (code == 0x6a03 && pos + 4 <= end) return word.i32(pos); // sprmCPicLocation
                int step = switch (code >>> 13) {
                    case 0, 1 -> 1;
                    case 2, 4, 5 -> 2;
                    case 3 -> 4;
                    case 6 -> pos < end ? word.u8(pos) + 1 : 1;
                    default -> 3;
                };
                pos += step;
            }
        }
        return -1;
    }

    // Measure just the image header for pagination. Pixels are read on demand.
    private static WordFlow.Image describe(Stream data, int pos) {
        if (data == null || pos < 0) return null;
        InputStream header = image(data, pos, 64 * 1024);
        if (header == null) return null;
        BitmapFactory.Options info = new BitmapFactory.Options();
        info.inJustDecodeBounds = true;
        BitmapFactory.decodeStream(header, null, info);
        return new WordFlow.Image(Integer.toString(pos), info.outWidth, info.outHeight);
    }

    private static InputStream image(Stream data, int pos, int max) {
        if (pos < 0 || pos > data.size - 68 || data.u16(pos + 4) != 68) return null;
        int bytes = data.i32(pos);
        if (bytes < 76 || bytes > data.size - pos) return null;
        // Inline OfficeArt records contain a BLIP header, one or two UIDs and a tag.
        int end = pos + bytes;
        for (int q = pos + 68; q + 8 <= Math.min(end, pos + 65536); q++) {
            int type = data.u16(q + 2);
            if (type != 0xf01d && type != 0xf01e && type != 0xf02a) continue;
            int length = data.i32(q + 4);
            if (length < 25 || length > end - q - 8) continue;
            int head = ((data.u16(q) >>> 4) & 1) == 0 ? 17 : 33;
            int start = q + 8 + head;
            if (length < head + 8) continue;
            if (data.u16(start) != 0x5089 && data.u16(start) != 0xd8ff) continue;
            return new InputStream() {
                int cursor = start;
                final int limit = start + Math.min(max, length - head);
                @Override public int read() {
                    return cursor < limit ? data.u8(cursor++) : -1;
                }
                @Override public int read(byte[] b, int off, int len) {
                    if (len == 0) return 0;
                    if (cursor >= limit) return -1;
                    int n = Math.min(len, limit - cursor);
                    for (int i = 0; i < n; i++) b[off + i] = (byte) data.u8(cursor++);
                    return n;
                }
            };
        }
        return null;
    }

    static void pictures(InputStream input, Map<String, List<WordMedia.Picture>> wanted)
            throws IOException, InterruptedException {
        byte[] file = input.readNBytes(MAX + 1);
        if (file.length > MAX) throw WordText.large();
        try {
            Stream data = new LegacyWord(file).find("Data");
            for (var item : wanted.entrySet()) {
                if (Thread.interrupted()) throw new InterruptedException();
                InputStream photo = image(data, Integer.parseInt(item.getKey()), MAX);
                if (photo != null) WordMedia.decode(photo, item.getValue());
            }
        } catch (PaperText.Problem | IndexOutOfBoundsException badObject) {
            // Unsupported OLE and metafile objects are identified in the preview.
        }
    }
}

package io.github.lbdslbds.p1pocket;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Input bounds apply before parsing or laying out rich documents. */
final class PaperText {
    static final int LIMIT = 4096;
    static final int PLAIN = 0, MARKDOWN = 1, LATEX = 2;

    static final class Problem extends IllegalArgumentException {
        Problem(String message) { super(message); }
    }

    static int format(String file, String mime, int fallback) {
        String name = file == null ? "" : file.toLowerCase(Locale.ROOT);
        if (name.endsWith(".md") || name.endsWith(".markdown") || name.endsWith(".mdown")) return MARKDOWN;
        if (name.endsWith(".tex") || name.endsWith(".latex")) return LATEX;
        if (name.endsWith(".txt")) return PLAIN;
        if ("text/markdown".equals(mime) || "text/x-markdown".equals(mime)) return MARKDOWN;
        if ("text/x-tex".equals(mime) || "application/x-tex".equals(mime)
                || "application/x-latex".equals(mime)) return LATEX;
        return fallback;
    }

    static String read(InputStream stream) throws IOException {
        // UTF-8 can use three bytes per UTF-16 code unit, plus an optional BOM.
        int max = LIMIT * 3 + 3;
        byte[] bytes = stream.readNBytes(max + 1);
        if (bytes.length > max) throw tooLong();
        String input;
        try {
            input = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            throw new Problem("请选用 UTF-8 编码的文本文件");
        }
        if (input.startsWith("\ufeff")) input = input.substring(1);
        input = input.replace("\r\n", "\n").replace('\r', '\n');
        if (input.indexOf('\0') >= 0) throw new Problem("请选择文本文件");
        if (input.length() > LIMIT) throw tooLong();
        if (input.trim().isEmpty()) throw new Problem("文件没有可打印的内容");
        return input;
    }

    static Problem tooLong() { return new Problem("内容超过 4096 个字符，请分段导入"); }
}

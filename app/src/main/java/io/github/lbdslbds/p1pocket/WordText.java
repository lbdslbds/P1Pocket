package io.github.lbdslbds.p1pocket;

import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Stream the main WordprocessingML part. Never follow relationships or extract files. */
final class WordText {
    static final int LIMIT = 65536;
    private static final String WORD = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final String STRICT = "http://purl.oclc.org/ooxml/wordprocessingml/main";

    static PaperText.Problem large() {
        return new PaperText.Problem("Word 正文或文件过大，请拆分或另存为 PDF");
    }

    static String docx(InputStream stream) throws IOException {
        try (ZipInputStream zip = new ZipInputStream(stream)) {
            int remaining = 24 * 1024 * 1024;
            byte[] buffer = new byte[8192];
            for (int i = 0; i < 2048; i++) {
                ZipEntry entry = zip.getNextEntry();
                if (entry == null) break;
                if (entry.getName().equals("word/document.xml")) {
                    return content(new FilterInputStream(zip) {
                        private int left = 4 * 1024 * 1024;
                        @Override public int read() throws IOException {
                            if (--left < 0) throw large();
                            return super.read();
                        }
                        @Override public int read(byte[] bytes, int off, int count) throws IOException {
                            int n = super.read(bytes, off, count);
                            if (n > 0 && (left -= n) < 0) throw large();
                            return n;
                        }
                    });
                }
                for (int n; (n = zip.read(buffer)) >= 0;) {
                    if ((remaining -= n) < 0) throw large();
                }
            }
        }
        throw new PaperText.Problem("无法读取 DOCX，请选择未加密的 Word 文件");
    }

    private static String content(InputStream stream) throws IOException {
        XmlPullParser xml = Xml.newPullParser();
        StringBuilder body = new StringBuilder();
        try {
            xml.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false);
            xml.setInput(stream, null);
            int skip = -1;
            boolean inside = false;
            for (int event; (event = xml.nextToken()) != XmlPullParser.END_DOCUMENT;) {
                if (event == XmlPullParser.DOCDECL || xml.getDepth() > 128) {
                    throw new PaperText.Problem("无法解析此 Word 文档");
                }
                if (event != XmlPullParser.START_TAG && event != XmlPullParser.END_TAG) continue;
                String ns = xml.getNamespace();
                if (!WORD.equals(ns) && !STRICT.equals(ns)) continue;
                String name = xml.getName();
                boolean open = event == XmlPullParser.START_TAG;
                if (name.equals("body")) inside = open;
                if (!inside) continue;
                if (skip >= 0) {
                    if (!open && xml.getDepth() == skip) skip = -1;
                    continue;
                }
                if (open) {
                    switch (name) {
                        case "del", "moveFrom", "drawing", "object", "pict" -> skip = xml.getDepth();
                        case "t" -> body.append(xml.nextText());
                        case "br", "cr" -> body.append('\n');
                        case "tab" -> body.append("    ");
                        case "noBreakHyphen" -> body.append('-');
                    }
                } else {
                    switch (name) {
                        case "p" -> body.append('\n');
                        case "tc" -> {
                            if (body.length() > 0 && body.charAt(body.length() - 1) == '\n') {
                                body.setLength(body.length() - 1);
                            }
                            body.append(" | ");
                        }
                        case "tr" -> {
                            if (body.length() >= 3 && body.substring(body.length() - 3).equals(" | ")) {
                                body.setLength(body.length() - 3);
                            }
                            body.append('\n');
                        }
                    }
                }
                if (body.length() > LIMIT) throw large();
            }
        } catch (XmlPullParserException e) {
            throw new PaperText.Problem("无法读取 Word 正文，请检查文档是否完整");
        }
        return body.toString().strip();
    }
}

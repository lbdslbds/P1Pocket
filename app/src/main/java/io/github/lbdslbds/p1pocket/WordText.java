package io.github.lbdslbds.p1pocket;

import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import static org.xmlpull.v1.XmlPullParser.*;

/** Pull-parser for the main WordprocessingML story, native equations and embedded drawings. */
final class WordText {
    static final int LIMIT = 65536;
    private static final String WORD = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final String STRICT = "http://purl.oclc.org/ooxml/wordprocessingml/main";
    private static final String MATH = "http://schemas.openxmlformats.org/officeDocument/2006/math";
    private static final String STRICT_MATH = "http://purl.oclc.org/ooxml/officeDocument/math";

    private final WordFlow flow = new WordFlow();
    private boolean bodyFound, relsFound;
    private int characters, objects, cells, mathNodes;
    private XmlPullParser xml;

    static PaperText.Problem large() {
        return new PaperText.Problem("Word 正文或文件过大，请拆分或另存为 PDF");
    }

    static WordFlow docx(InputStream stream) throws IOException, InterruptedException {
        WordText reader = new WordText();
        WordArchive.visit(stream, reader::part);
        if (!reader.bodyFound) throw new PaperText.Problem("无法读取 DOCX，请选择未加密的 Word 文件");
        reader.flow.body.end();
        return reader.flow;
    }

    private boolean part(String name, InputStream in) throws IOException, InterruptedException {
        boolean rels = name.equals("word/_rels/document.xml.rels");
        if (!rels && !name.equals("word/document.xml")) return false;
        try {
            xml = Xml.newPullParser();
            xml.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false);
            xml.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
            xml.setInput(WordArchive.limit(in, (rels ? 1 : 4) * 1024 * 1024), null);
            if (rels) {
                relationships();
                relsFound = true;
            } else {
                while (next() != END_DOCUMENT) {
                    if (xml.getEventType() == START_TAG && word("body")) {
                        readText(flow.body, false);
                        bodyFound = true;
                        break;
                    }
                }
            }
            return bodyFound && (flow.pictures == 0 || relsFound);
        } catch (XmlPullParserException e) {
            throw new PaperText.Problem("无法读取 Word 内容，请检查文档是否完整");
        }
    }

    private int next() throws XmlPullParserException, IOException, InterruptedException {
        if (Thread.interrupted()) throw new InterruptedException();
        int event = xml.nextToken();
        if (event == DOCDECL || xml.getDepth() > 96) throw new PaperText.Problem("无法解析此 Word 文档");
        return event;
    }

    private boolean word(String key) {
        return key.equals(xml.getName()) && (WORD.equals(xml.getNamespace()) || STRICT.equals(xml.getNamespace()));
    }

    private boolean math() {
        return MATH.equals(xml.getNamespace()) || STRICT_MATH.equals(xml.getNamespace());
    }

    private String attr(String label) {
        for (int i = 0; i < xml.getAttributeCount(); i++) {
            if (label.equals(xml.getAttributeName(i))) return xml.getAttributeValue(i);
        }
        return "";
    }

    private void relationships() throws IOException, XmlPullParserException, InterruptedException {
        while (next() != END_DOCUMENT) {
            if (xml.getEventType() != START_TAG || !"Relationship".equals(xml.getName())) continue;
            if (!attr("Type").endsWith("/image") || "External".equalsIgnoreCase(attr("TargetMode"))) continue;
            String id = attr("Id");
            if (id.isEmpty() || id.length() > 128) continue;
            if (flow.media.targets.size() >= 1024) throw large();
            try {
                URI link = URI.create("/word/document.xml").resolve(attr("Target").replace(" ", "%20")).normalize();
                String path = link.getPath();
                if (link.isAbsolute() || link.getAuthority() != null || path == null
                        || !path.startsWith("/word/media/") || path.contains("..")) continue;
                flow.media.targets.put(id, path.substring(1));
            } catch (IllegalArgumentException ignored) {
                // Invalid or external references never cause I/O.
            }
        }
    }

    private void skip() throws IOException, XmlPullParserException, InterruptedException {
        int depth = xml.getDepth();
        while (next() != END_DOCUMENT) if (xml.getEventType() == END_TAG && xml.getDepth() == depth) break;
    }

    private void account(int size) {
        if ((characters += size) > LIMIT) throw large();
    }

    private void readText(WordFlow.Text out, boolean cell)
            throws IOException, XmlPullParserException, InterruptedException {
        int depth = xml.getDepth();
        boolean strong = false;
        while (next() != END_DOCUMENT) {
            String tag = xml.getName();
            if (xml.getEventType() == END_TAG) {
                if (depth == xml.getDepth()) return;
                if (word("p")) {
                    account(1);
                    out.raw.append('\n');
                }
                if (word("r")) strong = false;
                continue;
            }
            if (xml.getEventType() != START_TAG) continue;
            if (math() && tag.equals("oMath")) {
                mathNodes = 0;
                String tex = equation().tex();
                if (!tex.isBlank()) {
                    if (++objects > 1024) throw large();
                    account(tex.length());
                    out.object(new WordFlow.MathRun(tex));
                    flow.equations++;
                }
                continue;
            }
            if ("Fallback".equals(tag)) { skip(); continue; }
            if (!word(tag)) continue;
            switch (tag) {
                case "del", "moveFrom", "pPr", "sectPr" -> skip();
                case "b" -> strong = !List.of("false", "0", "off").contains(attr("val"));
                case "t" -> {
                    String text = xml.nextText();
                    account(text.length());
                    out.append(text, strong);
                }
                case "cr", "br" -> { account(1); out.raw.append('\n'); }
                case "tab" -> { account(4); out.raw.append("    "); }
                case "noBreakHyphen" -> { account(1); out.raw.append('-'); }
                case "drawing", "pict", "object" -> picture(out);
                case "tbl" -> {
                    if (cell) flow.missing = true; // Nested cells reflow as paragraphs.
                    else table(out);
                }
            }
        }
    }

    private OfficeMath equation() throws IOException, XmlPullParserException, InterruptedException {
        OfficeMath root = new OfficeMath(xml.getName());
        nodes(root);
        return root;
    }

    private void nodes(OfficeMath parent) throws IOException, XmlPullParserException, InterruptedException {
        int depth = xml.getDepth();
        while (next() != END_DOCUMENT) {
            if (xml.getEventType() == END_TAG && xml.getDepth() == depth) return;
            if (xml.getEventType() != START_TAG || !math()) continue;
            if (++mathNodes > 2048 || xml.getDepth() - depth > 48) throw large();
            String key = xml.getName();
            if (key.equals("ctrlPr") || key.equals("rPr")) { skip(); continue; }
            OfficeMath sub = parent.add(key);
            if (key.equals("t")) {
                sub.value = xml.nextText();
                if (sub.value.length() > PaperText.LIMIT) throw large();
            } else {
                sub.value = attr("val");
                nodes(sub);
            }
        }
    }

    private static int number(String raw, int fallback, int max) {
        try {
            int value = Integer.parseInt(raw);
            if (value > 0) return Math.min(value, max);
        } catch (NumberFormatException ignored) { }
        return fallback;
    }

    private void picture(WordFlow.Text out) throws IOException, XmlPullParserException, InterruptedException {
        int depth = xml.getDepth(), cx = 0, cy = 0;
        String id = "";
        while (next() != END_DOCUMENT) {
            if (xml.getEventType() == END_TAG && xml.getDepth() == depth) break;
            if (xml.getEventType() != START_TAG) continue;
            String tag = xml.getName();
            if (tag.equals("extent") || (cx == 0 && tag.equals("ext"))) {
                cx = number(attr("cx"), 0, 100000000);
                cy = number(attr("cy"), 0, 100000000);
            }
            if (id.isEmpty() && tag.equals("blip")) id = attr("embed");
            if (id.isEmpty() && tag.equals("imagedata")) id = attr("id");
        }
        if (++objects > 1024 || id.length() > 128) throw large();
        if (id.isEmpty()) flow.missing = true;
        out.newline();
        out.object(new WordFlow.Image(id, cx, cy));
        flow.pictures++;
    }

    private void table(WordFlow.Text out) throws IOException, XmlPullParserException, InterruptedException {
        flow.tables++;
        List<Integer> grid = new ArrayList<>();
        List<WordFlow.Cell> row = new ArrayList<>();
        boolean heading = false;
        int span = 1, depth = xml.getDepth();
        boolean continuation = false;
        while (next() != END_DOCUMENT) {
            if (xml.getEventType() == END_TAG && xml.getDepth() == depth) break;
            if (xml.getEventType() == END_TAG && word("tr") && !row.isEmpty()) {
                out.newline();
                out.object(new WordFlow.Row(row, grid, heading));
                out.newline();
                row = new ArrayList<>();
                heading = false;
                continue;
            }
            if (xml.getEventType() != START_TAG) continue;
            if (word("gridCol") && grid.size() < 12) grid.add(number(attr("w"), 1, 30000));
            if (word("tblHeader")) heading = true;
            if (word("tc")) {
                if (++cells > 1536) throw large();
                WordFlow.Text content = new WordFlow.Text();
                int start = xml.getDepth();
                while (next() != END_DOCUMENT) {
                    if (xml.getEventType() == END_TAG && xml.getDepth() == start) break;
                    if (xml.getEventType() != START_TAG) continue;
                    if (word("gridSpan")) span = number(attr("val"), 1, 13);
                    if (word("vMerge")) continuation = !"restart".equals(attr("val"));
                    if (word("p") || word("tbl")) {
                        readText(content, true);
                        content.newline();
                    }
                }
                content.end();
                row.add(new WordFlow.Cell(content, span, continuation));
                span = 1;
                continuation = false;
            }
        }
    }
}

package io.github.lbdslbds.p1pocket;

import org.commonmark.node.Code;
import org.commonmark.node.Heading;
import org.commonmark.node.Node;
import org.commonmark.node.StrongEmphasis;
import org.commonmark.ext.gfm.tables.TableBlock;
import org.commonmark.ext.task.list.items.TaskListItemMarker;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class TypesetTest {
    private static final class Trace implements Formula.Surface {
        final List<String> words = new ArrayList<>();
        final List<Float> baselines = new ArrayList<>();
        int rules;
        @Override public float width(String s, float size, int style) { return s.length() * size / 2; }
        @Override public void text(String s, float size, int style, float x, float y) {
            words.add(s);
            baselines.add(y);
        }
        @Override public void line(float x, float y, float x2, float y2, float weight) {
            assertTrue(weight > 0);
            rules++;
        }
        Formula.Box render(String raw) {
            Formula.Box f = Formula.layout(raw, 30, this);
            f.draw(this, 0, 0);
            return f;
        }
        float baseline(String word) { return baselines.get(words.indexOf(word)); }
    }

    private static List<Node> in(Node start, Class<?> type) {
        List<Node> result = new ArrayList<>();
        if (type.isInstance(start)) result.add(start);
        for (Node child = start.getFirstChild(); child != null; child = child.getNext()) {
            result.addAll(in(child, type));
        }
        return result;
    }

    @Test public void mathInsideMarkdownPreservesReservedCharactersAndEscapes() {
        Node doc = Markdown.parse("# 复习\n\n**重点** $a_i^2+\\frac{1}{n}$ 与 \\(b_j\\)\n\n"
                + "$$\n\\sum_{i=1}^{n} x_i\n$$\n\n\\[\\sqrt{2}\\]");
        assertEquals(1, in(doc, Heading.class).size());
        assertEquals(1, in(doc, StrongEmphasis.class).size());
        List<Node> math = in(doc, Markdown.MathNode.class);
        assertEquals(4, math.size());
        assertEquals("a_i^2+\\frac{1}{n}", ((Markdown.MathNode) math.get(0)).source);
        assertFalse(((Markdown.MathNode) math.get(1)).display);
        assertTrue(((Markdown.MathNode) math.get(2)).display);
        assertTrue(((Markdown.MathNode) math.get(3)).display);
    }

    @Test public void codeAndCurrencyStayLiteral() {
        Node doc = Markdown.parse("价格 $10 或 $20。 " + (char) 96 + "$not_math$" + (char) 96
                + " 和 \\$9\n\n~~~java\n$x$ + $y$\n~~~\n");
        assertEquals(1, in(doc, Code.class).size());
        assertTrue(in(doc, Markdown.MathNode.class).isEmpty());
    }

    @Test public void tablesAndTasksRecognized() {
        Node doc = Markdown.parse("- [x] OK\n- [ ] Todo\n\n| a | b |\n| --- | --- |\n| 1 | 2 |");
        assertEquals(2, in(doc, TaskListItemMarker.class).size());
        assertEquals(1, in(doc, TableBlock.class).size());
    }

    @Test public void nestedFractionsAndRootsAreGeometryNotRawCommands() {
        Trace trace = new Trace();
        Formula.Box formula = trace.render("$$\\frac{a^2}{\\sqrt[3]{b_i}}$$");
        assertTrue(formula.up() + formula.down() > 60);
        assertTrue(trace.rules >= 5);
        assertTrue(trace.baseline("a") < 0 && trace.baseline("b") > 0);
        assertTrue(trace.baseline("2") < trace.baseline("a"));
        assertTrue(trace.baseline("i") > trace.baseline("b"));
        assertFalse(trace.words.contains("frac"));
    }

    @Test public void summationLimitsAndGreekSymbols() {
        Trace trace = new Trace();
        trace.render("\\sum_{j=0}^{n} \\alpha_j \\leq \\infty");
        assertTrue(trace.words.containsAll(List.of("∑", "α", "≤", "∞")));
        assertTrue(trace.baseline("n") < trace.baseline("∑"));
        assertTrue(trace.baseline("j") > trace.baseline("∑"));
    }

    @Test public void matricesAndAlignedRows() {
        Trace trace = new Trace();
        trace.render("\\begin{bmatrix}1&2\\\\3&4\\end{bmatrix}");
        assertEquals(trace.baseline("1"), trace.baseline("2"), .01);
        assertTrue(trace.baseline("1") < trace.baseline("3"));
        trace.render("\\begin{aligned}x&=a+b\\\\y&=c\\end{aligned}");
        assertTrue(trace.baseline("x") < trace.baseline("y"));
    }

    @Test public void rejectIncompleteUnsupportedOrExcessivelyNestedInput() {
        for (String input : List.of("\\foo{x}", "\\frac{1}", "\\input{file}", "x^2^3", "x_{",
                "\\begin{matrix}a&b", "{".repeat(35) + "x" + "}".repeat(35))) {
            assertThrows(input, PaperText.Problem.class, () -> new Trace().render(input));
        }
    }

    @Test public void detectFormatFromNameOrShareType() {
        assertEquals(PaperText.MARKDOWN, PaperText.format("Notes.MD", "text/plain", 0));
        assertEquals(PaperText.LATEX, PaperText.format("formula.tex", null, 0));
        assertEquals(PaperText.LATEX, PaperText.format("", "application/x-tex", 0));
        assertEquals(PaperText.MARKDOWN, PaperText.format("", "text/markdown", 0));
        assertEquals(PaperText.PLAIN, PaperText.format("a.txt", "text/plain", 1));
    }

    @Test public void textImportIsBoundedAndStrictUtf8() throws Exception {
        byte[] input = "\ufeff中文\r\n$x$".getBytes(StandardCharsets.UTF_8);
        assertEquals("中文\n$x$", PaperText.read(new ByteArrayInputStream(input)));
        for (byte[] invalid : new byte[][]{new byte[0], {1, 0, 2}, {(byte) 0xff},
                "中".repeat(4097).getBytes(StandardCharsets.UTF_8)}) {
            assertThrows(PaperText.Problem.class, () -> PaperText.read(new ByteArrayInputStream(invalid)));
        }
    }
}

package io.github.lbdslbds.p1pocket;

import org.junit.Test;

import static org.junit.Assert.*;

public class OfficeMathTest {
    private static void letters(OfficeMath node, String value) {
        node.add("r").add("t").value = value;
    }
    private static void check(OfficeMath node, String expected) {
        assertEquals(expected, node.tex());
        Formula.Surface sink = new Formula.Surface() {
            public float width(String s, float size, int style) { return size * s.length() / 2; }
            public void text(String s, float em, int style, float x, float y) { }
            public void line(float x, float y, float x2, float y2, float weight) { }
        };
        assertTrue(Formula.layout(node.tex(), 26, sink).width() > 0);
    }
    @Test public void fractionAroundRadicalAndPower() {
        OfficeMath f = new OfficeMath("f");
        OfficeMath r = f.add("num").add("rad");
        letters(r.add("deg"), "3");
        OfficeMath s = r.add("e").add("sSup");
        letters(s.add("e"), "x");
        letters(s.add("sup"), "2");
        letters(f.add("den"), "a+b");
        check(f, "\\frac{\\sqrt[3]{{x}^{2}}}{a+b}");
    }
    @Test public void largeOperatorAndScripts() {
        OfficeMath sum = new OfficeMath("nary");
        sum.add("naryPr").add("chr").value = "∑";
        letters(sum.add("sub"), "i=1");
        letters(sum.add("sup"), "n");
        OfficeMath sub = sum.add("e").add("sSub");
        letters(sub.add("e"), "x");
        letters(sub.add("sub"), "i");
        check(sum, "\\sum_{i=1}^{n}{{x}_{i}}");
    }
    @Test public void matrixInsideDelimiters() {
        OfficeMath d = new OfficeMath("d");
        OfficeMath m = d.add("e").add("m");
        for (int i = 0; i < 2; i++) {
            OfficeMath row = m.add("mr");
            letters(row.add("e"), "1");
            letters(row.add("e"), "2");
        }
        check(d, "\\left(\\begin{matrix}1&2\\\\1&2\\end{matrix}\\right)");
    }
}

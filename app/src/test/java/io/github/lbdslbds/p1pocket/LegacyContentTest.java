package io.github.lbdslbds.p1pocket;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Map;

public class LegacyContentTest {
    @Test public void readsCommonEquationSwitchesWithoutGuessingOtherFields() {
        assertEquals("\\frac{ab}{2}", LegacyContent.equation("EQ \\F(ab,2)"));
        assertEquals("\\sqrt{x}", LegacyContent.equation("EQ \\R(,x)"));
        assertEquals("\\sqrt[3]{x}", LegacyContent.equation("eq \\r(3;x)"));
        assertNull(LegacyContent.equation("EQ \\F(a)"));
        assertNull(LegacyContent.equation("PAGE"));
    }

    @Test public void retainsObjectOrderCellsAndFieldResults() {
        WordFlow doc = LegacyContent.parse("\u0001\r左\u0007右\u0007\u00071\u00072\u0007\u0007"
                + "\u0013 EQ \\F(a,b)\u0014cached\u0015\r\u0013 PAGE \u00142\u0015", Map.of(0, new WordFlow.Image("86", 600, 180)));
        assertEquals(1, doc.pictures);
        assertEquals(1, doc.tables);
        assertEquals(1, doc.equations);
        assertFalse(doc.missing);
        assertEquals(4, doc.body.objects.size());
        assertTrue(doc.body.objects.get(0).value() instanceof WordFlow.Image);
        WordFlow.Row row = (WordFlow.Row) doc.body.objects.get(1).value();
        assertEquals("右", row.cells().get(1).content().raw.toString());
        assertEquals("\\frac{a}{b}", ((WordFlow.MathRun) doc.body.objects.get(3).value()).code());
        assertTrue(doc.body.raw.toString().endsWith("2"));
        assertFalse(doc.body.raw.toString().contains("cached"));
    }

    @Test public void reportsMissingImagesInsteadOfSubstitutingUnrelatedMedia() {
        WordFlow doc = LegacyContent.parse("图\u0001", Map.of());
        assertTrue(doc.missing);
        assertEquals("图[嵌入对象]", doc.body.raw.toString());
    }
}

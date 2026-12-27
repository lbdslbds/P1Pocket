package io.github.lbdslbds.p1pocket;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class AutoFormatTest {
    @Test public void plainNotesStayLiteral() {
        for (String text : List.of("今天学习\n明天复习", "日用品 $10 或 $20", "订单#42",
                "C:\\frac\\file.doc", "", "A & B", "user_id", "2026-12-27")) {
            assertFalse(text, AutoFormat.detect(text, 0).detected());
        }
    }

    @Test public void richTextAndInlineMathAreDetected() {
        for (String text : List.of("# 复习卡", "**加粗**", "- [x] 笔记", "~~修改~~", "$a^2$",
                "面积 $a b$", "公式 \\(x+y\\)", "~~~latex\n\\frac{1}{2}\n~~~", "| a | b |\n|---|---|\n|1|2|")) {
            AutoFormat found = AutoFormat.detect(text, 0);
            assertEquals(text, PaperText.MARKDOWN, found.chosen(true));
            assertEquals(PaperText.PLAIN, found.chosen(false));
            assertNotNull(found.markdown());
        }
    }

    @Test public void bareTexAndFormulaFilesRemainUsable() {
        for (String text : List.of("x=\\frac{-b\\pm\\sqrt{b^2-4ac}}{2a}", "\\frac{1}",
                "a^2+b^2=c^2", "\\Delta x", "\\int_0^1", "\\sum_{i=1}^{n} x_i", "\\int_0^1 x dx")) {
            assertEquals(text, PaperText.LATEX, AutoFormat.detect(text, 0).chosen(true));
            assertEquals(PaperText.PLAIN, AutoFormat.detect(text, 0).chosen(false));
        }
        assertEquals(PaperText.LATEX, AutoFormat.detect("a+b", PaperText.LATEX).mode());
    }

    @Test public void rejectMalformedOldWordFiles() {
        for (int n : new int[]{0, 12, 1024, 16384}) {
            assertThrows(PaperText.Problem.class, () -> LegacyWord.read(new java.io.ByteArrayInputStream(new byte[n])));
        }
    }
}

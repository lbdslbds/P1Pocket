package io.github.lbdslbds.p1pocket;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class PdfLayoutTest {
    @Test public void cropIncludesFaintMarksAndPadding() {
        PdfLayout.Ink ink = new PdfLayout.Ink();
        assertEquals(new PdfLayout.Box(0, 0, 100, 120), ink.box(100, 120, 1));
        int[] line = new int[100];
        Arrays.fill(line, 0xffffffff);
        line[20] = 0xfff4f4f4;
        line[90] = 0x00000000;
        ink.row(line, 15);
        line[77] = 0xff000000;
        ink.row(line, 84);
        assertEquals(new PdfLayout.Box(16, 11, 82, 89), ink.box(100, 120, 1));
    }

    @Test public void neighboringPiecesOverlapAndCoverEveryEdge() {
        PdfLayout.Box box = new PdfLayout.Box(20, 40, 420, 740);
        for (int x = 1; x <= 3; x++) for (int y = 1; y <= 3; y++) {
            PdfLayout.Settings s = new PdfLayout.Settings(true, x, y);
            PdfLayout.Tile first = PdfLayout.tile(box, s, 0);
            assertEquals(x * y, first.count());
            assertEquals(0, first.x() + 20 * first.scale(), .01f);
            assertEquals(0, first.y() + 40 * first.scale(), .01f);
            PdfLayout.Tile last = PdfLayout.tile(box, s, first.count() - 1);
            assertEquals(384, last.x() + 420 * last.scale(), .01f);
            assertEquals(last.height(), last.y() + 740 * last.scale(), 1f);
            for (int i = 1; i < first.count(); i++) {
                PdfLayout.Tile cur = PdfLayout.tile(box, s, i);
                if (i % x > 0) {
                    PdfLayout.Tile prev = PdfLayout.tile(box, s, i - 1);
                    assertEquals(PdfLayout.OVERLAP, 384 - prev.x() + cur.x(), .01f);
                }
                if (i >= x) {
                    PdfLayout.Tile above = PdfLayout.tile(box, s, i - x);
                    assertEquals(PdfLayout.OVERLAP, above.height() - above.y() + cur.y(), .01f);
                }
            }
        }
    }

    @Test public void veryLongPagesSplitAtBoundedHeightWithoutShrinking() {
        PdfLayout.Box area = new PdfLayout.Box(0, 0, 384, 15000);
        for (int i = 0; i < 4; i++) {
            PdfLayout.Tile tile = PdfLayout.tile(area, PdfLayout.Settings.DEFAULT, i);
            assertEquals(4, tile.count());
            assertTrue(tile.height() <= Raster.MAX_HEIGHT);
            assertEquals(1, tile.scale(), 0);
        }
        assertThrows(IllegalArgumentException.class, () -> PdfLayout.tile(area, PdfLayout.Settings.DEFAULT, 4));
    }
}

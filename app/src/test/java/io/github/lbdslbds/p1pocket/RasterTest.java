package io.github.lbdslbds.p1pocket;

import static org.junit.Assert.*;

import java.util.Arrays;

import org.junit.Test;

public class RasterTest {
    @Test public void blackIsOneLeftmostDotIsHighBit() {
        Raster sheet = new Raster(2);
        Raster.Writer writer = new Raster.Writer(sheet, false, 128);
        int[] row = new int[384]; // transparent black prints white
        row[0] = row[2] = row[7] = row[8] = row[383] = 0xff000000;
        writer.put(row);
        Arrays.fill(row, 0xffffffff);
        writer.put(row);
        assertEquals(0xa1, sheet.bits[0] & 255);
        assertEquals(0x80, sheet.bits[1] & 255);
        assertEquals(1, sheet.bits[47]);
        for (int i = 48; i < 96; i++) assertEquals(0, sheet.bits[i]);
    }

    @Test public void ditherPreservesWhiteAndBlack() {
        Raster sheet = new Raster(2);
        Raster.Writer writer = new Raster.Writer(sheet, true, 182);
        int[] row = new int[384];
        Arrays.fill(row, 0xffffffff);
        writer.put(row);
        assertFalse(sheet.hasInk());
        Arrays.fill(row, 0xff000000);
        writer.put(row);
        for (int i = 48; i < 96; i++) assertEquals(255, sheet.bits[i] & 255);
    }

    @Test public void middleGrayProducesHalfTone() {
        Raster sheet = new Raster(64);
        Raster.Writer writer = new Raster.Writer(sheet, true, 128);
        int[] row = new int[384];
        Arrays.fill(row, 0xff808080);
        for (int i = 0; i < sheet.height; i++) writer.put(row);
        int count = 0;
        for (byte b : sheet.bits) count += Integer.bitCount(b & 255);
        assertEquals(0.5, (double) count / (384 * 64), 0.02);
    }

    @Test public void dimensionsAndBudgetAreBounded() {
        assertEquals(512, Raster.scaledHeight(3024, 4032));
        assertEquals(1, Raster.scaledHeight(10000, 1));
        assertEquals(192 * 1024, new Raster(Raster.MAX_HEIGHT).bits.length);
        assertThrows(IllegalArgumentException.class, () -> new Raster(0));
        assertThrows(IllegalArgumentException.class, () -> Raster.scaledHeight(1, Integer.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> Raster.scaledHeight(0, 15));
    }
}

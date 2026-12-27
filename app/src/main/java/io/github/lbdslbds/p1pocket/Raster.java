package io.github.lbdslbds.p1pocket;

import java.util.Arrays;

/** 1 bit per dot. Rows are stored in the same order in which the P1 prints them. */
final class Raster {
    static final int WIDTH = 384;
    static final int STRIDE = WIDTH / 8;
    static final int MAX_HEIGHT = 4096;

    final int height;
    final byte[] bits;

    Raster(int height) {
        if (height < 1 || height > MAX_HEIGHT) {
            throw new IllegalArgumentException("内容太长，请分成几次打印");
        }
        this.height = height;
        bits = new byte[STRIDE * height];
    }

    boolean hasInk() {
        for (byte b : bits) if (b != 0) return true;
        return false;
    }

    static int scaledHeight(int width, int height) {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("无效的图片尺寸");
        long rows = ((long) height * WIDTH + width / 2) / width;
        if (rows > MAX_HEIGHT) throw new IllegalArgumentException("图片太长，请先裁剪再打印");
        return (int) Math.max(1, rows);
    }

    /** Threshold or Floyd–Steinberg conversion, carrying just two rows of error. */
    static final class Writer {
        private final Raster out;
        private final int threshold;
        private final boolean photo;
        private int[] current, next;
        private int row;

        Writer(Raster out, boolean photo, int threshold) {
            this.out = out;
            this.photo = photo;
            this.threshold = threshold;
            if (photo) {
                current = new int[WIDTH + 2];
                next = new int[WIDTH + 2];
            }
        }

        void put(int[] pixels) {
            if (pixels.length < WIDTH || row >= out.height) throw new IllegalArgumentException();
            int offset = row++ * STRIDE;
            for (int x = 0; x < WIDTH; x++) {
                int c = pixels[x];
                int gray = (77 * ((c >> 16) & 255) + 150 * ((c >> 8) & 255)
                        + 29 * (c & 255) + 128) >> 8;
                // Composite transparent pixels on the white paper before dithering.
                gray = 255 - (255 - gray) * (c >>> 24) / 255;
                if (photo) {
                    gray = Math.min(255, Math.max(0, gray + thresholdOffset(gray, threshold)));
                    gray += current[x + 1] / 16;
                }
                boolean black = gray < (photo ? 128 : threshold);
                if (black) out.bits[offset + x / 8] |= (byte) (128 >>> (x & 7));
                if (photo) {
                    int error = black ? gray : gray - 255;
                    current[x + 2] += 7 * error;
                    next[x] += 3 * error;
                    next[x + 1] += 5 * error;
                    next[x + 2] += error;
                }
            }
            if (photo) {
                int[] swap = current;
                current = next;
                next = swap;
                Arrays.fill(next, 0);
            }
        }

        // Vary midtones without adding dots to pure white margins.
        private static int thresholdOffset(int gray, int threshold) {
            return (128 - threshold) * Math.min(gray, 255 - gray) / 128;
        }
    }
}

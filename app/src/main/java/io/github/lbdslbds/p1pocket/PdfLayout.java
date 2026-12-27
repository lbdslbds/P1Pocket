package io.github.lbdslbds.p1pocket;

/** Geometry in PDF points and printer dots. No bitmap is needed to plan one strip. */
final class PdfLayout {
    static final int OVERLAP = 12;
    private static final int MAX_ROWS = 64;
    record Settings(boolean trim, int zoom, int cuts) {
        static final Settings DEFAULT = new Settings(true, 1, 1);
        Settings {
            if (zoom < 1 || zoom > 3 || cuts < 1 || cuts > 3) throw new IllegalArgumentException();
        }
    }

    record Box(float left, float top, float right, float bottom) { }
    record Tile(int columns, int rows, float scale, float x, float y, int height) {
        int count() { return columns * rows; }
    }

    /** Keep even faint strokes and pad the crop. An empty scan never invents a tiny crop. */
    static final class Ink {
        private int left = Integer.MAX_VALUE, top = Integer.MAX_VALUE, right, bottom;

        void row(int[] pixels, int y) {
            for (int x = 0; x < pixels.length; x++) {
                int p = pixels[x];
                int gray = (((p >> 16) & 255) * 77 + ((p >> 8) & 255) * 150 + (p & 255) * 29) >> 8;
                if ((255 - gray) * (p >>> 24) <= 7 * 255) continue;
                left = Math.min(left, x);
                top = Math.min(top, y);
                right = Math.max(right, x + 1);
                bottom = Math.max(bottom, y + 1);
            }
        }

        Box box(int width, int height, float scale) {
            if (right == 0) return new Box(0, 0, width, height);
            return new Box(Math.max(0, (left - 4) / scale), Math.max(0, (top - 4) / scale),
                    Math.min(width, (right + 4) / scale), Math.min(height, (bottom + 4) / scale));
        }
    }

    static Tile tile(Box area, Settings settings, int index) {
        int columns = settings.zoom();
        int step = Raster.WIDTH - OVERLAP;
        float scale = (Raster.WIDTH + step * (columns - 1)) / (area.right - area.left);
        long height = (long) Math.ceil((area.bottom - area.top) * scale);
        if (height <= 0 || height > (long) MAX_ROWS * (Raster.MAX_HEIGHT - OVERLAP) || !(scale > 0)) {
            throw new IllegalArgumentException("PDF page is too long");
        }
        int dots = (int) height;
        int minimum = (dots + Raster.MAX_HEIGHT - OVERLAP - 1) / (Raster.MAX_HEIGHT - OVERLAP);
        int rows = Math.max(minimum, Math.min(settings.cuts(), Math.max(1, dots / (2 * OVERLAP))));
        if (index < 0 || index >= rows * columns) throw new IllegalArgumentException("Invalid segment");
        int row = index / columns, col = index % columns;
        int start = Math.max(0, row * dots / rows - OVERLAP / 2);
        int end = Math.min(dots, (row + 1) * dots / rows + OVERLAP / 2);
        return new Tile(columns, rows, scale, -area.left * scale - col * step,
                -area.top * scale - start, end - start);
    }
}

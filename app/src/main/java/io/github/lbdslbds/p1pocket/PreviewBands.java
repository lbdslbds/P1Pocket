package io.github.lbdslbds.p1pocket;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** Only expand visible rows. RenderThread can still reference dropped tiles, so do not recycle them. */
final class PreviewBands {
    private static final int ROWS = 128;
    private final Bitmap[] tiles = new Bitmap[Raster.MAX_HEIGHT / ROWS];
    private final RectF target = new RectF();
    private ByteBuffer scratch;

    void clear() {
        Arrays.fill(tiles, null);
        scratch = null;
    }

    int bytes() {
        int total = scratch == null ? 0 : scratch.capacity();
        for (Bitmap tile : tiles) if (tile != null) total += tile.getAllocationByteCount();
        return total;
    }

    void draw(Raster sheet, Rect visible, RectF paper, Canvas canvas, Paint paint) {
        float scale = paper.width() / Raster.WIDTH;
        int first = Math.max(0, (int) ((visible.top - paper.top) / scale) - 1);
        int end = Math.min(sheet.height, (int) ((visible.bottom - paper.top) / scale) + 2);
        if (end <= first) {
            clear();
            return;
        }
        int lo = first / ROWS, hi = (end - 1) / ROWS;
        for (int i = 0; i < tiles.length; i++) if (i < lo || i > hi) tiles[i] = null;
        for (int i = lo; i <= hi; i++) {
            int row = i * ROWS;
            Bitmap tile = tiles[i];
            if (tile == null) tiles[i] = tile = expand(sheet, row);
            // Snap both sides of each seam to the same device pixel.
            int top = Math.round(row * scale), bottom = Math.round((row + tile.getHeight()) * scale);
            target.set(paper.left, paper.top + top, paper.right, paper.top + bottom);
            canvas.drawBitmap(tile, null, target, paint);
        }
    }

    private Bitmap expand(Raster sheet, int row) {
        int height = Math.min(ROWS, sheet.height - row);
        Bitmap bitmap = Bitmap.createBitmap(Raster.WIDTH, height, Bitmap.Config.ALPHA_8);
        if (scratch == null) scratch = ByteBuffer.allocate(Raster.WIDTH * ROWS);
        scratch.clear();
        int from = row * Raster.STRIDE;
        for (int i = from; i < from + height * Raster.STRIDE; i++) {
            int bits = sheet.bits[i];
            for (int shift = 7; shift >= 0; shift--) scratch.put((byte) -((bits >>> shift) & 1));
        }
        scratch.flip();
        bitmap.copyPixelsFromBuffer(scratch);
        return bitmap;
    }
}

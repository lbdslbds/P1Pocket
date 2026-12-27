package io.github.lbdslbds.p1pocket;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.net.Uri;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Image dimensions survive pagination. Sampled pixels live only for the current sheet. */
final class WordMedia {
    boolean legacy;
    final Map<String, String> targets = new HashMap<>();
    private final ArrayList<Picture> visible = new ArrayList<>();

    static final class Picture extends Typeset.ObjectSpan {
        final String id;
        Bitmap mask;

        Picture(String id, long cx, long cy, int available) {
            this.id = id;
            width = available;
            double ratio = cx <= 0 || cy <= 0 ? .6 : (double) cy / cx;
            up = (int) Math.max(20, Math.min(720, Math.round(width * ratio))) + 6;
        }

        @Override void paintObject(Canvas canvas) {
            Paint brush = new Paint();
            if (mask != null) {
                canvas.drawBitmap(mask, 0, -up + 3, brush);
            } else {
                brush.setStyle(Paint.Style.STROKE);
                canvas.drawRect(1, -up + 4, width - 1, -4, brush);
                brush.setStyle(Paint.Style.FILL);
                brush.setTextSize(Math.min(18, width / 7f));
                brush.setTextAlign(Paint.Align.CENTER);
                canvas.drawText("图片未显示", width / 2f, -up / 2f + brush.getTextSize() / 3, brush);
            }
        }
    }

    void add(Picture picture) { visible.add(picture); }

    boolean load(Context app, Uri uri) throws IOException, InterruptedException {
        if (visible.isEmpty()) return true;
        Map<String, List<Picture>> wanted = new HashMap<>();
        for (Picture p : visible) {
            String name = targets.get(p.id);
            if (name != null) wanted.computeIfAbsent(name, key -> new ArrayList<>()).add(p);
        }
        if (wanted.isEmpty()) return false;
        try (InputStream stream = app.getContentResolver().openInputStream(uri)) {
            if (stream == null) throw new IOException("No document");
            if (legacy) LegacyWord.pictures(stream, wanted);
            else WordArchive.visit(stream, (name, in) -> {
                List<Picture> copies = wanted.remove(name);
                if (copies != null) decode(in, copies);
                return wanted.isEmpty();
            });
        }
        for (Picture p : visible) if (p.mask == null) return false;
        return true;
    }

    void clear() {
        for (Picture p : visible) {
            if (p.mask != null) p.mask.recycle();
            p.mask = null;
        }
        visible.clear();
    }

    static void decode(InputStream input, List<Picture> copies)
            throws IOException, InterruptedException {
        BufferedInputStream in = new BufferedInputStream(WordArchive.limit(input, 12 * 1024 * 1024), 16384);
        in.mark(256 * 1024);
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        BitmapFactory.decodeStream(in, null, opts);
        int w = opts.outWidth, h = opts.outHeight;
        if (w <= 0 || h <= 0 || w > 32768 || h > 32768 || (long) w * h > 100_000_000L) return;
        try { in.reset(); } catch (IOException headerTooLarge) { return; }
        int widest = 1, tallest = 1;
        for (Picture picture : copies) {
            widest = Math.max(widest, picture.width);
            tallest = Math.max(tallest, picture.up - 6);
        }
        int sample = 1;
        while (w / sample > widest * 2 || h / sample > tallest * 2) sample *= 2;
        opts.inSampleSize = sample;
        opts.inJustDecodeBounds = false;
        opts.inScaled = false;
        Bitmap original = BitmapFactory.decodeStream(in, null, opts);
        if (original == null) return;
        try {
            for (Picture picture : copies) {
                if (Thread.interrupted()) throw new InterruptedException();
                picture.mask = dither(original, picture.width, picture.up - 6);
            }
        } finally {
            original.recycle();
        }
    }

    private static Bitmap dither(Bitmap original, int width, int height) throws InterruptedException {
        float scale = Math.min((float) width / original.getWidth(), (float) height / original.getHeight());
        int w = Math.max(1, Math.round(original.getWidth() * scale));
        int h = Math.max(1, Math.round(original.getHeight() * scale));
        int left = (width - w) / 2, top = (height - h) / 2;
        Rect area = new Rect(left, top, left + w, top + h);
        Paint filter = new Paint(Paint.FILTER_BITMAP_FLAG);
        Raster raster = new Raster(height);
        Raster.Writer writer = new Raster.Writer(raster, true, 128);
        int[] line = new int[Raster.WIDTH];
        Bitmap strip = Bitmap.createBitmap(Raster.WIDTH, 64, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(strip);
            for (int y = 0; y < height; y += 64) {
                if (Thread.interrupted()) throw new InterruptedException();
                canvas.drawColor(Color.WHITE);
                canvas.drawBitmap(original, null, area, filter);
                area.offset(0, -64);
                for (int i = 0; i < Math.min(64, height - y); i++) {
                    strip.getPixels(line, 0, Raster.WIDTH, 0, i, Raster.WIDTH, 1);
                    writer.put(line);
                }
            }
        } finally {
            strip.recycle();
        }
        return Renderer.preview(raster, width);
    }
}

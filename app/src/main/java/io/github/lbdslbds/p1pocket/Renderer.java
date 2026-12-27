package io.github.lbdslbds.p1pocket;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Paint;
import android.graphics.text.LineBreaker;
import android.net.Uri;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.io.IOException;
import java.nio.ByteBuffer;

final class Renderer {
    private static final int PAD = 12;
    private static final int BAND = 64;

    static Raster text(String value, int size, Layout.Alignment alignment)
            throws InterruptedException {
        TextPaint brush = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        brush.setTextSize(size);
        brush.setColor(Color.BLACK);
        StaticLayout layout = StaticLayout.Builder
                .obtain(value, 0, value.length(), brush, Raster.WIDTH - 2 * PAD)
                .setAlignment(alignment).setLineSpacing(3, 1.06f)
                .setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE).build();
        Raster sheet = new Raster(layout.getHeight() + 2 * PAD);
        Raster.Writer writer = new Raster.Writer(sheet, false, 164);
        int[] pixels = new int[Raster.WIDTH];
        Bitmap strip = Bitmap.createBitmap(Raster.WIDTH, BAND, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(strip);
            for (int y = 0; y < sheet.height; y += BAND) {
                if (Thread.interrupted()) throw new InterruptedException();
                canvas.drawColor(Color.WHITE);
                canvas.save();
                canvas.translate(PAD, PAD - y);
                layout.draw(canvas);
                canvas.restore();
                for (int line = 0; line < Math.min(BAND, sheet.height - y); line++) {
                    strip.getPixels(pixels, 0, Raster.WIDTH, 0, line, Raster.WIDTH, 1);
                    writer.put(pixels);
                }
            }
        } finally {
            strip.recycle();
        }
        return sheet;
    }

    static Raster image(ContentResolver resolver, Uri uri, boolean photo, int threshold)
            throws IOException, InterruptedException {
        ImageDecoder.Source source = ImageDecoder.createSource(resolver, uri);
        Bitmap bitmap = ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
            int w = info.getSize().getWidth();
            int h = info.getSize().getHeight();
            if ((long) w * h > 100_000_000L || w > 32768 || h > 32768) {
                throw new IllegalArgumentException("原图过大，请先缩小图片");
            }
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            decoder.setMemorySizePolicy(ImageDecoder.MEMORY_POLICY_LOW_RAM);
            decoder.setTargetSize(Raster.WIDTH, Raster.scaledHeight(w, h));
        });
        try {
            Raster sheet = new Raster(bitmap.getHeight());
            Raster.Writer writer = new Raster.Writer(sheet, photo, threshold);
            int[] pixels = new int[Raster.WIDTH];
            for (int row = 0; row < sheet.height; row++) {
                if (Thread.interrupted()) throw new InterruptedException();
                bitmap.getPixels(pixels, 0, Raster.WIDTH, 0, row, Raster.WIDTH, 1);
                writer.put(pixels);
            }
            return sheet;
        } finally {
            bitmap.recycle();
        }
    }

    // One alpha byte per dot. The preview is made from the actual print data.
    static Bitmap preview(Raster sheet) {
        Bitmap result = Bitmap.createBitmap(Raster.WIDTH, sheet.height, Bitmap.Config.ALPHA_8);
        ByteBuffer mask = ByteBuffer.allocate(result.getByteCount());
        for (byte bits : sheet.bits) {
            for (int bit = 7; bit >= 0; bit--) mask.put((byte) -((bits >>> bit) & 1));
        }
        mask.rewind();
        result.copyPixelsFromBuffer(mask);
        return result;
    }
}

package io.github.lbdslbds.p1pocket;

import android.content.Context;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.Layout;
import android.text.StaticLayout;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Locale;

/** Word pages are lengths of thermal paper. A PDF page keeps its original aspect ratio. */
final class PaperBook {
    record Page(Raster raster, int count, int parts, int columns, String note) { }
    private static final int[] SIZES = {20, 26, 34};
    private final Uri uri;
    final String title;
    private final String text;
    private StaticLayout layout;
    private int lastSize;
    private final ArrayList<Integer> boundaries = new ArrayList<>();

    private PaperBook(Uri uri, String title, String text) {
        this.uri = uri;
        this.title = title;
        this.text = text;
    }

    boolean pdf() { return text == null; }

    static PaperBook open(Context context, Uri uri, String name, String mime) throws IOException {
        String ext = name.toLowerCase(Locale.ROOT);
        boolean pdf = ext.endsWith(".pdf") || "application/pdf".equals(mime);
        if (pdf) return new PaperBook(uri, name.isBlank() ? "PDF" : name, null);
        boolean modern = ext.endsWith(".docx") || "application/vnd.openxmlformats-officedocument.wordprocessingml.document".equals(mime);
        if (!modern && !ext.endsWith(".doc") && !"application/msword".equals(mime)) return null;
        try (InputStream stream = context.getContentResolver().openInputStream(uri)) {
            if (stream == null) throw new IOException("No stream");
            String body = modern ? WordText.docx(stream) : LegacyWord.read(stream);
            if (body.isBlank()) throw new PaperText.Problem("未找到 Word 正文，图片文档请另存为 PDF");
            return new PaperBook(uri, name.isBlank() ? "Word" : name, body);
        }
    }

    Page read(Context app, int number, int style, PdfLayout.Settings options, int part)
            throws IOException, InterruptedException {
        if (Thread.interrupted()) throw new InterruptedException();
        if (pdf()) return PdfService.read(app, uri, number, style == 1, options, part);
        return word(number, SIZES[style]);
    }

    private synchronized Page word(int number, int size) throws InterruptedException {
        if (layout == null || lastSize != size) {
            layout = Typeset.lines(text, size, Raster.WIDTH - 24, Typeface.SANS_SERIF, Layout.Alignment.ALIGN_NORMAL);
            lastSize = size;
            boundaries.clear();
            boundaries.add(0);
            int start = 0;
            for (int i = 0; i < layout.getLineCount(); i++) {
                int top = layout.getLineTop(i);
                if (top > start && layout.getLineBottom(i) - start > 1440) {
                    boundaries.add(top);
                    start = top;
                }
            }
            boundaries.add(layout.getHeight());
        }
        if (number < 0 || number >= boundaries.size() - 1) throw new PaperText.Problem("页码超出范围");
        return new Page(Renderer.textPage(layout, boundaries.get(number), boundaries.get(number + 1)),
                boundaries.size() - 1, 1, 1, "仅提取正文并按纸宽分页，不含图片和原版式。");
    }
}

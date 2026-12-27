package io.github.lbdslbds.p1pocket;

import android.content.Context;
import android.net.Uri;

import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

/** Word pages are lengths of thermal paper. A PDF page keeps its original aspect ratio. */
final class PaperBook {
    record Page(Raster raster, int count, int parts, int columns, String note) { }
    private static final int[] SIZES = {20, 26, 34};
    private final Uri uri;
    final String title;
    private final boolean modern;
    private volatile WordPages word;

    private PaperBook(Uri uri, String title, boolean modern, WordPages word) {
        this.uri = uri;
        this.title = title;
        this.modern = modern;
        this.word = word;
    }

    // The service holds this snapshot. Dropping a view cache must never interrupt a print.
    PaperBook forPrint() { return new PaperBook(uri, title, modern, word); }

    void trim() {
        if (word != null) word = new WordPages(null);
    }

    boolean pdf() { return word == null; }

    static PaperBook open(Context context, Uri uri, String name, String mime) throws IOException, InterruptedException {
        String ext = name.toLowerCase(Locale.ROOT);
        boolean pdf = ext.endsWith(".pdf") || "application/pdf".equals(mime);
        if (pdf) return new PaperBook(uri, name.isBlank() ? "PDF" : name, false, null);
        boolean modern = ext.endsWith(".docx") || "application/vnd.openxmlformats-officedocument.wordprocessingml.document".equals(mime);
        if (!modern && !ext.endsWith(".doc") && !"application/msword".equals(mime)) return null;
        return new PaperBook(uri, name.isBlank() ? "Word" : name, modern,
                new WordPages(readWord(context, uri, modern)));
    }

    static WordFlow readWord(Context context, Uri uri, boolean modern) throws IOException, InterruptedException {
        try (InputStream stream = context.getContentResolver().openInputStream(uri)) {
            if (stream == null) throw new IOException("No stream");
            WordFlow body = modern ? WordText.docx(stream) : LegacyWord.read(stream);
            if (body.body.raw.toString().isBlank()) throw new PaperText.Problem("未找到 Word 正文，图片文档请另存为 PDF");
            return body;
        }
    }

    Page read(Context app, int number, int style, PdfLayout.Settings options, int part)
            throws IOException, InterruptedException {
        if (Thread.interrupted()) throw new InterruptedException();
        if (pdf()) return PdfService.read(app, uri, number, style == 1, options, part);
        return word.read(app, uri, modern, number, SIZES[style]);
    }
}

package io.github.lbdslbds.p1pocket;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.style.StyleSpan;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** The Word source stores runs, object references and cell boundaries, never full page bitmaps. */
final class WordFlow {
    static final int WIDTH = Raster.WIDTH - 24;
    final WordMedia media = new WordMedia();
    final Text body = new Text();
    boolean legacy, missing, simplified;
    int pictures, equations, tables;

    record Image(String id, long width, long height) { }
    record MathRun(String code) { }
    record Mark(int position, Object value) { }
    record Cell(Text content, int span, boolean continuation) { }
    record Row(List<Cell> cells, List<Integer> widths, boolean heading) { }
    record Weight(int from, int to) { }

    static final class Text {
        final StringBuilder raw = new StringBuilder();
        final List<Mark> objects = new ArrayList<>();
        final List<Weight> bold = new ArrayList<>();

        void append(String value, boolean strong) {
            int start = raw.length();
            raw.append(value);
            if (strong && raw.length() > start) bold.add(new Weight(start, raw.length()));
        }

        void object(Object item) {
            objects.add(new Mark(raw.length(), item));
            raw.append('\ufffc');
        }

        void newline() {
            if (raw.length() > 0 && raw.charAt(raw.length() - 1) != '\n') raw.append('\n');
        }

        void end() {
            while (raw.length() > 0 && raw.charAt(raw.length() - 1) == '\n') raw.setLength(raw.length() - 1);
        }
    }

    StaticLayout layout(int size) {
        simplified = false;
        return compose(body, size, WIDTH, false);
    }

    private StaticLayout compose(Text source, int size, int available, boolean bold) {
        SpannableStringBuilder value = new SpannableStringBuilder(source.raw);
        for (Weight run : source.bold) {
            if (run.from < value.length()) value.setSpan(new StyleSpan(Typeface.BOLD), run.from,
                    Math.min(value.length(), run.to), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (bold && value.length() > 0) {
            value.setSpan(new StyleSpan(Typeface.BOLD), 0, value.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        for (int i = source.objects.size() - 1; i >= 0; i--) {
            Mark mark = source.objects.get(i);
            Typeset.ObjectSpan span;
            if (mark.value instanceof Image image) {
                span = new WordMedia.Picture(image.id, image.width, image.height, available);
            } else if (mark.value instanceof MathRun math) {
                try {
                    span = new Typeset.Equation(math.code, size, available, Typeface.SANS_SERIF);
                } catch (PaperText.Problem unsupported) {
                    simplified = true;
                    value.replace(mark.position, mark.position + 1, math.code);
                    continue;
                }
            } else {
                span = new GridLine((Row) mark.value, size, available);
            }
            value.setSpan(span, mark.position, mark.position + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return Typeset.lines(value, size, available, Typeface.SANS_SERIF, Layout.Alignment.ALIGN_NORMAL);
    }

    private final class GridLine extends Typeset.ObjectSpan {
        final ArrayList<StaticLayout> cells = new ArrayList<>();
        final int[] edges;
        final boolean[] continues;
        final List<Integer> table;
        int top, bottom;
        boolean first, last;

        GridLine(Row row, int size, int available) {
            table = row.widths;
            int columns = 0;
            for (Cell cell : row.cells) columns += cell.span;
            if (columns < 1 || columns > 12 || available < columns * 22) {
                throw new PaperText.Problem("Word 表格过宽，请另存为 PDF 后分段放大打印");
            }
            width = available;
            edges = new int[row.cells.size() + 1];
            continues = new boolean[row.cells.size()];
            // Keep the original column proportions while reserving room for at least one glyph.
            int[] weights = new int[columns];
            int sum = 0;
            for (int c = 0; c < columns; c++) {
                weights[c] = row.widths.size() == columns ? row.widths.get(c) : 1;
                sum += weights[c];
            }
            int col = 0, accumulated = 0;
            for (int i = 0; i < row.cells.size(); i++) {
                Cell cell = row.cells.get(i);
                for (int c = 0; c < cell.span; c++) accumulated += weights[col++];
                edges[i + 1] = 22 * col + (width - 22 * columns) * accumulated / sum;
                int inner = edges[i + 1] - edges[i] - 8;
                int font = Math.min(Math.max(14, Math.round(size * .84f)), inner);
                StaticLayout layout = compose(cell.content, font, inner, row.heading);
                cells.add(layout);
                continues[i] = cell.continuation;
                up = Math.max(up, layout.getHeight() + 8);
            }
            if (up > 3900) throw new PaperText.Problem("表格单行过长，请使用小字号或另存为 PDF");
        }

        // Android inserts paragraph spacing between replacement spans. Extend the
        // dividers through that space, but close the grid at every paper break.
        private boolean adjacent(Spanned text, int pos, int from, int to) {
            if (pos < from || pos >= to || text.charAt(pos) != '\ufffc') return false;
            GridLine[] neighbor = text.getSpans(pos, pos + 1, GridLine.class);
            return neighbor.length == 1 && neighbor[0].table == table;
        }

        void position(StaticLayout page, Spanned text, int from, int to) {
            int pos = text.getSpanStart(this);
            int line = page.getLineForOffset(pos);
            int baseline = page.getLineBaseline(line);
            first = !adjacent(text, pos - 2, from, to);
            last = !adjacent(text, pos + 2, from, to);
            top = first ? -up : page.getLineTop(line) - baseline;
            bottom = last ? 0 : page.getLineTop(line + 1) - baseline;
        }

        @Override void paintObject(Canvas canvas) {
            Paint ink = new Paint();
            for (int i = 0; i < cells.size(); i++) {
                int x = edges[i], end = edges[i + 1];
                canvas.drawRect(x, top, x + 1, bottom, ink);
                if (first || !continues[i]) canvas.drawRect(x, top, end, top + 1, ink);
                canvas.save();
                canvas.clipRect(x + 1, top + 1, end - 1, bottom - 1);
                canvas.translate(x + 4, -up + 4 + (bottom / 2));
                cells.get(i).draw(canvas);
                canvas.restore();
            }
            canvas.drawRect(width - 1, top, width, bottom, ink);
            if (last) canvas.drawRect(0, bottom - 1, width, bottom, ink);
        }
    }

    private void collect(StaticLayout page, int start, int end) {
        if (!(page.getText() instanceof Spanned rich)) return;
        for (Typeset.ObjectSpan span : rich.getSpans(start, end, Typeset.ObjectSpan.class)) {
            if (span instanceof WordMedia.Picture picture) media.add(picture);
            if (span instanceof GridLine line) {
                line.position(page, rich, start, end);
                for (StaticLayout cell : line.cells) collect(cell, 0, cell.getText().length());
            }
        }
    }

    PaperBook.Page render(Context app, Uri uri, StaticLayout layout, int y0, int y1, int count)
            throws IOException, InterruptedException {
        try {
            int from = layout.getLineStart(layout.getLineForVertical(y0));
            int to = layout.getLineEnd(layout.getLineForVertical(y1 - 1));
            collect(layout, from, to);
            boolean complete = media.load(app, uri);
            String note = legacy ? "旧版 DOC · 图片 " + pictures + " · 表格 " + tables + " · 公式 " + equations
                    : "按纸宽排版 · 图片 " + pictures + " · 表格 " + tables + " · 公式 " + equations;
            if (missing || simplified || !complete) {
                note += "\n部分对象已简化或未显示，请核对预览，必要时改用 PDF。";
            }
            return new PaperBook.Page(Renderer.textPage(layout, y0, y1), count, 1, 1, note);
        } finally {
            media.clear();
        }
    }
}

package io.github.lbdslbds.p1pocket;

import android.content.Context;
import android.net.Uri;
import android.text.StaticLayout;

import java.io.IOException;
import java.util.Arrays;

/** A preview and a print job can share a layout. A hidden UI drops only its own reference. */
final class WordPages {
    private WordFlow content;
    private StaticLayout layout;
    private int size, pages;
    private int[] edges;

    WordPages(WordFlow content) { this.content = content; }

    synchronized PaperBook.Page read(Context app, Uri uri, boolean modern, int page, int font)
            throws IOException, InterruptedException {
        if (content == null) content = PaperBook.readWord(app, uri, modern);
        if (layout == null || size != font) {
            layout = null;
            StaticLayout lines = content.layout(font);
            int[] offsets = new int[8];
            int count = 1, start = 0;
            for (int i = 0; i < lines.getLineCount(); i++) {
                if (Thread.interrupted()) throw new InterruptedException();
                int top = lines.getLineTop(i);
                if (top > start && lines.getLineBottom(i) - start > 1440) {
                    if (count + 1 >= offsets.length) offsets = Arrays.copyOf(offsets, offsets.length * 2);
                    offsets[count++] = top;
                    start = top;
                }
            }
            offsets[count] = lines.getHeight();
            edges = offsets;
            pages = count;
            size = font;
            layout = lines;
        }
        if (page < 0 || page >= pages) throw new PaperText.Problem("页码超出范围");
        return content.render(app, uri, layout, edges[page], edges[page + 1], pages);
    }
}

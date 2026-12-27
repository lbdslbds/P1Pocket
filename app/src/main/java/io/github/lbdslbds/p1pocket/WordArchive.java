package io.github.lbdslbds.p1pocket;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** No archive path is ever opened on disk. Stop before inflating unused trailing parts. */
final class WordArchive {
    interface Visitor {
        boolean read(String name, InputStream in) throws IOException, InterruptedException;
    }

    static void visit(InputStream stream, Visitor visitor) throws IOException, InterruptedException {
        try (ZipInputStream zip = new ZipInputStream(stream)) {
            byte[] buffer = new byte[8192];
            InputStream budget = limit(zip, 48 * 1024 * 1024);
            for (int i = 0; i < 2048; i++) {
                if (Thread.interrupted()) throw new InterruptedException();
                ZipEntry entry = zip.getNextEntry();
                if (entry == null) return;
                if (visitor.read(entry.getName(), budget)) return;
                while (budget.read(buffer) != -1) {
                    if (Thread.interrupted()) throw new InterruptedException();
                }
            }
            throw WordText.large();
        }
    }

    static InputStream limit(InputStream input, int max) {
        return new FilterInputStream(input) {
            private int remaining = max;
            private void take(int n) {
                if (n > 0 && (remaining -= n) < 0) throw WordText.large();
            }
            @Override public int read() throws IOException {
                int b = in.read();
                if (b >= 0) take(1);
                return b;
            }
            @Override public int read(byte[] bytes, int off, int count) throws IOException {
                int n = in.read(bytes, off, Math.min(count, Math.max(1, remaining + 1)));
                take(n);
                return n;
            }
            @Override public long skip(long n) throws IOException {
                long consumed = in.skip(Math.min(n, Math.max(1, remaining + 1)));
                take((int) consumed);
                return consumed;
            }
            @Override public void close() { /* the archive owns the stream */ }
        };
    }
}

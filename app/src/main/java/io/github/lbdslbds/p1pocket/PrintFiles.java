package io.github.lbdslbds.p1pocket;

import android.content.ContentResolver;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.IOException;
import java.io.InputStream;

final class PrintFiles {
    static final String[] NAMES = {"黑体", "衬线", "等宽", "手写", "粗体", "自选"};
    static final int CUSTOM = 5;

    static Typeface system(int index) {
        return switch (index) {
            case 1 -> Typeface.SERIF;
            case 2 -> Typeface.MONOSPACE;
            case 3 -> Typeface.create("cursive", Typeface.NORMAL);
            case 4 -> Typeface.DEFAULT_BOLD;
            default -> Typeface.SANS_SERIF;
        };
    }

    static Typeface loadFont(ContentResolver resolver, Uri uri) throws IOException {
        // SAF grants access to this one file. The font is mapped, never copied to app storage.
        try (ParcelFileDescriptor file = resolver.openFileDescriptor(uri, "r")) {
            if (file == null || file.getStatSize() <= 0 || file.getStatSize() > 32L * 1024 * 1024) {
                throw new PaperText.Problem("请选择不超过 32 MiB 的本地 TTF 或 OTF 字体");
            }
            Typeface result = new Typeface.Builder(file.getFileDescriptor()).build();
            if (result == null) throw new PaperText.Problem("无法加载字体，请选择有效的 TTF 或 OTF 文件");
            return result;
        }
    }

    record Document(String text, int mode) { }

    static String name(ContentResolver resolver, Uri uri) {
        String name = "";
        try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) name = cursor.getString(0);
        } catch (IllegalArgumentException ignored) {
            // Some share providers expose only the stream and MIME type.
        }
        return name == null ? "" : name;
    }

    static Document read(ContentResolver resolver, Uri uri, String name, int fallback) throws IOException {
        int mode = PaperText.format(name, resolver.getType(uri), fallback);
        try (InputStream stream = resolver.openInputStream(uri)) {
            if (stream == null) throw new IOException("没有文件内容");
            return new Document(PaperText.read(stream), mode);
        }
    }
}

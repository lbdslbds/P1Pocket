package io.github.lbdslbds.p1pocket;

import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;

import java.io.IOException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/** The isolated renderer gets only a read-only descriptor and returns one 1-bit page. */
public final class PdfService extends Service {
    private static final int PAGE = IBinder.FIRST_CALL_TRANSACTION;
    private static final String TOKEN = "io.github.lbdslbds.p1pocket.pdf";
    private final Binder worker = new Binder() {
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (code != PAGE || reply == null) return super.onTransact(code, data, reply, flags);
            data.enforceInterface(TOKEN);
            try (ParcelFileDescriptor fd = data.readFileDescriptor();
                 PdfRenderer pdf = new PdfRenderer(fd)) {
                int number = data.readInt();
                boolean photo = data.readBoolean();
                PdfLayout.Settings options = new PdfLayout.Settings(data.readBoolean(), data.readInt(), data.readInt());
                int index = data.readInt();
                try (PdfRenderer.Page page = pdf.openPage(number)) {
                    PdfLayout.Box area = options.trim() ? bounds(page)
                            : new PdfLayout.Box(0, 0, page.getWidth(), page.getHeight());
                    PdfLayout.Tile part = PdfLayout.tile(area, options, index);
                    Raster raster = render(page, photo, part);
                    reply.writeInt(pdf.getPageCount());
                    reply.writeInt(part.count());
                    reply.writeInt(part.columns());
                    reply.writeInt(raster.height);
                    reply.writeByteArray(raster.bits);
                }
            } catch (SecurityException e) {
                reply.writeInt(-1);
            } catch (IOException | RuntimeException e) {
                reply.writeInt(0);
            }
            return true;
        }
    };

    @Override public IBinder onBind(Intent intent) { return worker; }

    // A small rolling scan finds margins without rasterizing a full-size page.
    private static PdfLayout.Box bounds(PdfRenderer.Page page) {
        float scale = Math.min(384f / page.getWidth(), 1280f / page.getHeight());
        int width = Math.max(1, (int) Math.ceil(page.getWidth() * scale));
        int height = Math.max(1, (int) Math.ceil(page.getHeight() * scale));
        PdfLayout.Ink ink = new PdfLayout.Ink();
        Bitmap band = Bitmap.createBitmap(width, 128, Bitmap.Config.ARGB_8888);
        int[] line = new int[width];
        Matrix matrix = new Matrix();
        try {
            for (int y = 0; y < height; y += 128) {
                matrix.setScale(scale, scale);
                matrix.postTranslate(0, -y);
                band.eraseColor(Color.WHITE);
                page.render(band, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_PRINT);
                for (int r = 0; r < Math.min(128, height - y); r++) {
                    band.getPixels(line, 0, width, 0, r, width, 1);
                    ink.row(line, y + r);
                }
            }
        } finally {
            band.recycle();
        }
        return ink.box(page.getWidth(), page.getHeight(), scale);
    }

    private static Raster render(PdfRenderer.Page page, boolean photo, PdfLayout.Tile part) {
        int rows = part.height();
        Raster output = new Raster(rows);
        Raster.Writer writer = new Raster.Writer(output, photo, photo ? 128 : 193);
        int[] line = new int[Raster.WIDTH];
        int band = Math.min(256, rows);
        Bitmap bmp = Bitmap.createBitmap(Raster.WIDTH, band, Bitmap.Config.ARGB_8888);
        try {
            Matrix transform = new Matrix();
            for (int y = 0; y < rows; y += band) {
                transform.setScale(part.scale(), part.scale());
                transform.postTranslate(part.x(), part.y() - y);
                bmp.eraseColor(Color.WHITE);
                page.render(bmp, null, transform, PdfRenderer.Page.RENDER_MODE_FOR_PRINT);
                for (int row = 0; row < Math.min(band, rows - y); row++) {
                    bmp.getPixels(line, 0, Raster.WIDTH, 0, row, Raster.WIDTH, 1);
                    writer.put(line);
                }
            }
        } finally {
            bmp.recycle();
        }
        return output;
    }

    static PaperBook.Page read(Context app, Uri uri, int index, boolean photo,
                               PdfLayout.Settings options, int part)
            throws IOException, InterruptedException {
        ArrayBlockingQueue<IBinder> connected = new ArrayBlockingQueue<>(1);
        ServiceConnection connection = new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName name, IBinder binder) {
                connected.offer(binder);
            }
            @Override public void onServiceDisconnected(ComponentName name) { }
        };
        if (!app.bindService(new Intent(app, PdfService.class), connection, Context.BIND_AUTO_CREATE)) {
            throw new IOException("PDF service unavailable");
        }
        Parcel request = Parcel.obtain(), response = Parcel.obtain();
        try (ParcelFileDescriptor file = app.getContentResolver().openFileDescriptor(uri, "r")) {
            if (file == null || file.getStatSize() < 0) {
                throw new PaperText.Problem("请先把 PDF 保存到手机，再选择本地文件");
            }
            IBinder binder = connected.poll(10, TimeUnit.SECONDS);
            if (binder == null) throw new IOException("PDF service timed out");
            request.writeInterfaceToken(TOKEN);
            request.writeFileDescriptor(file.getFileDescriptor());
            request.writeInt(index);
            request.writeBoolean(photo);
            request.writeBoolean(options.trim());
            request.writeInt(options.zoom());
            request.writeInt(options.cuts());
            request.writeInt(part);
            if (!binder.transact(PAGE, request, response, 0)) throw new IOException("PDF render failed");
            int count = response.readInt();
            if (count == -1) throw new PaperText.Problem("不支持加密 PDF，请先解除文档密码");
            if (count <= index) throw new PaperText.Problem("无法读取该 PDF 页面，请检查文件");
            int parts = response.readInt(), columns = response.readInt();
            if (parts < 1 || parts > 192 || columns < 1 || columns > 3 || parts % columns != 0) {
                throw new IOException("Invalid PDF geometry");
            }
            Raster raster = new Raster(response.readInt());
            response.readByteArray(raster.bits);
            return new PaperBook.Page(raster, count, parts, columns, null);
        } catch (RemoteException e) {
            throw new IOException(e);
        } finally {
            request.recycle();
            response.recycle();
            app.unbindService(connection);
        }
    }
}

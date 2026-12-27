package io.github.lbdslbds.p1pocket;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Installed only in the emulator's test APK. Exercise the real foreground service without a radio. */
public final class PrintProbe extends Instrumentation {
    private static final class FakeLink implements P1.Link {
        final CountDownLatch closed = new CountDownLatch(1);
        final int delay;
        int next;
        FakeLink(int delay) { this.delay = delay; }
        public void open() { }
        public void write(byte[] packet) { }
        public void pace(int rows) throws InterruptedException { Thread.sleep(delay); }
        public int readByte() {
            return switch (next++ % 10) { case 0 -> 2; case 9 -> 3; default -> 0; };
        }
        public void close() { closed.countDown(); }
    }

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    private static void check(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }

    private Notification waitFor(NotificationManager manager, boolean ongoing, String text) {
        long end = SystemClock.elapsedRealtime() + 10000;
        while (SystemClock.elapsedRealtime() < end) {
            for (StatusBarNotification posted : manager.getActiveNotifications()) {
                Notification n = posted.getNotification();
                String title = String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TITLE));
                if ((posted.getId() == PrintJobService.PROGRESS) != ongoing || !title.contains(text)) continue;
                if (ongoing && n.extras.getInt(Notification.EXTRA_PROGRESS) <= 0) continue;
                return n;
            }
            SystemClock.sleep(120);
        }
        throw new AssertionError("Missing notification " + text);
    }

    private static boolean black(Raster r, int x, int y) {
        return (r.bits[y * Raster.STRIDE + (x >> 3)] & (128 >>> (x & 7))) != 0;
    }

    /** Check actual printed dots, including a vertically merged cell and a paper break. */
    private static void checkWord(Context app) throws Exception {
        WordFlow doc = new WordFlow();
        List<Integer> columns = List.of(1, 1);
        for (int i = 0; i < 2; i++) {
            doc.body.newline();
            var left = new WordFlow.Cell(new WordFlow.Text(), 1, i == 1);
            var right = new WordFlow.Cell(new WordFlow.Text(), 1, false);
            doc.body.object(new WordFlow.Row(List.of(left, right), columns, false));
        }
        var layout = doc.layout(26);
        Raster grid = doc.render(app, null, layout, 0, layout.getHeight(), 1).raster();
        int merged = 0, ruled = 0, first = -1, last = -1;
        for (int y = 0; y < grid.height; y++) {
            if (black(grid, 48, y)) merged++;
            if (black(grid, 240, y)) ruled++;
            if (black(grid, 12, y)) {
                if (first < 0) first = y;
                last = y;
            }
        }
        check(merged == 2 && ruled == 3 && last > first, "Word cell rules");
        for (int y = first; y <= last; y++) check(black(grid, 12, y), "Word row gap");
        Raster page = doc.render(app, null, layout, layout.getLineTop(1), layout.getHeight(), 2).raster();
        int bars = 0;
        for (int y = 0; y < page.height; y++) if (black(page, 48, y)) bars++;
        check(bars == 2, "Word paper boundary");

        Raster picture = new Raster(2);
        picture.bits[0] = (byte) 128;
        picture.bits[Raster.STRIDE + 4] = 8;
        Bitmap mask = Renderer.preview(picture, 37);
        try {
            ByteBuffer bytes = ByteBuffer.allocate(mask.getByteCount());
            mask.copyPixelsToBuffer(bytes);
            check(mask.getWidth() == 37 && bytes.get(0) == -1 && bytes.get(1) == 0
                    && bytes.get(mask.getRowBytes() + 36) == -1, "Narrow picture stride");
        } finally {
            mask.recycle();
        }
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Context app = getTargetContext();
            Activity main = startActivitySync(new Intent(app, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            checkWord(app);
            NotificationManager manager = app.getSystemService(NotificationManager.class);
            Raster page = new Raster(1536);
            page.bits[0] = 1;
            FakeLink slow = new FakeLink(180);
            runOnMainSync(() -> check(PrintJobService.start(main, slow, 2, i -> page), "start"));
            Notification n = waitFor(manager, true, "%");
            int current = n.extras.getInt(Notification.EXTRA_PROGRESS);
            check(current > 0 && current < 100, "progress");
            check(n.extras.getCharSequence(Notification.EXTRA_TITLE).toString().contains(current + "%"), "title");
            check(n.extras.getInt(Notification.EXTRA_PROGRESS_MAX) == 100, "range");
            check((n.flags & Notification.FLAG_ONGOING_EVENT) != 0, "ongoing");
            check(n.actions != null && n.actions.length == 1, "cancel");
            SystemClock.sleep(1050);
            int later = waitFor(manager, true, "%").extras.getInt(Notification.EXTRA_PROGRESS);
            check(later > current, "percentage advanced");
            n.actions[0].actionIntent.send();
            check(slow.closed.await(6, TimeUnit.SECONDS), "cancel link");
            waitFor(manager, false, "已取消");
            SystemClock.sleep(500);
            FakeLink fast = new FakeLink(40);
            runOnMainSync(() -> check(PrintJobService.start(main, fast, 1, i -> page), "restart"));
            check(fast.closed.await(10, TimeUnit.SECONDS), "finish link");
            waitFor(manager, false, "100%");
            for (StatusBarNotification s : manager.getActiveNotifications()) {
                check(s.getId() != PrintJobService.PROGRESS, "stale ongoing");
            }
            result.putString("stream", "Word grid and picture tests passed\nP1 progress test passed (" + current + "% -> " + later
                    + "%, cancelled, then completed 100%)\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable error) {
            result.putString("stream", android.util.Log.getStackTraceString(error));
            finish(Activity.RESULT_CANCELED, result);
        }
    }
}

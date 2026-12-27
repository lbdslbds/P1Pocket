package io.github.lbdslbds.p1pocket;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;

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

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Context app = getTargetContext();
            Activity main = startActivitySync(new Intent(app, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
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
            result.putString("stream", "P1 progress test passed (" + current + "% -> " + later
                    + "%, cancelled, then completed 100%)\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable error) {
            result.putString("stream", android.util.Log.getStackTraceString(error));
            finish(Activity.RESULT_CANCELED, result);
        }
    }
}

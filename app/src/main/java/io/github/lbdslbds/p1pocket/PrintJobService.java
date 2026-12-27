package io.github.lbdslbds.p1pocket;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import java.io.IOException;
import java.lang.ref.WeakReference;

/** One foreground Bluetooth job. No raster or document content travels in an Intent. */
public final class PrintJobService extends Service {
    private static final String CHANNEL = "printer_progress";
    static final int PROGRESS = 101;
    private static final int RESULT = 102;
    private static Job current;
    private static WeakReference<Listener> observer = new WeakReference<>(null);

    interface Listener {
        void printing(String message, boolean stopping);
        void finished(String message, boolean error, boolean cancelled);
    }

    private static final class Job {
        final P1.Link link;
        final P1.Parts pages;
        final int count;
        final long token = SystemClock.elapsedRealtimeNanos();
        String message = "正在连接喵喵机 · 0%";
        Thread thread;
        volatile boolean cancelling;
        boolean dismissed;

        Job(P1.Link link, P1.Parts pages, int count) {
            this.link = link;
            this.pages = pages;
            this.count = count;
        }
        void update() {
            Listener listener = observer.get();
            if (listener != null) listener.printing(message, cancelling);
        }
    }

    // All state changes except the physical transfer run on the main thread.
    static boolean busy() { return current != null; }
    static void observe(Listener listener) {
        observer = new WeakReference<>(listener);
        if (busy()) current.update();
    }
    static void detach(Listener listener) {
        if (observer.get() == listener) observer.clear();
    }

    static boolean start(Context context, P1.Link link, int pages, P1.Source source) {
        return startParts(context, link, pages, (i, j) -> new P1.Piece(source.page(i), 1));
    }

    static boolean startParts(Context context, P1.Link link, int pages, P1.Parts source) {
        if (busy() || pages <= 0) return false;
        Job job = new Job(link, source, pages);
        current = job;
        try {
            context.startForegroundService(new Intent(context, PrintJobService.class)
                    .setAction("print").putExtra("token", job.token));
            job.update();
            return true;
        } catch (RuntimeException unavailable) {
            current = null;
            link.close();
            return false;
        }
    }

    static void cancel() {
        Job job = current;
        if (job == null || job.cancelling) return;
        job.cancelling = true;
        job.message = "正在停止发送…";
        job.update();
        if (job.thread != null) {
            job.thread.interrupt();
            new Thread(job.link::close, "P1-stop").start();
        }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private NotificationManager manager;
    private long lastUpdate;
    private Job owned;

    @Override public void onCreate() {
        super.onCreate();
        manager = getSystemService(NotificationManager.class);
        NotificationChannel channel = new NotificationChannel(CHANNEL, "打印进度",
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("显示 P1 蓝牙发送百分比、取消按钮和发送结果");
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        Job job = current;
        if (job == null) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (intent == null || intent.getLongExtra("token", 0) != job.token) return START_NOT_STICKY;
        if ("cancel".equals(intent.getAction())) {
            cancel();
        } else if ("dismiss".equals(intent.getAction())) {
            job.dismissed = true;
        } else if (job.thread == null) {
            owned = job;
            try {
                manager.cancel(RESULT);
                startForeground(PROGRESS, progress(job, 0), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
                job.thread = new Thread(() -> send(job), "P1-print");
                job.thread.start();
            } catch (RuntimeException unavailable) {
                job.link.close();
                finish(job, false);
            }
        }
        return START_NOT_STICKY;
    }

    private void send(Job job) {
        boolean success = false;
        try (P1.Link link = job.link) {
            if (!job.cancelling) {
                P1.parts(link, job.count, job.pages, (index, part, total, percent) -> {
                    if (!job.cancelling) main.post(() -> update(job, index, part, total, percent));
                });
                success = true;
            }
        } catch (IOException | RuntimeException | InterruptedException failed) {
            // Retrying a partially accepted page can duplicate output.
        }
        boolean sent = success;
        main.post(() -> finish(job, sent));
    }

    private void update(Job job, int index, int part, int parts, int percent) {
        if (job != current || job.cancelling) return;
        int total = (int) ((100L * index + (100L * part + percent) / parts) / job.count);
        String prefix = job.count > 1 ? "第 " + (index + 1) + " / " + job.count + " 页 · " : "";
        if (parts > 1) prefix += "第 " + (part + 1) + " / " + parts + " 段 · ";
        job.message = prefix + (percent == 100 ? "正在送纸 " : "正在发送 ") + total + "%";
        job.update();
        long now = SystemClock.elapsedRealtime();
        if (total == 100 || now - lastUpdate >= 350) {
            lastUpdate = now;
            if (!job.dismissed) post(PROGRESS, progress(job, total));
        }
    }

    private void post(int id, Notification message) {
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            try { manager.notify(id, message); } catch (SecurityException revoked) { /* user choice */ }
        }
    }

    private void finish(Job job, boolean sent) {
        if (current != job || owned != job) return;
        current = null;
        owned = null;
        boolean cancelled = job.cancelling;
        String message = cancelled ? "已取消，已送出的部分仍可能打印" : sent
                ? "已发送 100%，请查看喵喵机出纸情况"
                : "发送中断，请检查蓝牙和文档。重试前请先查看已出纸的内容。";
        stopForeground(STOP_FOREGROUND_REMOVE);
        if (!job.dismissed) {
            post(RESULT, base().setContentTitle(cancelled ? "已取消打印" : sent ? "P1 数据已发送 · 100%" : "打印中断")
                    .setContentText(message).setAutoCancel(true).setTimeoutAfter(sent ? 5000 : 15000).build());
        }
        Listener listener = observer.get();
        if (listener != null) listener.finished(message, !sent && !cancelled, cancelled);
        stopSelf();
    }

    private Notification.Builder base() {
        Intent show = new Intent(this, MainActivity.class)
                .setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_print).setOnlyAlertOnce(true).setShowWhen(false)
                .setColor(getColor(R.color.accent)).setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(PendingIntent.getActivity(this, 0, show, PendingIntent.FLAG_IMMUTABLE));
    }

    private PendingIntent command(Job job, String action) {
        Intent intent = new Intent(this, PrintJobService.class).setAction(action).putExtra("token", job.token);
        return PendingIntent.getService(this, (int) job.token, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private Notification progress(Job job, int percent) {
        // Public EXTRA_REQUEST_PROMOTED_ONGOING key (36.1); Android 16.0 ignores unsupported extras.
        Bundle extra = new Bundle();
        extra.putBoolean("android.requestPromotedOngoing", true);
        return base().setContentTitle("P1 打印 · " + percent + "%").setContentText(job.message)
                .setShortCriticalText(percent + "%").setCategory(Notification.CATEGORY_PROGRESS)
                .setOngoing(true).addExtras(extra)
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                .setStyle(new Notification.ProgressStyle()
                        .addProgressSegment(new Notification.ProgressStyle.Segment(100)
                                .setColor(getColor(R.color.accent))).setProgress(percent))
                .addAction(new Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_stop),
                        "取消打印", command(job, "cancel")).build())
                .setDeleteIntent(command(job, "dismiss")).build();
    }

    @Override public void onDestroy() {
        if (owned != null && current == owned) {
            cancel();
            current = null;
            owned = null;
            Listener listener = observer.get();
            if (listener != null) listener.finished("打印服务已停止", true, false);
        }
        super.onDestroy();
    }
}

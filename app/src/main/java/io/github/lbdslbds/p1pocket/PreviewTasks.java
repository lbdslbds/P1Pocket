package io.github.lbdslbds.p1pocket;

import java.util.concurrent.Future;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** UI-thread coordinator. A running print or file import must not be cancelled with its preview. */
final class PreviewTasks {
    private final ScheduledThreadPoolExecutor worker = new ScheduledThreadPoolExecutor(1);
    private Future<?> pending;
    private int ticket;
    private boolean hidden, retry;

    PreviewTasks() {
        worker.setRemoveOnCancelPolicy(true);
        worker.setKeepAliveTime(2, TimeUnit.SECONDS);
        worker.allowCoreThreadTimeOut(true);
    }

    int next() {
        if (pending != null) pending.cancel(true);
        pending = null;
        retry = false;
        return ++ticket;
    }

    boolean accepts(int id) { return id == ticket; }

    boolean complete(int id) {
        if (!accepts(id)) return false;
        pending = null;
        return true;
    }

    void load(Runnable action) { worker.execute(action); }

    void post(Runnable action) {
        if (hidden) retry = true;
        else pending = worker.schedule(action, 140, TimeUnit.MILLISECONDS);
    }

    void pause(ReceiptView view, PaperBook book) {
        hidden = true;
        if (pending != null) {
            next();
            retry = true;
        }
        trim(view, book);
    }

    void trim(ReceiptView view, PaperBook book) {
        if (!hidden) return;
        view.trim();
        if (book != null) book.trim();
    }

    boolean resume() {
        hidden = false;
        boolean rebuild = retry;
        retry = false;
        return rebuild;
    }

    void close() {
        next();
        worker.shutdownNow();
    }
}

package app.hiro.copysms;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Retain broadcast delivery until the exact WorkManager serial queue has passed the enqueue. */
public final class WorkCommit {
    private WorkCommit() {}
    private static final long LIMIT_MS = 6000;
    private static final ThreadLocal<ColdDispatch> cold = new ThreadLocal<>();
    private static final class ColdDispatch { Executor queue; }

    // The original R8 build erased the returned Operation. Its z() method schedules the Room
    // transaction on c6.w.h.a before returning. The patch checks this chain against the APK.
    public static void enqueue(BroadcastReceiver receiver, b6.l0 manager, b6.d0 work) {
        manager.z(work);
        if (Build.VERSION.SDK_INT < 37) return;
        ColdDispatch replay = cold.get();
        if (replay != null) {
            replay.queue = ((c6.w) manager).h.a;
            return;
        }
        holdWarm(receiver, (c6.w) manager);
    }

    public static void holdBoot(BroadcastReceiver receiver, Context context) {
        if (Build.VERSION.SDK_INT >= 37) holdWarm(receiver, c6.w.Y(context));
    }

    private static void holdWarm(BroadcastReceiver receiver, c6.w manager) {
        BroadcastReceiver.PendingResult pending = receiver.goAsync();
        if (pending == null) return;
        // Warm deliveries run on the main looper. Queueing after its current frame also covers
        // subsequent origin groups in the same SMS broadcast, even on an idle database.
        Release release = new Release(pending);
        try {
            release.timeout = Timeout.executor.schedule(release, LIMIT_MS, TimeUnit.MILLISECONDS);
            Executor queue = manager.h.a;
            if (!new Handler(Looper.getMainLooper()).post(() -> after(queue, release))) release.run();
        } catch (RuntimeException unavailable) {
            release.run();
        }
    }

    static void replay(BroadcastReceiver receiver, Context context, Intent intent, Runnable finish) {
        ColdDispatch dispatch = new ColdDispatch();
        cold.set(dispatch);
        try {
            receiver.onReceive(context,intent);
        } finally {
            cold.remove();
            after(dispatch.queue, finish);
        }
    }

    private static void after(Executor commitQueue, Runnable finish) {
        if (commitQueue != null) {
            try {
                commitQueue.execute(finish);
                return;
            } catch (RuntimeException rejected) {
                // The app is shutting down. Release the system broadcast.
            }
        }
        finish.run();
    }

    private static final class Timeout {
        static final ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, task -> {
            Thread thread = new Thread(task, "Copy SMS enqueue deadline");
            thread.setDaemon(true);
            return thread;
        });
        static {
            executor.setRemoveOnCancelPolicy(true);
            executor.setKeepAliveTime(10, TimeUnit.SECONDS);
            executor.allowCoreThreadTimeOut(true);
        }
    }

    private static final class Release implements Runnable {
        private BroadcastReceiver.PendingResult pending;
        volatile ScheduledFuture<?> timeout;
        Release(BroadcastReceiver.PendingResult value) { pending=value; }
        @Override public synchronized void run() {
            if (pending == null) return;
            BroadcastReceiver.PendingResult saved = pending;
            pending = null;
            if (timeout != null) timeout.cancel(false);
            saved.finish();
        }
    }
}

package app.hiro.copysms;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Telephony;
import android.util.Log;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Hand cold deliveries to the initialized stock receiver without blocking Android's main thread. */
public final class ColdSms {
    private static final int START_WINDOW_MS = 6000;
    private static final int FINISH_WINDOW_MS = 8000;

    private static final ThreadLocal<Job> replaying = new ThreadLocal<>();
    private ColdSms() {}

    // The receiver can create one detection per originating address, at most one per PDU.
    // Keep the order range on this delivery, even if a warm callback overtakes it.
    private static int slots(Intent intent) {
        Bundle extras = intent.getExtras();
        Object parts = extras == null ? null : extras.get("pdus");
        return parts instanceof Object[] ? Math.max(1, ((Object[]) parts).length) : 1;
    }

    static long nextReservedOrder() {
        Job job = replaying.get();
        return job != null && job.nextOrder < job.limit ? job.nextOrder++ : 0L;
    }

    public static boolean defer(BroadcastReceiver receiver, Context context, Intent intent, CountDownLatch ready) {
        if (Build.VERSION.SDK_INT < 37) return false;
        if (intent == null || !Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(intent.getAction())) return true;
        if (ready.getCount() == 0) return false;
        Context app = context.getApplicationContext();
        if (app == null) return true;
        BroadcastReceiver.PendingResult result = receiver.goAsync();
        if (result == null) return true;
        Job job = new Job(receiver, app, intent, ready, result);
        try {
            int count = slots(intent);
            job.nextOrder = CopyOrder.reserve(app, count);
            job.limit = job.nextOrder + count;
            job.expiry = Pools.deadlines.schedule(job::finish, FINISH_WINDOW_MS, TimeUnit.MILLISECONDS);
            Pools.callbacks.execute(job);
        } catch (RuntimeException rejected) {
            job.finish();
        }
        return true;
    }

    private static final class Pools {
        // Serialize cold replays of simultaneous SMS. The deadline executor cannot
        // be delayed by a slow app callback or an uninitialized settings store.
        static final ThreadPoolExecutor callbacks = new ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS,
                new LinkedBlockingQueue<Runnable>(), r -> new Thread(r, "Copy SMS cold delivery"));
        static final ScheduledThreadPoolExecutor deadlines = new ScheduledThreadPoolExecutor(1,
                r -> new Thread(r, "Copy SMS broadcast deadline"));
        static {
            callbacks.allowCoreThreadTimeOut(true);
            deadlines.setRemoveOnCancelPolicy(true);
            deadlines.setKeepAliveTime(10, TimeUnit.SECONDS);
            deadlines.allowCoreThreadTimeOut(true);
        }
    }

    private static final class Job implements Runnable {
        private BroadcastReceiver receiver;
        private Context context;
        private Intent intent;
        private CountDownLatch ready;
        long nextOrder, limit;
        private BroadcastReceiver.PendingResult pending;
        private final long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(START_WINDOW_MS);
        volatile ScheduledFuture<?> expiry;

        Job(BroadcastReceiver r, Context c, Intent i, CountDownLatch gate, BroadcastReceiver.PendingResult p) {
            receiver=r; context=c; intent=i; ready=gate; pending=p;
        }

        @Override public void run() {
            boolean replayStarted = false;
            try {
                CountDownLatch gate;
                synchronized (this) { gate = ready; }
                long remaining = deadline - System.nanoTime();
                if (gate == null || remaining <= 0 || !gate.await(remaining, TimeUnit.NANOSECONDS)) return;
                BroadcastReceiver r;
                Context c;
                Intent i;
                synchronized (this) {
                    if (pending == null || deadline - System.nanoTime() <= 0) return;
                    r = receiver; c = context; i = intent;
                }
                if (!ListenerLifecycle.smsAllowed(c)) return;
                int state = c.getPackageManager().getComponentEnabledSetting(new ComponentName(c, r.getClass()));
                if (state != PackageManager.COMPONENT_ENABLED_STATE_DEFAULT &&
                        state != PackageManager.COMPONENT_ENABLED_STATE_ENABLED) return;
                if (deadline - System.nanoTime() <= 0) return;
                // Re-entry takes the ready path. Stock mode/ignore checks still run.
                replayStarted = true;
                replaying.set(this);
                try {
                    WorkCommit.replay(r, c, i, this::finish);
                } finally {
                    replaying.remove();
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (RuntimeException failed) {
                Log.w("OtpHelper", "Cold SMS processing was unavailable");
            } finally {
                if (!replayStarted) finish();
            }
        }

        void finish() {
            BroadcastReceiver.PendingResult result;
            synchronized (this) {
                result = pending;
                if (result == null) return;
                pending = null; receiver = null; context = null; intent = null; ready = null;
            }
            ScheduledFuture<?> timer = expiry;
            if (timer != null) timer.cancel(false);
            Pools.callbacks.remove(this);
            result.finish();
        }
    }
}

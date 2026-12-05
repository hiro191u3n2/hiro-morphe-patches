import android.content.BroadcastReceiver;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.util.Collections;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import jp.co.yahoo.android.weather.feature.widget.impl.live.LiveWorker;

/** Schedules only the currently placed live-weather widgets, through Yahoo's own LiveWorker. */
public final class HiroLiveRefreshWork {
    private static final String NAME = "hiro.live-weather.interactive.update";
    static final String SCHEDULED = "hiro.live.scheduled";
    private static final String TAG = "HiroLiveWeather";
    private static w46 awaitingCommit;
    private HiroLiveRefreshWork() {}

    public static boolean enqueue(Context context, int[] ids, boolean replace, Runnable persisted, Runnable failure) {
        if (ids == null || ids.length == 0) return false;
        try {
            w42 data = new w42((byte) 0);
            data.c("KEY_APP_WIDGET_IDS", ids);
            data.c(SCHEDULED, Boolean.TRUE);
            ma6 builder = new py7(LiveWorker.class);
            builder.f(data.a());
            // Match Yahoo's own WidgetUpdateWorker network constraint (CONNECTED).
            // WorkManager can defer an offline update until either Wi-Fi or mobile data returns.
            a9d spec = (a9d) builder.b;
            spec.j = new wr1(new cl7(null), il7.b, false, false, false, false,
                    -1L, -1L, Collections.emptySet());
            // Only expedite this due, zero-delay request when the embedded WorkManager
            // will reschedule it as regular work if its expedited quota is exhausted.
            spec.q = spec.r == c18.a;
            e08 operation = l8d.f(context).e(NAME, replace ? v93.a : v93.b, (qy7) builder.b());
            w46 completion = (w46) operation.a;
            awaitingCommit = completion;
            completion.a(() -> {
                if (awaitingCommit == completion) awaitingCommit = null;
                try {
                    ((java.util.concurrent.Future<?>) completion).get(); // Only called after completion.
                    persisted.run();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    failure.run();
                } catch (ExecutionException | CancellationException ex) {
                    Log.w(TAG, "WorkManager could not persist the live update", ex);
                    failure.run();
                }
            }, context.getMainExecutor());
            return true;
        } catch (RuntimeException ex) {
            Log.w(TAG, "Unable to enqueue live weather refresh", ex);
            return false;
        }
    }

    /** All calls and completion notifications here run on the main thread. */
    static void holdForCommit(BroadcastReceiver receiver, Context context) {
        w46 commit = awaitingCommit;
        if (receiver == null || commit == null || ((java.util.concurrent.Future<?>) commit).isDone()) return;
        BroadcastReceiver.PendingResult result = receiver.goAsync();
        if (result == null) return;
        Handler main = new Handler(Looper.getMainLooper());
        CommitLease finish = new CommitLease(main, result);
        // Do not keep a broadcast open for network availability, the worker itself or a
        // stalled WorkManager. The provisional deadline covers a lost database write.
        main.postDelayed(finish, 6000L);
        try {
            commit.a(finish, context.getMainExecutor());
        } catch (RuntimeException unavailable) {
            finish.run();
        }
    }

    private static final class CommitLease implements Runnable {
        private final Handler main;
        private BroadcastReceiver.PendingResult pending;

        CommitLease(Handler main, BroadcastReceiver.PendingResult pending) {
            this.main = main;
            this.pending = pending;
        }

        @Override public void run() {
            if (pending == null) return;
            BroadcastReceiver.PendingResult result = pending;
            pending = null;
            main.removeCallbacks(this);
            result.finish();
        }
    }

    public static void started(Context context, x42 data) {
        if (data.a(SCHEDULED)) HiroLiveSchedule.workerStarted(context);
    }

    public static void cancel(Context context) {
        HiroLiveObservationRetry.cancel(context);
        try {
            l8d.f(context).b(NAME); // Cancel this named request only, including a pending network wait.
        } catch (RuntimeException ex) {
            Log.w(TAG, "Unable to cancel live weather refresh", ex);
        }
    }
}

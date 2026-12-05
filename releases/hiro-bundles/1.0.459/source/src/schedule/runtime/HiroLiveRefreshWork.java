import android.content.Context;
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
    private HiroLiveRefreshWork() {}

    public static boolean enqueue(Context context, int[] ids, boolean replace, Runnable failure) {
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
            completion.a(() -> {
                try {
                    ((java.util.concurrent.Future<?>) completion).get(); // Only called after completion.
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

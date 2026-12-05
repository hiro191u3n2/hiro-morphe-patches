import android.content.Context;
import android.util.Log;
import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import jp.co.yahoo.android.weather.feature.widget.impl.live.LiveWorker;

/** One follow-up for explicit observation failures in a scheduled LiveWorker batch. */
public final class HiroLiveObservationRetry {
    private static final String NAME = "hiro.live-weather.observation.retry";
    private static final String TAG = "HiroLiveWeather";
    private static WeakReference<cu1> worker = new WeakReference<>(null);
    private static final LinkedHashSet<Integer> failed = new LinkedHashSet<>();
    private static Context app;

    private HiroLiveObservationRetry() {}

    public static synchronized void begin(Context context, x42 data, cu1 frame) {
        // A manual, local-redraw or follow-up worker cannot open a retry cycle.
        if (!data.a(HiroLiveRefreshWork.SCHEDULED)) return;
        cancel(context);
        if (!HiroLiveSchedule.interactive(context)) return;
        app = context.getApplicationContext();
        worker = new WeakReference<>(frame);
    }

    public static synchronized void observe(Object result, ny id, cu1 frame) {
        if (!(result instanceof yx9) || ((yx9) result).a instanceof CancellationException) return;
        cu1 current = worker.get();
        if (current == null) return;
        // Yahoo's per-widget update frame is nested inside its draw, batch and worker frames.
        // Identity distinguishes manual/obsolete work even when the same widget is refreshed.
        au1 ancestor = frame;
        for (int depth = 0; depth < 3 && ancestor instanceof sm0; depth++) {
            ancestor = ((sm0) ancestor).getCompletion();
            if (ancestor == current) {
                failed.add(id.a());
                return;
            }
        }
    }

    public static synchronized void finish(cu1 frame) {
        if (frame != worker.get() || app == null) return;
        worker.clear();
        Context context = app;
        app = null;
        if (failed.isEmpty()) return;
        int[] ids = new int[failed.size()];
        int index = 0;
        for (int id : failed) ids[index++] = id;
        failed.clear();
        if (!HiroLiveSchedule.interactive(context)) return;
        try {
            w42 data = new w42((byte) 0);
            data.c("KEY_APP_WIDGET_IDS", ids);
            ma6 builder = new py7(LiveWorker.class);
            builder.f(data.a());
            // The stock AMeDAS memory-cache window is one minute.
            builder.e(75, TimeUnit.SECONDS);
            ((a9d) builder.b).j = new wr1(new cl7(null), il7.b, false, false, false, false,
                    -1L, -1L, Collections.emptySet());
            l8d.f(context).e(NAME, v93.a, (qy7) builder.b());
        } catch (RuntimeException unavailable) {
            Log.w(TAG, "Unable to schedule observation retry", unavailable);
        }
    }

    static synchronized void cancel(Context context) {
        worker.clear();
        failed.clear();
        app = null;
        try {
            l8d.f(context).b(NAME);
        } catch (RuntimeException unavailable) {
            Log.w(TAG, "Unable to cancel observation retry", unavailable);
        }
    }
}

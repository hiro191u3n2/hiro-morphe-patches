import android.content.Context;
import android.util.Log;
import java.util.Collections;
import jp.co.yahoo.android.weather.feature.widget.impl.live.LiveWorker;

/** Schedules only the currently placed live-weather widgets, through Yahoo's own LiveWorker. */
public final class HiroLiveRefreshWork {
    private static final String NAME = "hiro.live-weather.interactive.update";
    private static final String TAG = "HiroLiveWeather";
    private HiroLiveRefreshWork() {}

    public static boolean enqueue(Context context, int[] ids) {
        if (ids == null || ids.length == 0) return false;
        try {
            w42 data = new w42((byte) 0);
            data.c("KEY_APP_WIDGET_IDS", ids);
            ma6 builder = new py7(LiveWorker.class);
            builder.f(data.a());
            // Match Yahoo's own WidgetUpdateWorker network constraint (CONNECTED).
            // WorkManager can defer an offline update until either Wi-Fi or mobile data returns.
            ((a9d) builder.b).j = new wr1(new cl7(null), il7.b, false, false, false, false,
                    -1L, -1L, Collections.emptySet());
            l8d.f(context).e(NAME, v93.b, (qy7) builder.b()); // ExistingWorkPolicy.KEEP
            return true;
        } catch (RuntimeException ex) {
            Log.w(TAG, "Unable to enqueue live weather refresh", ex);
            return false;
        }
    }

    public static void cancel(Context context) {
        try {
            l8d.f(context).b(NAME); // Cancel this named request only, including a pending network wait.
        } catch (RuntimeException ex) {
            Log.w(TAG, "Unable to cancel live weather refresh", ex);
        }
    }
}

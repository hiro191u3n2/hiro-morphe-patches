import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.util.Log;
import java.util.ArrayList;
import java.util.List;
import jp.co.yahoo.android.weather.feature.widget.impl.live.LiveWorker;

/** A local Glance invalidation can run while the independent network-constrained request waits. */
public final class HiroLiveOfflineDraw {
    private static final String NAME = "hiro.live-weather.offline.redraw";
    private static final String LOCAL = "hiro.live.redraw-only";
    private static final String RECEIVER = "jp.co.yahoo.android.weather.feature.widget.LiveWidgetReceiver";
    private static final String TAG = "HiroLiveWeather";

    private HiroLiveOfflineDraw() {}

    public static void enqueueIfNeeded(Context context, int[] ids, boolean replace) {
        if (ids == null || ids.length == 0 || !HiroLiveSchedule.interactive(context) || validated(context)) return;
        try {
            List<qy7> requests = new ArrayList<>(ids.length);
            for (int id : ids) {
                if (id <= 0) continue;
                w42 data = new w42((byte) 0);
                data.c("KEY_APP_WIDGET_IDS", new int[]{id});
                data.c(LOCAL, Boolean.TRUE);
                ma6 builder = new py7(LiveWorker.class);
                builder.f(data.a());
                requests.add((qy7) builder.b());
            }
            if (!requests.isEmpty()) {
                // Independent parallel requests use each stock worker's own suspension and
                // cancellation lifecycle. A normal tick keeps an unfinished batch, including
                // quota-delayed work; a new widget set or observed wake can replace it.
                new a8d(l8d.f(context), NAME, replace ? v93.a : v93.b, requests, null).a();
            }
        } catch (RuntimeException ex) {
            Log.w(TAG, "Unable to enqueue local live widget redraw", ex);
        }
    }

    public static void cancel(Context context) {
        try {
            l8d.f(context).b(NAME);
        } catch (RuntimeException ex) {
            Log.w(TAG, "Unable to cancel local live widget redraw", ex);
        }
    }

    public static Object dispatch(q66 updater, int[] ids, cu1 continuation, x42 data) {
        if (!data.a(LOCAL)) {
            HiroWidgetStatus.started(updater.a, ids);
            return updater.c(ids, continuation);
        }
        // A marked request never enters the native multi-ID loader: it would fetch weather
        // and resolve GPS. Its native continuation returns through LiveWorker's success path.
        if (ids == null || ids.length != 1 || ids[0] <= 0 || !HiroLiveSchedule.interactive(updater.a)
                || validated(updater.a) || !placed(updater.a, ids[0])) return b3c.a;
        return hu1.n(updater.e, updater.a, new ny(ids[0]), continuation);
    }

    private static boolean validated(Context context) {
        try {
            ConnectivityManager networks = context.getSystemService(ConnectivityManager.class);
            Network active = networks == null ? null : networks.getActiveNetwork();
            NetworkCapabilities caps = active == null ? null : networks.getNetworkCapabilities(active);
            return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private static boolean placed(Context context, int wanted) {
        try {
            AppWidgetManager widgets = AppWidgetManager.getInstance(context);
            int[] active = widgets.getAppWidgetIds(new ComponentName(context.getPackageName(), RECEIVER));
            for (int id : active) if (id == wanted) return true;
        } catch (RuntimeException unavailable) {
            Log.w(TAG, "Unable to check local live widget membership", unavailable);
        }
        return false;
    }
}

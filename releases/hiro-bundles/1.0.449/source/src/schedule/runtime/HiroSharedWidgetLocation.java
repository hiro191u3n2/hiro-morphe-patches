import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;

/** Preserve Yahoo's shared location preparation when other installed widgets also use it. */
public final class HiroSharedWidgetLocation {
    private static final String PACKAGE = "jp.co.yahoo.android.weather.feature.widget.";
    private static final String[] OTHER_PROVIDERS = {
        "ForecastWidgetReceiver", "RadarWidgetReceiver", "GraphWidgetReceiver", "WeugcWidgetReceiver"
    };

    private HiroSharedWidgetLocation() {}

    /** Replace only the shared worker's live batch. The same deadline drives all live work. */
    public static Object periodicLive(Context context) {
        HiroLiveSchedule.initialize(context);
        return Boolean.TRUE;
    }

    public static boolean needed(Context context) {
        if (others(context)) return true;
        if (!HiroLiveSchedule.interactive(context)) {
            HiroLiveArea.skipped(context);
            return false;
        }
        return !HiroLiveArea.catchupRecent(context);
    }

    static boolean others(Context context) {
        android.content.SharedPreferences prefs = HiroLiveSchedule.preferences(context);
        boolean others;
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            if (manager == null) throw new IllegalStateException("widget service unavailable");
            others = false;
            for (String receiver : OTHER_PROVIDERS) {
                int[] ids = manager.getAppWidgetIds(new ComponentName(context, PACKAGE + receiver));
                if (ids == null) throw new IllegalStateException("widget membership unavailable");
                if (ids.length > 0) { others = true; break; }
            }
            if (!prefs.contains("otherLocationProviders") ||
                    prefs.getBoolean("otherLocationProviders", false) != others)
                prefs.edit().putBoolean("otherLocationProviders", others).apply();
        } catch (RuntimeException unavailable) {
            // Reuse a confirmed sibling inventory. On first discovery preserve the stock decision.
            others = prefs.getBoolean("otherLocationProviders", true);
        }
        return others;
    }
}

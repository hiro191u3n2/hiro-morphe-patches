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
        if (HiroLiveSchedule.interactive(context)) return true;
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (manager == null) return false;
        for (String receiver : OTHER_PROVIDERS) {
            if (manager.getAppWidgetIds(new ComponentName(context, PACKAGE + receiver)).length > 0) return true;
        }
        return false;
    }
}

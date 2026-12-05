import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.widget.RemoteViews;

/** Record Yahoo's observation timestamp and Glance's successful RemoteViews submission. */
public final class HiroWidgetDelivery {
    public static void response(Context context, Object result, ny widget) {
        try {
            long observed = HiroLiveObservationRetry.observationTime(result);
            long now = System.currentTimeMillis();
            String state = result instanceof yx9 ? "取得エラー" : observed <= 0 ? "観測値なし"
                    : observed > now ? "未来の観測時刻"
                    : observed < now - now % 600_000 ? "前の10分枠以前の観測値" : "最新の10分枠の観測値";
            HiroWidgetStatus.observed(context, widget.a(), observed, state);
        } catch (RuntimeException unavailable) {
            android.util.Log.w("HiroLiveWeather", "Unable to record observation status", unavailable);
        }
    }

    public static void send(AppWidgetManager manager, int id, RemoteViews views, Context context, xy session) {
        manager.updateAppWidget(id, views);
        if (session.e instanceof t66) HiroWidgetStatus.sent(context, id);
    }
}

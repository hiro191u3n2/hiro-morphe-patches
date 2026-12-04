package app.hiro.clocknext;

import android.app.PendingIntent;
import android.content.Context;
import android.content.res.Resources;
import android.widget.RemoteViews;
import android.view.View;
import java.util.Locale;

public final class AlarmCard {
    private AlarmCard() {}

    public static RemoteViews display(Context context, int hour, int minute, boolean enabled,
                                     PendingIntent edit, PendingIntent toggle) {
        return display(context, hour, minute, enabled, 0, edit, toggle);
    }

    public static RemoteViews display(Context context, int hour, int minute, boolean enabled, long due,
                                     PendingIntent edit, PendingIntent toggle) {
        return withMinutes(context, hour, minute, enabled, true, minutesLeft(enabled, due, System.currentTimeMillis()), edit, toggle);
    }

    static RemoteViews withMinutes(Context context, int hour, int minute, boolean enabled, boolean vibrate, long minutes,
                                   PendingIntent edit, PendingIntent toggle) {
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
            throw new IllegalArgumentException("アラーム時刻が範囲外です");
        }
        Resources res = context.getResources();
        String pkg = context.getPackageName();
        RemoteViews views = new RemoteViews(pkg, id(res, pkg, "layout", "widget_voice_card"));
        int card = id(res, pkg, "id", "hiro_alarm_card");
        int time = id(res, pkg, "id", "hiro_alarm_time");
        int vibration = id(res, pkg, "id", "hiro_vibration_icon");
        int button = id(res, pkg, "id", "hiro_alarm_toggle");
        String label = res.getString(id(res, pkg, "string", enabled ? "hiro_clock_on" : "hiro_clock_off"));
        String timeText=String.format(Locale.ROOT, "%02d:%02d", hour, minute);
        views.setTextViewText(time, timeText);
        views.setTextColor(time, enabled ? 0xffffffff : 0xffd1d3d5);
        setRemaining(context, views, minutes, timeText);
        views.setImageViewResource(vibration, id(res, pkg, "drawable", vibrate ? "widget_vibration_on" : "widget_vibration_off"));
        views.setImageViewResource(id(res, pkg, "id", "hiro_alarm_thumb"),
                id(res, pkg, "drawable", enabled ? "hiro_switch_on" : "hiro_switch_off"));
        String vibrationLabel = res.getString(id(res, pkg, "string", vibrate ? "hiro_clock_on" : "hiro_clock_off"));
        views.setContentDescription(button, res.getString(id(res, pkg, "string", "hiro_alarm_widget_status"), label, vibrationLabel));
        views.setOnClickPendingIntent(card, edit);
        views.setOnClickPendingIntent(button, toggle);
        return views;
    }

    static long minutesLeft(boolean enabled, long due, long now) {
        return enabled && due > now ? 1 + (due - now - 1) / 60000 : 0;
    }

    static void setRemaining(Context context, RemoteViews views, long minutes, String timeText) {
        Resources res = context.getResources();
        String pkg = context.getPackageName();
        int counter = id(res, pkg, "id", "hiro_alarm_remaining");
        // Stop the previous version's ticking Chronometer even when a launcher reuses its views.
        views.setBoolean(counter, "setStarted", false);
        String text = "";
        if (minutes > 0) {
            long hours = minutes / 60, rest = minutes % 60;
            String duration = hours == 0 ? minutes + "分" :
                hours + "時間" + (rest == 0 ? "" : rest + "分");
            text = res.getString(id(res, pkg, "string", "hiro_clock_remaining_format"), duration);
        }
        String spokenTime=minutes>0?timeText+"、"+text:timeText;
        views.setContentDescription(id(res,pkg,"id","hiro_alarm_card"),
                res.getString(id(res,pkg,"string","hiro_widget_edit_time"),spokenTime));
        views.setTextViewText(counter, text);
        views.setViewVisibility(counter, minutes > 0 ? View.VISIBLE : View.GONE);
    }

    private static int id(Resources res, String pkg, String type, String name) {
        int id = res.getIdentifier(name, type, pkg);
        if (id == 0) throw new Resources.NotFoundException(name);
        return id;
    }
}

package app.hiro.clock;

import android.app.PendingIntent;
import android.content.Context;
import android.content.res.Resources;
import android.widget.RemoteViews;
import java.util.Locale;

public final class AlarmCard {
    private AlarmCard() {}

    public static RemoteViews display(Context context, int hour, int minute, boolean enabled,
                                     PendingIntent edit, PendingIntent toggle) {
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
            throw new IllegalArgumentException("アラーム時刻が範囲外です");
        }
        Resources res = context.getResources();
        String pkg = context.getPackageName();
        RemoteViews views = new RemoteViews(pkg, id(res, pkg, "layout", "hiro_alarm_widget"));
        int card = id(res, pkg, "id", "hiro_alarm_card");
        int time = id(res, pkg, "id", "hiro_alarm_time");
        int state = id(res, pkg, "id", "hiro_alarm_state");
        int button = id(res, pkg, "id", "hiro_alarm_toggle");
        String label = res.getString(id(res, pkg, "string", enabled ? "hiro_clock_on" : "hiro_clock_off"));
        views.setTextViewText(time, String.format(Locale.ROOT, "%02d:%02d", hour, minute));
        views.setTextColor(time, enabled ? 0xffffffff : 0xffd1d3d5);
        views.setTextViewText(state, label);
        views.setTextColor(state, enabled ? 0xff00d9b2 : 0xffc3c8d0);
        views.setImageViewResource(id(res, pkg, "id", "hiro_alarm_thumb"),
                id(res, pkg, "drawable", enabled ? "hiro_switch_on" : "hiro_switch_off"));
        views.setContentDescription(button, "アラーム " + label);
        views.setOnClickPendingIntent(card, edit);
        views.setOnClickPendingIntent(button, toggle);
        return views;
    }

    private static int id(Resources res, String pkg, String type, String name) {
        int id = res.getIdentifier(name, type, pkg);
        if (id == 0) throw new Resources.NotFoundException(name);
        return id;
    }
}

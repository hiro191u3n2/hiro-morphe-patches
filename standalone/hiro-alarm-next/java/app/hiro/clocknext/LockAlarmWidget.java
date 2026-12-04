package app.hiro.clocknext;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.widget.RemoteViews;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class LockAlarmWidget extends AppWidgetProvider {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        update(context, manager, ids);
    }

    static void refresh(Context context) {
        update(context, null, null);
    }

    private static void update(Context context, AppWidgetManager manager, int[] ids) {
        try {
            if (manager == null) manager = context.getSystemService(AppWidgetManager.class);
            if (manager == null) return;
            if (ids == null) ids = manager.getAppWidgetIds(new ComponentName(context, LockAlarmWidget.class));
            if (ids.length == 0) return;

            long now = System.currentTimeMillis();
            long next = Long.MAX_VALUE;
            boolean ringing = false, waiting = false;
            for (Alarm alarm : Timetable.all(context)) {
                if (!alarm.enabled || Countdown.ID.equals(alarm.id)) continue;
                if (alarm.ringing > 0) {
                    if (RingService.active(alarm.id, alarm.ringing)) ringing = true;
                    else waiting = true;
                } else if (alarm.due > now) {
                    next = Math.min(next, alarm.due);
                }
            }
            String label;
            if (next != Long.MAX_VALUE) label = CLOCK.format(Instant.ofEpochMilli(next).atZone(ZoneId.systemDefault()));
            else if (ringing) label = "鳴動中";
            else if (waiting) label = "待機中";
            else label = context.getString(R.string.hiro_clock_off);

            RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_lock_alarm_v45);
            views.setTextViewText(R.id.lock_alarm_time, label);
            views.setContentDescription(R.id.lock_alarm_face, "アラーム、" + label);
            Intent open = Intent.makeMainActivity(new ComponentName(context, MainActivity.class));
            views.setOnClickPendingIntent(R.id.lock_alarm_face,
                    PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE));
            manager.updateAppWidget(ids, views);
        } catch (RuntimeException unavailable) {
            Log.w("LockAlarmWidget", "Widget update deferred", unavailable);
        }
    }
}

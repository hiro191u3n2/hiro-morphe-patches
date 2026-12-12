package app.hiro.yradar;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/** Owns only the custom rain radar. Stock widget broadcasts and schedules stay independent. */
public final class RadarWidgetProvider extends AppWidgetProvider {
    @Override public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        RadarSchedule schedule = RadarSchedule.get(context);
        if (RadarSchedule.FETCH.equals(action)) {
            schedule.receiveFetch(this, intent);
        } else if (RadarSchedule.TICK.equals(action)) {
            schedule.alarmFired();
        } else if (Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            schedule.reconcile(true);
        } else {
            super.onReceive(context, intent);
        }
    }

    @Override public void onEnabled(Context context) {
        RadarSchedule.get(context).enabled();
    }

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        RadarSchedule.get(context).reconcile(false);
    }

    @Override public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
        RadarSchedule.get(context).optionsChanged();
    }

    @Override public void onRestored(Context context, int[] oldIds, int[] newIds) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        Bundle done = new Bundle();
        done.putBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED, true);
        for (int id : newIds) manager.updateAppWidgetOptions(id, done);
        RadarSchedule.get(context).optionsChanged();
    }

    @Override public void onDeleted(Context context, int[] ids) {
        RadarSchedule.get(context).reconcile(false);
    }

    @Override public void onDisabled(Context context) {
        RadarSchedule.get(context).stop();
    }
}

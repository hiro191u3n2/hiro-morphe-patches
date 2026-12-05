package app.hiro.volumeace;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import android.preference.CheckBoxPreference;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceManager;
import android.util.Log;
import java.util.WeakHashMap;

/** Reconnects placed widgets to the original foreground service after a cold start. */
public final class WidgetRecovery {
    private static final String SERVICE = "it.braincrash.volumeace.LockServicePro";
    private static final String KEEP_UPDATED = "keep_widget_updated";
    private static final String RETRY = "app.hiro.volumeace.RETRY_MONITOR";
    private static final String DELAY = "retry_delay_ms";
    private static final long FIRST_RETRY = 2 * 60_000L;
    private static final long MAX_RETRY = 30 * 60_000L;
    private static long pendingUntil;
    private static final WeakHashMap<Activity, Boolean> editors = new WeakHashMap<>();

    static boolean locksRequested(Context c) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(c);
        return prefs.getBoolean("lock_ring", false) || prefs.getBoolean("lock_media", false);
    }

    public static String optionChanged(Context c, String key) {
        if ((key == null || KEEP_UPDATED.equals(key) || "lock_ring".equals(key) || "lock_media".equals(key))
                && !locksRequested(c) && VolumeMonitor.noDisplayNeeded(c)) cancelRetry(c);
        // Android can send a null key for SharedPreferences.clear(); the stock switch calls hashCode.
        return key != null ? key : "";
    }

    private static Intent serviceIntent(Context c) {
        return new Intent().setClassName(c, SERVICE);
    }

    static void started(Context c) {
        pendingUntil = 0;
        cancelRetry(c);
    }

    public static void editorOpened(Activity activity) {
        editors.put(activity, true);
        ensure(activity);
    }

    public static void editorClosed(Activity activity) {
        editors.remove(activity);
    }

    public static boolean pauseLocks(boolean stockPaused) {
        // Service startup can clear the stock flag after the editor has already resumed.
        return stockPaused || !editors.isEmpty();
    }

    public static void ensure(Context c) {
        VolumeMonitor.placementChanged();
        if (VolumeMonitor.running() || !VolumeMonitor.displayRequested(c)) return;
        startFromSystem(c, serviceIntent(c));
    }

    public static Intent stockWidgetEvent(Context c, Intent i) {
        String action = i == null ? null : i.getAction();
        if (AppWidgetManager.ACTION_APPWIDGET_RESTORED.equals(action)) StockWidgetSettings.restore(c, i);
        if (AppWidgetManager.ACTION_APPWIDGET_DELETED.equals(action)) i = StockWidgetSettings.deleted(c, i);
        if (AppWidgetManager.ACTION_APPWIDGET_DISABLED.equals(action)
                || AppWidgetManager.ACTION_APPWIDGET_DELETED.equals(action)) {
            removed(c);
        } else if (AppWidgetManager.ACTION_APPWIDGET_ENABLED.equals(action)
                || "android.appwidget.action.APPWIDGET_ENABLE_AND_UPDATE".equals(action)
                || AppWidgetManager.ACTION_APPWIDGET_UPDATE.equals(action)
                || AppWidgetManager.ACTION_APPWIDGET_RESTORED.equals(action)
                || AppWidgetManager.ACTION_APPWIDGET_OPTIONS_CHANGED.equals(action)) {
            ensure(c);
        }
        return i;
    }

    /** The original boot and upgrade code can also request audio locking without any widget. */
    public static void startFromSystem(Context c, Intent target) {
        if (VolumeMonitor.running() || SystemClock.uptimeMillis() < pendingUntil) return;
        startFromApp(c, target);
    }

    public static void startFromApp(Context c, Intent target) {
        attemptStart(c, target, FIRST_RETRY);
    }

    private static void attemptStart(Context c, Intent target, long retryDelay) {
        // A stock settings request must reach onStartCommand even if the service already exists.
        try {
            ComponentName started = Build.VERSION.SDK_INT >= 26
                    ? c.startForegroundService(target) : c.startService(target);
            if (started == null) {
                deferred(c, retryDelay);
                return;
            }
            // A newly placed widget can receive resize and update before onStartCommand runs.
            pendingUntil = SystemClock.uptimeMillis() + 3000;
        } catch (IllegalStateException | SecurityException denied) {
            Log.w("VolumeAce", "Foreground service unavailable during widget recovery", denied);
            deferred(c, retryDelay);
        }
    }

    private static void deferred(Context c, long delay) {
        if (VolumeMonitor.running() || (!locksRequested(c) && VolumeMonitor.noDisplayNeeded(c))) return;
        VolumeMonitor.fallback(c);
        scheduleRetry(c, delay);
    }

    private static PendingIntent retryIntent(Context c, long delay, int flags) {
        Intent i = new Intent(c, AmberWidget.class).setAction(RETRY).putExtra(DELAY, delay);
        flags |= PendingIntent.FLAG_ONE_SHOT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, 0, i, flags);
    }

    private static void scheduleRetry(Context c, long delay) {
        if (retryIntent(c, 0, PendingIntent.FLAG_NO_CREATE) != null) return;
        AlarmManager alarm = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (alarm == null) return;
        PendingIntent operation = retryIntent(c, delay, 0);
        try {
            alarm.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + delay, operation);
        } catch (RuntimeException unavailable) {
            operation.cancel();
            Log.w("VolumeAce", "Widget recovery alarm unavailable", unavailable);
        }
    }

    static void cancelRetry(Context c) {
        PendingIntent operation = retryIntent(c, 0, PendingIntent.FLAG_NO_CREATE);
        if (operation == null) return;
        AlarmManager alarm = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (alarm != null) alarm.cancel(operation);
        operation.cancel();
    }

    static boolean handleRetry(Context c, Intent i) {
        if (i == null || !RETRY.equals(i.getAction())) return false;
        boolean lock = locksRequested(c);
        if (VolumeMonitor.running() || (!lock && VolumeMonitor.noDisplayNeeded(c))) return true;
        long previous = Math.max(FIRST_RETRY, Math.min(MAX_RETRY, i.getLongExtra(DELAY, FIRST_RETRY)));
        long next = Math.min(MAX_RETRY, 2 * previous);
        // A queued alarm may arrive between an accepted host start and onStartCommand.
        if (SystemClock.uptimeMillis() < pendingUntil) {
            scheduleRetry(c, next);
            return true;
        }
        if (!lock && (!VolumeMonitor.displayRequested(c) || !VolumeMonitor.screenVisible(c))) {
            // A non-wakeup alarm can still arrive with the screen off if another app keeps the CPU on.
            VolumeMonitor.fallback(c);
            scheduleRetry(c, next);
        } else {
            attemptStart(c, serviceIntent(c), next);
        }
        return true;
    }

    static void removed(Context c) {
        VolumeMonitor.placementChanged();
        if (locksRequested(c) || !VolumeMonitor.noDisplayNeeded(c)) return;
        cancelRetry(c);
        pendingUntil = 0;
        if (c.stopService(serviceIntent(c))) VolumeMonitor.serviceStopping();
    }

    public static void showAutomaticPreference(PreferenceActivity activity) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(activity);
        if (prefs.contains(KEEP_UPDATED) || !VolumeMonitor.displayRequested(activity)) return;
        Preference pref = activity.findPreference(KEEP_UPDATED);
        if (!(pref instanceof CheckBoxPreference)) return;
        // Merely visiting settings must not turn the placement-dependent default into a saved choice.
        boolean persistent = pref.isPersistent();
        pref.setPersistent(false);
        try {
            ((CheckBoxPreference) pref).setChecked(true);
        } finally {
            pref.setPersistent(persistent);
        }
    }
}

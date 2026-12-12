package app.hiro.yradar;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.Display;
import java.util.Arrays;

/** All scheduling state is owned by the main looper. Network work runs on a cancellable background thread. */
final class RadarSchedule {
    static final String TICK = "app.hiro.yradar.TICK";
    static final String FETCH = "app.hiro.yradar.FETCH";
    static final long INTERVAL = 5 * 60_000L;
    private static final long RECOVERY = 60_000L;
    // FETCH is a background-priority explicit broadcast. Release its pending result well before the 60s timeout.
    private static final long FETCH_LIMIT = 35_000L;
    private static RadarSchedule instance;

    static RadarSchedule get(Context context) {
        if (instance == null) instance = new RadarSchedule(context.getApplicationContext());
        return instance;
    }

    static boolean screenOn(Context app) {
        PowerManager power = (PowerManager) app.getSystemService(Context.POWER_SERVICE);
        if (power == null || !power.isInteractive()) return false;
        DisplayManager manager = (DisplayManager) app.getSystemService(Context.DISPLAY_SERVICE);
        Display display = manager == null ? null : manager.getDisplay(Display.DEFAULT_DISPLAY);
        if (display == null) return false;
        int state = display.getState();
        return state == Display.STATE_ON || state == Display.STATE_VR;
    }

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ComponentName component;
    private final SharedPreferences prefs;
    private final AlarmManager alarms;
    private final DisplayManager displays;
    private final Runnable check = () -> reconcile(false);
    private final Runnable optionRefresh = () -> reconcile(true);
    private final Runnable panelSettled = () -> reconcile(false);
    private final DisplayManager.DisplayListener panelListener = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) { onDisplayChanged(id); }
        @Override public void onDisplayRemoved(int id) { onDisplayChanged(id); }
        @Override public void onDisplayChanged(int id) {
            if (id == Display.DEFAULT_DISPLAY && screenOn(app) == asleep) reconcile(false);
        }
    };
    private final BroadcastReceiver powerListener = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            boolean lit = screenOn(app);
            String action = intent.getAction();
            long now = SystemClock.elapsedRealtime();
            if (Intent.ACTION_SCREEN_OFF.equals(action) && lit && now - lastWake > 2000) {
                // Android may deliver an off/on pair after the app leaves its cached state.
                delayedOff = true;
            }
            boolean confirmedWake = Intent.ACTION_SCREEN_ON.equals(action) && lit && now - lastWake > 2000;
            boolean force = confirmedWake || (delayedOff && Intent.ACTION_USER_PRESENT.equals(action) && lit);
            if (force) delayedOff = false;
            reconcile(force);
            if (Intent.ACTION_SCREEN_ON.equals(action) && !lit) {
                main.removeCallbacks(panelSettled);
                main.postDelayed(panelSettled, 500);
            }
        }
    };

    private boolean asleep, powerRegistered, panelRegistered, queued, known;
    private boolean delayedOff;
    private long next, armed, lastWake = -10_000L, serial, emptySince, queuedAt;
    private String members;
    private Fetch active;

    private RadarSchedule(Context app) {
        this.app = app;
        component = new ComponentName(app, RadarWidgetProvider.class);
        prefs = app.getSharedPreferences("hiro_radar_schedule", Context.MODE_PRIVATE);
        alarms = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        displays = (DisplayManager) app.getSystemService(Context.DISPLAY_SERVICE);
        known = prefs.getBoolean("placed", false);
        asleep = prefs.getBoolean("asleep", false);
        members = prefs.getString("members", "");
        int boot = Settings.Global.getInt(app.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        if (boot == prefs.getInt("boot", -2) && !prefs.getBoolean("pending", false)) next = prefs.getLong("next", 0);
        if (next - SystemClock.elapsedRealtime() > INTERVAL) next = 0;
        if (boot != prefs.getInt("boot", -2)) prefs.edit().putInt("boot", boot).apply();
    }

    private int[] ids() {
        try {
            return AppWidgetManager.getInstance(app).getAppWidgetIds(component);
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    void enabled() {
        known = true;
        prefs.edit().putBoolean("placed", true).apply();
        reconcile(false);
    }

    void optionsChanged() {
        // A launcher can emit several intermediate dimensions during a single resize.
        main.removeCallbacks(optionRefresh);
        main.postDelayed(optionRefresh, 300);
    }

    void alarmFired() {
        armed = 0;
        reconcile(false);
    }

    void reconcile(boolean force) {
        long now = SystemClock.elapsedRealtime();
        boolean lit = screenOn(app);
        if (!lit && known) markAsleep();
        int[] current = ids();
        if (current == null || current.length == 0) {
            if (known && (current == null || emptySince == 0 || now - emptySince < RECOVERY)) {
                if (emptySince == 0) emptySince = now;
                listen();
                schedule(now + RECOVERY, lit);
            } else if (known || powerRegistered || panelRegistered || armed != 0) {
                stop();
            }
            return;
        }
        emptySince = 0;
        Arrays.sort(current);
        String membership = Arrays.toString(current);
        boolean changed = !known || !membership.equals(members);
        if (changed) {
            known = true;
            members = membership;
            prefs.edit().putBoolean("placed", true).putString("members", members).apply();
        }
        listen();
        if (!lit) {
            markAsleep();
            // A non-waking alarm only reinstalls listeners after process loss. It never starts a fetch in the dark.
            long standby = armed > now && armed <= now + INTERVAL ? armed : now + INTERVAL;
            schedule(standby, false);
            return;
        }
        boolean woke = asleep;
        if (woke || force) {
            lastWake = now;
            delayedOff = false;
        }
        boolean expiredDelivery = queued && now - queuedAt >= RECOVERY;
        boolean due = woke || force || changed || next <= now || expiredDelivery;
        if (asleep) {
            asleep = false;
            prefs.edit().putBoolean("asleep", false).apply();
        }
        if (due) {
            long slot = !woke && !changed && !force && next > 0 && next <= now && now - next < INTERVAL ? next : now;
            cancelFetch();
            next = slot + INTERVAL;
            prefs.edit().putLong("next", next).putBoolean("pending", true).apply();
            queued = true;
            queuedAt = now;
            Intent fetch = new Intent(FETCH).setComponent(component).putExtra("ticket", ++serial);
            try {
                app.sendBroadcast(fetch);
            } catch (RuntimeException unavailable) {
                queued = false;
                next = now + RECOVERY;
                prefs.edit().putLong("next", next).apply();
            }
        }
        schedule(queued ? Math.min(next, queuedAt + RECOVERY) : next, true);
    }

    private void markAsleep() {
        if (asleep) return;
        asleep = true;
        lastWake = -10_000L;
        cancelFetch();
        prefs.edit().putBoolean("asleep", true).putBoolean("pending", false).apply();
    }

    void receiveFetch(BroadcastReceiver receiver, Intent intent) {
        if (!queued || intent.getLongExtra("ticket", -1) != serial) return;
        queued = false;
        if (!screenOn(app)) {
            reconcile(false);
            return;
        }
        int[] current = ids();
        if (current == null || current.length == 0) {
            reconcile(false);
            return;
        }
        final Fetch fetch = new Fetch(current, receiver.goAsync());
        active = fetch;
        main.postDelayed(fetch.timeout, FETCH_LIMIT);
        new Thread(fetch, "Hiro-radar-refresh").start();
        schedule(next, true);
    }

    private final class Fetch implements Runnable {
        private final int[] ids;
        private final CancellationSignal signal = new CancellationSignal();
        private final BroadcastReceiver.PendingResult result;
        private boolean finished;
        final Runnable timeout = () -> finish(true);

        Fetch(int[] ids, BroadcastReceiver.PendingResult result) {
            this.ids = ids;
            this.result = result;
        }

        @Override public void run() {
            try {
                if (screenOn(app) && !signal.isCanceled()) RadarRenderer.update(app, ids, signal);
            } catch (Exception failure) {
                if (!signal.isCanceled()) Log.w("HiroRainRadar", "Refresh failed (" + failure.getClass().getSimpleName() + ")");
            } finally {
                main.post(() -> finish(false));
            }
        }

        void finish(boolean cancel) {
            if (finished) return;
            finished = true;
            main.removeCallbacks(timeout);
            if (cancel) signal.cancel();
            if (active == this) {
                active = null;
                prefs.edit().putBoolean("pending", false).apply();
            }
            if (result != null) result.finish();
        }
    }

    private void cancelFetch() {
        queued = false;
        serial++;
        if (active != null) active.finish(true);
    }

    private void listen() {
        if (!powerRegistered) {
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            filter.addAction(Intent.ACTION_USER_UNLOCKED);
            try {
                if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(powerListener, filter, Context.RECEIVER_NOT_EXPORTED);
                else app.registerReceiver(powerListener, filter);
                powerRegistered = true;
            } catch (RuntimeException unavailable) { /* The alarm and display listener also reconcile power. */ }
        }
        if (!panelRegistered && displays != null) {
            try {
                if (Build.VERSION.SDK_INT >= 36) {
                    displays.registerDisplayListener(app.getMainExecutor(), DisplayManager.EVENT_TYPE_DISPLAY_STATE, panelListener);
                } else {
                    displays.registerDisplayListener(panelListener, main);
                }
                panelRegistered = true;
            } catch (RuntimeException unavailable) { /* The protected power broadcasts also detect transitions. */ }
        }
    }

    private PendingIntent alarmIntent(int flags) {
        return PendingIntent.getBroadcast(app, 0x7261, new Intent(TICK).setComponent(component),
                flags | PendingIntent.FLAG_IMMUTABLE);
    }

    private void schedule(long when, boolean lit) {
        main.removeCallbacks(check);
        if (lit) main.postDelayed(check, Math.max(1, when - SystemClock.elapsedRealtime()));
        if (alarms == null || when == armed) return;
        try {
            PendingIntent pending = alarmIntent(0);
            if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
                try {
                    alarms.setExact(AlarmManager.ELAPSED_REALTIME, when, pending);
                    armed = when;
                    return;
                } catch (SecurityException revoked) { /* Permission may change between the check and the call. */ }
            }
            alarms.set(AlarmManager.ELAPSED_REALTIME, when, pending);
            armed = when;
        } catch (RuntimeException unavailable) {
            armed = 0;
        }
    }

    void stop() {
        cancelFetch();
        main.removeCallbacks(check);
        main.removeCallbacks(optionRefresh);
        main.removeCallbacks(panelSettled);
        PendingIntent pending = alarmIntent(PendingIntent.FLAG_NO_CREATE);
        if (pending != null) {
            if (alarms != null) alarms.cancel(pending);
            pending.cancel();
        }
        if (panelRegistered) displays.unregisterDisplayListener(panelListener);
        if (powerRegistered) app.unregisterReceiver(powerListener);
        panelRegistered = powerRegistered = asleep = known = delayedOff = false;
        next = armed = emptySince = 0;
        members = "";
        prefs.edit().remove("members").remove("placed").remove("next").remove("asleep").remove("pending").apply();
    }
}

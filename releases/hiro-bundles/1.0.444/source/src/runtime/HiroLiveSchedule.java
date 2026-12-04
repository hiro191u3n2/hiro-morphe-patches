import android.app.AlarmManager;
import android.app.Application;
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
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.UserManager;
import android.provider.Settings;
import android.view.Display;
import java.util.Arrays;

/** Schedules only the live-observation widget's existing worker; never acquires a wake lock. */
public final class HiroLiveSchedule {
    private static final String PROVIDER = "jp.co.yahoo.android.weather.feature.widget.LiveWidgetReceiver";
    private static final String DUE = "jp.co.yahoo.android.weather.type1.HIRO_LIVE_DUE";
    private static final String STORE = "hiro_live_refresh_timing";
    private static final String PLACED = "widgetIds";
    private static final String NEXT = "nextElapsed", ASLEEP = "asleep", ACTIVE = "active", BOOT = "boot";
    private static final long INTERVAL = 10 * 60_000L, OFF_FALLBACK = 30 * 60_000L, RETRY = 60_000L;
    // The power and display channels lack a shared transition ID. Pair reports arriving
    // together, without letting a proximity-only wake suppress a later unrelated wake.
    private static final long POWER_EVENT_SETTLE = 5_000L;
    private static HiroLiveSchedule instance;

    private final Context app;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ComponentName component;
    private final AlarmManager alarms;
    private final DisplayManager displays;
    private final Runnable normal = () -> reconcile(false);
    private final Runnable transitionCheck = () -> reconcile(false);
    private final BroadcastReceiver powerEvents = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            boolean lit = interactive(app);
            boolean screenOn = Intent.ACTION_SCREEN_ON.equals(action);
            if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                // Cached apps can later receive an ordered OFF/ON pair when both power and
                // panel already report ON. Record the evidence without cancelling a live job.
                delayedOff = lit;
                if (!lit) {
                    wakeAcknowledgementUntil = 0;
                    broadcastAwaitingPanel = false;
                }
            }
            boolean confirmWake = screenOn || (delayedOff && Intent.ACTION_USER_PRESENT.equals(action));
            if (confirmWake && lit) {
                if (delayedOff && SystemClock.elapsedRealtime() >= wakeAcknowledgementUntil && !asleep) {
                    saveAsleep(true);
                }
                delayedOff = false;
                reconcile(false);
                // The panel and protected broadcast streams have now agreed on the same wake.
                wakeAcknowledgementUntil = 0;
                broadcastAwaitingPanel = false;
                return;
            }
            if (screenOn) broadcastAwaitingPanel = true;
            reconcile(false);
            if (screenOn && registered && !lit) {
                // A normal wake can send SCREEN_ON shortly before the panel reports STATE_ON.
                main.removeCallbacks(transitionCheck);
                main.postDelayed(transitionCheck, 750);
            }
        }
    };
    private final DisplayManager.DisplayListener displayEvents = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) { panelChanged(id); }
        @Override public void onDisplayRemoved(int id) { panelChanged(id); }
        @Override public void onDisplayChanged(int id) { panelChanged(id); }
    };

    private boolean registered, displayRegistered, asleep, offWorkCancelled;
    private boolean delayedOff, broadcastAwaitingPanel;
    private int panel = Display.STATE_UNKNOWN;
    private long next, armedFor, wakeAcknowledgementUntil;

    private HiroLiveSchedule(Context context) {
        app = context.getApplicationContext();
        component = new ComponentName(app.getPackageName(), PROVIDER);
        alarms = app.getSystemService(AlarmManager.class);
        displays = app.getSystemService(DisplayManager.class);
        prefs = app.createDeviceProtectedStorageContext().getSharedPreferences(STORE, Context.MODE_PRIVATE);
        int boot = Settings.Global.getInt(app.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        int previousBoot = prefs.getInt(BOOT, -2);
        next = prefs.getLong(NEXT, 0);
        // The deadline uses the monotonic clock. After a reboot or invalid stored value it is due.
        if (boot != previousBoot || next < 0 || next - SystemClock.elapsedRealtime() > INTERVAL) {
            next = 0;
            prefs.edit().putInt(BOOT, boot).remove(NEXT).apply();
        }
        asleep = prefs.getBoolean(ASLEEP, false);
    }

    private static synchronized HiroLiveSchedule get(Context context) {
        if (instance == null) instance = new HiroLiveSchedule(context);
        return instance;
    }

    public static void initialize(Context context) {
        if (context == null) return;
        // Do not do disk or widget-service calls inside the application's startup method.
        Context app = context.getApplicationContext();
        String process = Application.getProcessName();
        if (process != null && !process.equals(app.getApplicationInfo().processName)) return;
        new Handler(Looper.getMainLooper()).post(() -> get(app).scheduleReconcile());
    }

    /** Called only on the live provider. Leave all Android/Glance lifecycle actions to the app. */
    public static boolean receive(Context context, Intent intent) {
        if (context == null || intent == null) return false;
        String action = intent.getAction();
        HiroLiveSchedule self = get(context);
        if (DUE.equals(action)) {
            self.armedFor = 0;
            self.reconcile(true);
            return true;
        }
        self.scheduleReconcile();
        return false;
    }

    public static boolean interactive(Context context) {
        if (context == null) return false;
        PowerManager power = context.getSystemService(PowerManager.class);
        if (power == null || !power.isInteractive()) return false;
        int state = panelState(context.getSystemService(DisplayManager.class));
        return state == Display.STATE_ON || state == Display.STATE_VR;
    }

    private static int panelState(DisplayManager manager) {
        Display display = manager == null ? null : manager.getDisplay(Display.DEFAULT_DISPLAY);
        return display == null ? Display.STATE_UNKNOWN : display.getState();
    }

    private void panelChanged(int id) {
        if (!displayRegistered || id != Display.DEFAULT_DISPLAY) return;
        int state = panelState(displays);
        if (state == panel) return; // brightness, rotation, modes and external displays are irrelevant
        panel = state;
        reconcile(false);
    }

    private void scheduleReconcile() {
        main.removeCallbacks(normal);
        main.post(normal);
    }

    private void reconcile(boolean alarmDelivered) {
        UserManager users = app.getSystemService(UserManager.class);
        if (users != null && !users.isUserUnlocked()) {
            // An unbound profile can report zero widgets before credential storage is available.
            // Wait for the protected USER_UNLOCKED broadcast, rather than erasing its schedule.
            if (prefs.getBoolean(ACTIVE, false)) {
                listen();
                arm(SystemClock.elapsedRealtime() + OFF_FALLBACK);
            }
            return;
        }
        int[] ids;
        try {
            ids = AppWidgetManager.getInstance(app).getAppWidgetIds(component);
        } catch (RuntimeException unavailable) {
            if (prefs.getBoolean(ACTIVE, false)) {
                arm(SystemClock.elapsedRealtime() + RETRY);
                if (interactive(app)) scheduleInProcess(RETRY);
            }
            return;
        }
        if (ids == null || ids.length == 0) {
            stop();
            return;
        }
        boolean first = !prefs.getBoolean(ACTIVE, false);
        int[] sortedIds = ids.clone();
        Arrays.sort(sortedIds);
        String membership = Arrays.toString(sortedIds);
        boolean changed = !membership.equals(prefs.getString(PLACED, ""));
        if (first || changed) {
            // Persist a due deadline together with membership. A cold recovery after an
            // add/remove must not reuse a network-pending job for the former set of IDs.
            next = 0;
            prefs.edit().putBoolean(ACTIVE, true).putString(PLACED, membership).remove(NEXT).apply();
            if (!first && changed) HiroLiveRefreshWork.cancel(app);
        }
        listen();
        long now = SystemClock.elapsedRealtime();
        if (!interactive(app)) {
            if (!asleep) {
                saveAsleep(true);
                wakeAcknowledgementUntil = 0;
            }
            if (!offWorkCancelled) {
                HiroLiveRefreshWork.cancel(app);
                offWorkCancelled = true;
            }
            main.removeCallbacks(normal);
            // A non-waking alarm already queued before sleep ordinarily becomes due on wake.
            // If it fired while the CPU was up but the display was off, only re-arm its watchdog.
            if (armedFor == 0 || armedFor <= now) arm(now + (alarmDelivered ? OFF_FALLBACK : INTERVAL));
            return;
        }
        boolean woke = asleep;
        if (woke) {
            saveAsleep(false);
            wakeAcknowledgementUntil = broadcastAwaitingPanel ? 0 : now + POWER_EVENT_SETTLE;
            broadcastAwaitingPanel = false;
        }
        offWorkCancelled = false;
        if (first || changed || woke || next <= now) {
            boolean accepted = HiroLiveRefreshWork.enqueue(app, ids);
            if (accepted && delayedOff) wakeAcknowledgementUntil = now + POWER_EVENT_SETTLE;
            next = now + (accepted ? INTERVAL : RETRY);
            prefs.edit().putLong(NEXT, next).apply();
        }
        scheduleInProcess(Math.max(1, next - now));
        arm(next);
    }

    private void saveAsleep(boolean value) {
        asleep = value;
        prefs.edit().putBoolean(ASLEEP, value).apply();
    }

    private void scheduleInProcess(long delay) {
        main.removeCallbacks(normal);
        main.postDelayed(normal, delay);
    }

    private void listen() {
        if (!registered) {
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            filter.addAction(Intent.ACTION_USER_UNLOCKED);
            try {
                if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(powerEvents, filter, Context.RECEIVER_NOT_EXPORTED);
                else app.registerReceiver(powerEvents, filter);
                registered = true;
            } catch (RuntimeException unavailable) {
                // The explicit non-waking alarm remains available for recovery.
            }
        }
        if (!displayRegistered && displays != null) {
            try {
                panel = panelState(displays);
                if (Build.VERSION.SDK_INT >= 36) {
                    displays.registerDisplayListener(app.getMainExecutor(), DisplayManager.EVENT_TYPE_DISPLAY_STATE, displayEvents);
                } else {
                    displays.registerDisplayListener(displayEvents, main);
                }
                displayRegistered = true;
            } catch (RuntimeException unavailable) {
                // On an older/incomplete host the protected power broadcasts remain available.
            }
        }
    }

    private PendingIntent pending(int flags) {
        Intent intent = new Intent(DUE).setComponent(component);
        return PendingIntent.getBroadcast(app, 18741, intent, flags | PendingIntent.FLAG_IMMUTABLE);
    }

    private void arm(long trigger) {
        if (alarms == null || armedFor == trigger) return;
        try {
            // ELAPSED_REALTIME, not its WAKEUP counterpart: a sleeping device stays asleep.
            // The normal interactive cadence uses the main-looper timer, not the inexact window.
            alarms.setWindow(AlarmManager.ELAPSED_REALTIME, trigger, INTERVAL, pending(0));
            armedFor = trigger;
        } catch (RuntimeException unavailable) {
            armedFor = 0;
        }
    }

    private void stop() {
        main.removeCallbacks(normal);
        main.removeCallbacks(transitionCheck);
        if (displayRegistered) {
            displays.unregisterDisplayListener(displayEvents);
            displayRegistered = false;
            panel = Display.STATE_UNKNOWN;
        }
        if (registered) {
            app.unregisterReceiver(powerEvents);
            registered = false;
        }
        if (prefs.getBoolean(ACTIVE, false) || armedFor != 0) {
            PendingIntent old = pending(PendingIntent.FLAG_NO_CREATE);
            if (old != null) {
                if (alarms != null) alarms.cancel(old);
                old.cancel();
            }
            HiroLiveRefreshWork.cancel(app);
            prefs.edit().remove(ACTIVE).remove(PLACED).remove(NEXT).remove(ASLEEP).apply();
        }
        next = 0;
        armedFor = 0;
        asleep = false;
        offWorkCancelled = false;
        delayedOff = false;
        wakeAcknowledgementUntil = 0;
        broadcastAwaitingPanel = false;
    }
}

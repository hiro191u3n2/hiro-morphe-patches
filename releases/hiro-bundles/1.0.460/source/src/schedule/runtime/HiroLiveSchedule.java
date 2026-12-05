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
    private static final String PLACED = "widgetIds", DISCOVER = "discover", STARTED = "workStartedElapsed";
    private static final String LOCAL = "lastLocalDrawCheck", MARKED = "scheduledInputV2";
    private static final String NEXT = "nextElapsed", ASLEEP = "asleep", ACTIVE = "active", BOOT = "boot";
    private static final long INTERVAL = 10 * 60_000L, OFF_FALLBACK = 30 * 60_000L, RETRY = 60_000L;
    private static final String UNCONFIRMED = "unconfirmedRegularDeadline", REPLACE_PENDING = "unconfirmedReplace";
    private static final String EMPTY_SINCE = "emptyInventorySince", REPHASED = "lastPublicationToken";
    private static final long MIN_SPACING = INTERVAL / 2;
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
            handlePower(intent.getAction());
            HiroLiveRefreshWork.holdForCommit(this, app);
        }
        private void handlePower(String action) {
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
                reconcile(false);
                delayedOff = false;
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
    private boolean delayedOff, broadcastAwaitingPanel, discoveryRetried, disabled;
    private long submission;
    private int panel = Display.STATE_UNKNOWN;
    private long next, armedFor, wakeAcknowledgementUntil;

    private HiroLiveSchedule(Context context) {
        app = context.getApplicationContext();
        component = new ComponentName(app.getPackageName(), PROVIDER);
        alarms = app.getSystemService(AlarmManager.class);
        displays = app.getSystemService(DisplayManager.class);
        prefs = preferences(app);
        int boot = Settings.Global.getInt(app.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        int previousBoot = prefs.getInt(BOOT, -2);
        next = prefs.getLong(NEXT, 0);
        // The deadline uses the monotonic clock. After a reboot or invalid stored value it is due.
        if (boot != previousBoot || next < 0 || next - SystemClock.elapsedRealtime() > INTERVAL) {
            next = 0;
            SharedPreferences.Editor edit = prefs.edit().putInt(BOOT, boot).remove(NEXT).remove(STARTED).remove(LOCAL)
                    .remove(UNCONFIRMED).remove(REPLACE_PENDING).remove(EMPTY_SINCE);
            HiroLiveArea.reset(edit);
            edit.apply();
        }
        asleep = prefs.getBoolean(ASLEEP, false);
    }

    static SharedPreferences preferences(Context context) {
        return context.createDeviceProtectedStorageContext().getSharedPreferences(STORE, Context.MODE_PRIVATE);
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
    public static boolean receive(BroadcastReceiver receiver, Context context, Intent intent) {
        if (context == null || intent == null) return false;
        String action = intent.getAction();
        HiroLiveSchedule self = get(context);
        if (DUE.equals(action)) {
            self.armedFor = 0;
            self.reconcile(true);
            // Startup may already have submitted the job just before this alarm arrived.
            // Keep the receiver active only through the short database hand-off.
            HiroLiveRefreshWork.holdForCommit(receiver, self.app);
            return true;
        }
        if (AppWidgetManager.ACTION_APPWIDGET_DISABLED.equals(action)) self.disabled = true;
        if (AppWidgetManager.ACTION_APPWIDGET_ENABLED.equals(action) ||
                AppWidgetManager.ACTION_APPWIDGET_UPDATE.equals(action) ||
                AppWidgetManager.ACTION_APPWIDGET_RESTORED.equals(action)) {
            self.disabled = false;
            if (!self.prefs.getBoolean(ACTIVE, false) && !self.prefs.getBoolean(DISCOVER, false))
                self.prefs.edit().putBoolean(DISCOVER, true).apply();
        }
        self.scheduleReconcile();
        return false;
    }

    /** Called by our network-constrained worker when it actually starts, including after an offline wait. */
    public static void workerStarted(Context context) {
        if (!interactive(context)) return;
        SharedPreferences p = get(context).prefs;
        if (p.getBoolean(ACTIVE, false)) p.edit().putLong(STARTED, SystemClock.elapsedRealtime()).apply();
    }

    /** Current scheduled network slot. During async hand-off NEXT is the short recovery alarm. */
    static long nextRegularDeadline(Context context) {
        SharedPreferences p = preferences(context);
        if (!p.getBoolean(ACTIVE, false) || p.getBoolean(ASLEEP, false)) return 0;
        return p.getLong(UNCONFIRMED, p.getLong(NEXT, 0));
    }

    /** Adopt a successful publication window once, while the original placement and slot still exist. */
    static void publicationCaughtUp(Context context, long stamp, String token) {
        Context app = context.getApplicationContext();
        new Handler(Looper.getMainLooper()).post(() -> {
            HiroLiveSchedule self = get(app);
            SharedPreferences p = self.prefs;
            if (!p.getBoolean(ACTIVE, false) || p.getBoolean(ASLEEP, false) || !interactive(app)
                    || p.contains(UNCONFIRMED) || !HiroLiveObservationRetry.isCurrent(app, token)
                    || token.equals(p.getString(REPHASED, null))) return;
            long wall = System.currentTimeMillis();
            long now = SystemClock.elapsedRealtime();
            if (stamp <= 0 || stamp > wall || stamp < wall - Math.floorMod(wall, INTERVAL)
                    || self.next <= now || self.next >= now + INTERVAL) return;
            self.next = now + INTERVAL;
            p.edit().putLong(NEXT, self.next).putString(REPHASED, token).apply();
            self.scheduleReconcile();
        });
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
        boolean active = prefs.getBoolean(ACTIVE, false);
        boolean knownWidget = active || prefs.getBoolean(DISCOVER, false);
        // A locked profile or a busy widget service can hide membership for the entire OFF
        // transition. Remember a confirmed active schedule's real sleep before either lookup.
        if (active && !interactive(app)) recordSleep();
        UserManager users = app.getSystemService(UserManager.class);
        if (users != null && !users.isUserUnlocked()) {
            // An unbound profile can report zero widgets before credential storage is available.
            // Wait for the protected USER_UNLOCKED broadcast, rather than erasing its schedule.
            if (knownWidget) {
                listen();
                arm(SystemClock.elapsedRealtime() + OFF_FALLBACK);
            }
            return;
        }
        int[] ids;
        try {
            ids = AppWidgetManager.getInstance(app).getAppWidgetIds(component);
        } catch (RuntimeException unavailable) {
            ids = null;
        }
        if (ids == null) {
            if (knownWidget) {
                listen();
                arm(SystemClock.elapsedRealtime() + RETRY);
                if (interactive(app)) scheduleInProcess(RETRY);
            } else if (!discoveryRetried) {
                // On cold upgrade the app can start before the widget service. Retry discovery
                // once in-process without retaining an alarm for users who may have no widget.
                discoveryRetried = true;
                scheduleInProcess(RETRY);
            }
            return;
        }
        discoveryRetried = false;
        if (ids.length == 0) {
            // A first placement or an existing widget can be temporarily absent while its
            // host rebinds. Do not tear down the only recovery route on a single empty read.
            if (knownWidget && !disabled) {
                long now = SystemClock.elapsedRealtime();
                long since = prefs.getLong(EMPTY_SINCE, -1);
                if (since < 0 || since > now) {
                    since = now;
                    prefs.edit().putLong(EMPTY_SINCE, since).apply();
                }
                if (now - since < RETRY) {
                    listen();
                    arm(since + RETRY);
                    if (interactive(app)) scheduleInProcess(since + RETRY - now);
                    return;
                }
            }
            stop();
            return;
        }
        disabled = false;
        if (prefs.contains(EMPTY_SINCE)) prefs.edit().remove(EMPTY_SINCE).apply();
        boolean first = !prefs.getBoolean(ACTIVE, false);
        boolean migrate = !prefs.getBoolean(MARKED, false);
        int[] sortedIds = ids.clone();
        Arrays.sort(sortedIds);
        String membership = Arrays.toString(sortedIds);
        boolean changed = !membership.equals(prefs.getString(PLACED, ""));
        if (first || changed || migrate) {
            HiroWidgetStatus.retain(app, sortedIds);
            // Persist a due deadline together with membership. A cold recovery after an
            // add/remove must not reuse a network-pending job for the former set of IDs.
            next = 0;
            prefs.edit().putBoolean(ACTIVE, true).putBoolean(MARKED, true).putString(PLACED, membership).remove(DISCOVER).remove(NEXT).apply();
            // Older releases may have a queued unmarked request and no record of a previously
            // skipped location check. A fixed-area widget never consumes this location request.
            HiroLiveArea.skipped(app);
            if (!first && (changed || migrate)) {
                HiroLiveRefreshWork.cancel(app);
                HiroLiveOfflineDraw.cancel(app);
            }
        }
        listen();
        long now = SystemClock.elapsedRealtime();
        if (!interactive(app)) {
            recordSleep();
            main.removeCallbacks(normal);
            // A nonwaking alarm can fire while the screen is off if the CPU is already awake.
            // If this process is then killed, the next screen-on has no registered listener.
            // Keep one ten-minute recovery deadline even after an off-screen delivery.
            if (alarmDelivered || armedFor == 0 || armedFor <= now) arm(now + INTERVAL);
            return;
        }
        boolean woke = asleep;
        if (woke) {
            saveAsleep(false);
            wakeAcknowledgementUntil = broadcastAwaitingPanel ? 0 : now + POWER_EVENT_SETTLE;
            broadcastAwaitingPanel = false;
        }
        boolean replace = first || changed || migrate || (woke && (offWorkCancelled || !delayedOff));
        offWorkCancelled = false;
        boolean immediate = first || changed || migrate || woke;
        if (immediate) {
            prefs.edit().remove(STARTED).apply();
        } else if (!prefs.contains(UNCONFIRMED)) {
            long started = prefs.getLong(STARTED, -1);
            // Small dispatch delays are normal. Preserve the planned slots instead of
            // adding that latency again on every cycle. A substantially delayed worker,
            // such as one just released by connectivity, gets a full interval to finish.
            if (started >= 0 && started <= now && next - started < MIN_SPACING) {
                next = Math.max(next, started + INTERVAL);
            }
        }
        if (immediate || next <= now) {
            // A late OS alarm can also deliver several minutes after its requested time.
            // Skip missed slots after a long suspension without firing a burst on resume.
            long slot = !immediate && next > 0 && now - next < MIN_SPACING ? next : now;
            long local = prefs.getLong(LOCAL, -1);
            if (immediate || local < 0 || local > now || now - local >= INTERVAL) {
                // Let cached observations age on screen even while WorkManager waits for a
                // validated connection. Network submission retries never turn into a redraw loop.
                HiroLiveOfflineDraw.enqueueIfNeeded(app, ids, replace);
                prefs.edit().putLong(LOCAL, slot).apply();
            }
            long request = ++submission;
            long priorDeadline = immediate ? 0 : prefs.getLong(UNCONFIRMED, 0);
            long regular = priorDeadline > now && priorDeadline - now <= INTERVAL ? priorDeadline : slot + INTERVAL;
            replace |= prefs.getBoolean(REPLACE_PENDING, false);
            // WorkManager returns before its database operation finishes. Record and arm a
            // short recovery first so process loss cannot leave a false ten-minute success.
            next = now + RETRY;
            prefs.edit().putLong(NEXT, next).putLong(UNCONFIRMED, regular)
                    .putBoolean(REPLACE_PENDING, replace).apply();
            arm(next);
            HiroWidgetStatus.due(app, ids);
            boolean accepted = HiroLiveRefreshWork.enqueue(app, ids, replace,
                    () -> submissionCommitted(request, regular), () -> submissionFailed(request));
            if (accepted && delayedOff) wakeAcknowledgementUntil = now + POWER_EVENT_SETTLE;
        }
        scheduleInProcess(Math.max(1, next - now));
        arm(next);
    }

    private void submissionCommitted(long request, long regular) {
        if (request != submission || asleep || !prefs.getBoolean(ACTIVE, false)) return;
        next = regular;
        prefs.edit().putLong(NEXT, next).remove(UNCONFIRMED).remove(REPLACE_PENDING).apply();
        // Recheck current power and membership before replacing the recovery alarm.
        scheduleReconcile();
    }

    private void submissionFailed(long request) {
        // WorkManager reports database submission failures through its returned future.
        // A late callback from a previous screen cycle or widget set is obsolete.
        if (request != submission || asleep || !prefs.getBoolean(ACTIVE, false)) return;
        next = SystemClock.elapsedRealtime() + RETRY;
        prefs.edit().putLong(NEXT, next).remove(STARTED).apply();
        scheduleReconcile();
    }

    private void recordSleep() {
        if (!asleep) {
            saveAsleep(true);
            wakeAcknowledgementUntil = 0;
        }
        if (!offWorkCancelled) {
            ++submission;
            HiroLiveRefreshWork.cancel(app);
            HiroLiveOfflineDraw.cancel(app);
            offWorkCancelled = true;
        }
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
            // Keep the deadline outside the process as well as on the main looper. Neither
            // alarm wakes a sleeping device. Use exact delivery only if already permitted.
            PendingIntent due = pending(0);
            try {
                if (alarms.canScheduleExactAlarms()) {
                    alarms.setExact(AlarmManager.ELAPSED_REALTIME, trigger, due);
                    armedFor = trigger;
                    return;
                }
            } catch (SecurityException denied) {
                // Access can be revoked between the check and the call.
            }
            alarms.setWindow(AlarmManager.ELAPSED_REALTIME, trigger, INTERVAL, due);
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
        ++submission;
        if (prefs.getBoolean(ACTIVE, false) || prefs.getBoolean(DISCOVER, false) || armedFor != 0) {
            HiroWidgetStatus.retain(app, new int[0]);
            PendingIntent old = pending(PendingIntent.FLAG_NO_CREATE);
            if (old != null) {
                if (alarms != null) alarms.cancel(old);
                old.cancel();
            }
            HiroLiveRefreshWork.cancel(app);
            HiroLiveOfflineDraw.cancel(app);
            SharedPreferences.Editor edit = prefs.edit().remove(ACTIVE).remove(PLACED).remove(DISCOVER)
                    .remove(NEXT).remove(ASLEEP).remove(STARTED).remove(LOCAL)
                    .remove(EMPTY_SINCE).remove(UNCONFIRMED).remove(REPLACE_PENDING).remove(REPHASED);
            HiroLiveArea.reset(edit);
            edit.apply();
        }
        disabled = false;
        next = 0;
        armedFor = 0;
        asleep = false;
        offWorkCancelled = false;
        delayedOff = false;
        wakeAcknowledgementUntil = 0;
        broadcastAwaitingPanel = false;
    }
}

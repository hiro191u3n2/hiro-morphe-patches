package app.hiro.clock;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.provider.Settings;
import java.util.Locale;

/** One persisted duration timer. Elapsed time includes sleep and survives wall-clock changes. */
final class Countdown {
    static final String ID = "countdown";
    static final long MAX_DURATION = (100L * 3600 - 1) * 1000;
    static final int IDLE = 0, RUNNING = 1, PAUSED = 2, RINGING = 3;
    boolean vibrate;
    int phase, boot;
    long duration, remaining, deadline, wallDeadline, generation, ringing, soundSince;

    private static SharedPreferences prefs(Context c) {
        return c.createDeviceProtectedStorageContext().getSharedPreferences("countdown", Context.MODE_PRIVATE);
    }

    static Countdown read(Context c) {
        SharedPreferences p = prefs(c);
        Countdown t = new Countdown();
        t.vibrate = p.getBoolean("vibrate", true);
        t.phase = p.getInt("phase", IDLE);
        t.duration = p.getLong("duration", 0);
        t.remaining = p.getLong("remaining", 0);
        t.deadline = p.getLong("deadline", 0);
        t.wallDeadline = p.getLong("wallDeadline", 0);
        t.generation = p.getLong("generation", 0);
        t.ringing = p.getLong("ringing", 0);
        t.soundSince = p.getLong("soundSince", 0);
        t.boot = p.getInt("boot", -1);
        return t;
    }

    static void setVibration(Context c, boolean enabled) {
        prefs(c).edit().putBoolean("vibrate", enabled).apply();
        Timetable.notifyScreens(c, true);
    }

    private void save(Context c) {
        prefs(c).edit().putInt("phase", phase).putLong("duration", duration)
            .putLong("remaining", remaining).putLong("deadline", deadline)
            .putLong("wallDeadline", wallDeadline).putLong("generation", generation)
            .putLong("ringing", ringing).putLong("soundSince", soundSince).putInt("boot", boot).commit();
        CountdownOverlay.sync(c, this);
    }

    static String format(long millis) {
        long s = (Math.max(0, millis) + 999) / 1000;
        return String.format(Locale.ROOT, "%02d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
    }

    long left() {
        return phase == RUNNING ? Math.max(0, deadline - SystemClock.elapsedRealtime()) : remaining;
    }

    static int bootCount(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
    }

    Intent alarmIntent(Context c) {
        return Timetable.identity(c, RingService.class, Timetable.FIRE, ID, generation);
    }

    private void schedule(Context c) {
        PendingIntent op = PendingIntent.getForegroundService(c, 0, alarmIntent(c), Timetable.FLAGS);
        // Keep elapsed time authoritative, but wake as a user-set alarm even in deep idle.
        long trigger=System.currentTimeMillis()+Math.max(0,deadline-SystemClock.elapsedRealtime());
        PendingIntent show=PendingIntent.getActivity(c,0,TimerSettingsActivity.open(c),Timetable.FLAGS);
        c.getSystemService(AlarmManager.class).setAlarmClock(new AlarmManager.AlarmClockInfo(trigger,show),op);
    }

    private void cancel(Context c, Intent intent) {
        PendingIntent op = PendingIntent.getForegroundService(c, 0, intent,
            PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (op != null) {
            c.getSystemService(AlarmManager.class).cancel(op);
            op.cancel();
        }
    }

    boolean start(Context c, long millis) {
        if (phase == PAUSED) millis = remaining;
        else if (phase != IDLE || millis < 1000 || millis > MAX_DURATION) return false;
        return scheduleRun(c, millis, phase == IDLE ? millis : duration);
    }

    boolean restart(Context c, long millis) {
        if ((phase != RUNNING && phase != PAUSED) || millis < 1000 || millis > MAX_DURATION) return false;
        return scheduleRun(c, millis, millis);
    }

    private boolean scheduleRun(Context c, long millis, long fullDuration) {
        Intent previous = phase == RUNNING ? alarmIntent(c) : null;
        duration = fullDuration;
        phase = RUNNING;
        remaining = millis;
        deadline = SystemClock.elapsedRealtime() + millis;
        wallDeadline = System.currentTimeMillis() + millis;
        boot = bootCount(c);
        generation++;
        schedule(c);
        save(c);
        if (previous != null) cancel(c, previous);
        Timetable.notifyScreens(c,true);
        return true;
    }

    void pause(Context c) {
        if (phase != RUNNING) return;
        long left = left();
        if (left == 0) { c.startForegroundService(alarmIntent(c)); return; }
        remaining = left;
        phase = PAUSED;
        save(c);
        cancel(c, alarmIntent(c));
        Timetable.notifyScreens(c,true);
    }

    void reset(Context c) {
        if (phase == RINGING) return;
        boolean scheduled = phase == RUNNING;
        if (phase == IDLE) duration = 0;
        phase = IDLE;
        remaining = duration;
        save(c);
        if (scheduled) cancel(c, alarmIntent(c));
        Timetable.notifyScreens(c,true);
    }

    boolean fire(Context c, long token, long now) {
        if (phase != RUNNING || generation != token) return false;
        if (left() > 0) {
            try { schedule(c); }
            catch (SecurityException | IllegalStateException refused) {
                android.util.Log.w("Countdown","Early delivery, re-registration deferred",refused);
                Reconcile.retryLater(c);
            }
            return false;
        }
        long late = Math.max(0, SystemClock.elapsedRealtime() - deadline);
        if (late >= Timetable.MAX_RING) { reset(c); return false; }
        phase = RINGING;
        remaining = 0;
        wallDeadline = now - late;
        ringing = generation;
        soundSince = RingService.speakerBusy() ? Alarm.WAITING_FOR_SPEAKER : wallDeadline;
        save(c);
        cancel(c, alarmIntent(c));
        Timetable.notifyScreens(c,true);
        return true;
    }

    Alarm ringingAlarm() {
        if (phase != RINGING) return null;
        Alarm a = new Alarm(ID);
        a.ringing = ringing;
        // Older releases used the wall-clock time as the stop token.
        a.timerFiredAt = ringing == generation ? wallDeadline : ringing;
        a.soundSince = soundSince;
        a.vibrate = vibrate;
        return a;
    }

    void beginQueuedSound(Context c, long now) {
        soundSince = now;
        prefs(c).edit().putLong("soundSince", now).commit();
    }

    boolean dismiss(Context c, long stamp) {
        if (phase != RINGING || ringing != stamp || stamp <= 0) return false;
        phase = IDLE;
        ringing = 0;
        remaining = duration;
        save(c);
        c.getSystemService(android.app.NotificationManager.class).cancel(TimerNotifications.FINISHED_ID);
        Timetable.notifyScreens(c,true);
        return true;
    }

    void reconcile(Context c, String action) {
        long now = System.currentTimeMillis(), elapsed = SystemClock.elapsedRealtime();
        if (phase == RINGING) {
            if (RingService.instance != null) return;
            Alarm alarm = ringingAlarm();
            if (!Timetable.canResumeSound(c, alarm, now)) { dismiss(c, ringing); return; }
            Reconcile.resumeRinging(c, PendingIntent.getActivity(c, 0, TimerSettingsActivity.open(c), Timetable.FLAGS));
            return;
        } else if (phase == RUNNING) {
            int currentBoot = bootCount(c);
            boolean reboot = boot != currentBoot || (currentBoot < 0 &&
                (Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action) || Intent.ACTION_BOOT_COMPLETED.equals(action)));
            if (reboot) deadline = elapsed + Math.min(duration, wallDeadline - now);
        } else return;
        if (elapsed - deadline >= Timetable.MAX_RING) { reset(c); return; }
        boot = bootCount(c);
        wallDeadline = now + (deadline - elapsed);
        schedule(c);
        save(c);
    }
}

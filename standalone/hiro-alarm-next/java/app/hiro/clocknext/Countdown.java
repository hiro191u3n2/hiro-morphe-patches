package app.hiro.clocknext;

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
    private static boolean retryOccurrenceWrite;
    private static Alarm pendingSoundWindow;
    boolean bootConversionPending;
    boolean vibrate, wakeScreen;
    int phase, boot;
    long duration, remaining, deadline, wallDeadline, generation, ringing, soundSince, soundDeadline, waitUntil, waitWindow;

    private static SharedPreferences prefs(Context c) {
        return c.createDeviceProtectedStorageContext().getSharedPreferences("countdown", Context.MODE_PRIVATE);
    }

    private static long number(java.util.Map<String,?> values,String key,long fallback) {
        Object value=values.get(key);
        return value instanceof Long || value instanceof Integer ? ((Number)value).longValue() : fallback;
    }

    static Countdown read(Context c) {
        java.util.Map<String,?> values=prefs(c).getAll();
        Countdown t=new Countdown();
        t.vibrate=!Boolean.FALSE.equals(values.get("vibrate"));
        t.phase=(int)number(values,"phase",IDLE);
        if(t.phase==RINGING)t.wakeScreen=values.get("wakeScreen") instanceof Boolean?
            Boolean.TRUE.equals(values.get("wakeScreen")):AlarmScreenWake.asleep(c);
        t.duration=number(values,"duration",0);
        t.remaining=number(values,"remaining",t.duration);
        t.wallDeadline=number(values,"wallDeadline",0);
        t.deadline=number(values,"deadline",Long.MIN_VALUE);
        if(t.deadline==Long.MIN_VALUE){
            if(t.phase==RUNNING && t.wallDeadline>0)
                t.deadline=SystemClock.elapsedRealtime()+(t.wallDeadline-System.currentTimeMillis());
            else{
                t.deadline=0;
                if(t.phase==RUNNING)t.phase=IDLE;
            }
        }
        t.generation=number(values,"generation",0);
        t.ringing=number(values,"ringing",0);
        t.soundSince=number(values,"soundSince",0);
        t.waitUntil=number(values,"waitUntil",0);
        t.waitWindow=number(values,"waitWindow",0);
        t.soundDeadline=number(values,"soundDeadline",0);
        t.boot=(int)number(values,"boot",-1);
        if(t.phase==RINGING && t.ringing<=0){
            t.ringing=t.generation>0?t.generation:t.wallDeadline;
            if(t.ringing<=0)t.phase=IDLE;
        }
        if(t.phase< IDLE || t.phase>RINGING)t.phase=IDLE;
        t.duration=Math.max(0,Math.min(MAX_DURATION,t.duration));
        t.remaining=Math.max(0,Math.min(t.duration,t.remaining));
        if(t.phase==PAUSED && t.remaining==0)t.phase=IDLE;
        return t;
    }

    static void setVibration(Context c, boolean enabled) {
        prefs(c).edit().putBoolean("vibrate", enabled).apply();
        Timetable.notifyScreens(c, true);
    }

    private boolean write(Context c) {
        return prefs(c).edit().putInt("phase", phase).putBoolean("wakeScreen",wakeScreen).putLong("duration", duration)
            .putLong("remaining", remaining).putLong("deadline", deadline)
            .putLong("wallDeadline", wallDeadline).putLong("generation", generation)
            .putLong("ringing", ringing).putLong("waitUntil",waitUntil).putLong("waitWindow",waitWindow).putLong("soundSince", soundSince).putLong("soundDeadline", soundDeadline).putInt("boot", boot).commit();
    }

    private boolean saveOccurrence(Context c) {
        retryOccurrenceWrite=!write(c) && !write(c);
        if (retryOccurrenceWrite) {
            Reconcile.retryLater(c);
            // Android can change the in-process preferences even when disk commit fails.
            Countdown live=read(c);
            if (live.phase!=phase || live.generation!=generation || live.ringing!=ringing) return false;
        }
        CountdownOverlay.sync(c, this);
        return true;
    }

    static String format(long millis) {
        long s = (Math.max(0, millis) + 999) / 1000;
        return String.format(Locale.ROOT, "%02d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
    }

    long left() {
        return phase == RUNNING ? Math.max(0, deadline - SystemClock.elapsedRealtime()) : remaining;
    }

    static int bootCount(Context c) {
        try { return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, -1); }
        catch (RuntimeException unavailable) { return -1; }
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
        if (phase != RUNNING && phase != PAUSED) return false;
        if (phase == RUNNING && left() == 0) { requestExpiry(c); return false; }
        if (millis < 1000 || millis > MAX_DURATION) return false;
        return scheduleRun(c, millis, millis);
    }

    private boolean scheduleRun(Context c, long millis, long fullDuration) {
        Countdown backup=read(c);
        Intent previous = phase == RUNNING ? alarmIntent(c) : null;
        duration = fullDuration;
        phase = RUNNING;
        remaining = millis;
        deadline = SystemClock.elapsedRealtime() + millis;
        wallDeadline = System.currentTimeMillis() + millis;
        boot = bootCount(c);
        generation=generation<0 || generation==Long.MAX_VALUE?Math.max(1,System.currentTimeMillis()):generation+1;
        schedule(c);
        if(!write(c)){
            backup.write(c);
            cancel(c,alarmIntent(c));
            throw new IllegalStateException("カウントダウンを保存できませんでした");
        }
        if (previous != null) cancel(c, previous);
        CountdownOverlay.sync(c,this);
        Timetable.notifyScreens(c,true);
        return true;
    }

    boolean pause(Context c) {
        if (phase != RUNNING) return false;
        long left = left();
        if (left == 0) { requestExpiry(c); return true; }
        return stopCounting(c, PAUSED, duration, left);
    }

    boolean reset(Context c) {
        if (phase == RINGING) return false;
        long restoredDuration = phase == IDLE ? 0 : duration;
        return stopCounting(c, IDLE, restoredDuration, restoredDuration);
    }

    private boolean stopCounting(Context c, int newPhase, long newDuration, long newRemaining) {
        SharedPreferences storage=prefs(c);
        if (!storage.edit().putInt("phase",newPhase).putLong("duration",newDuration)
                .putLong("remaining",newRemaining).commit()) {
            // A failed commit may already have changed the in-process preferences.
            storage.edit().putInt("phase",phase).putLong("duration",duration).putLong("remaining",remaining).commit();
            return false;
        }
        boolean scheduled=phase==RUNNING;
        phase=newPhase;duration=newDuration;remaining=newRemaining;
        if (scheduled) cancel(c,alarmIntent(c));
        CountdownOverlay.sync(c,this);
        Timetable.notifyScreens(c,true);
        return true;
    }

    void requestExpiry(Context c) {
        Countdown active=read(c);
        if(active.phase!=RUNNING || active.generation!=generation || active.left()>0)return;
        try { c.startForegroundService(active.alarmIntent(c)); }
        catch (IllegalStateException | SecurityException background) {
            // The page can lose foreground eligibility between its last tick and this request.
            active.rearm(c);
        }
    }

    private void rearm(Context c) {
        try { schedule(c); }
        catch (SecurityException | IllegalStateException refused) {
            android.util.Log.w("Countdown","Expiry registration deferred",refused);
            Reconcile.retryLater(c);
        }
    }

    boolean fire(Context c, long token, long now) {
        if (phase != RUNNING || generation != token) return false;
        if (left() > 0) {
            rearm(c);
            return false;
        }
        long late = Math.max(0, SystemClock.elapsedRealtime() - deadline);
        if (late >= Timetable.MAX_RING) {
            if(!reset(c))Reconcile.retryLater(c);
            return false;
        }
        phase = RINGING;
        wakeScreen = AlarmScreenWake.asleep(c);
        remaining = 0;
        wallDeadline = now - late;
        ringing = generation;
        Alarm occurrence=ringingAlarm();
        RingService.prepareDelivery(c,occurrence,now,now);
        copySoundWindow(occurrence);
        if (!saveOccurrence(c)) return false;
        cancel(c, alarmIntent(c));
        Timetable.notifyScreens(c,true);
        return true;
    }

    Alarm ringingAlarm() {
        if (phase != RINGING) return null;
        Alarm a = new Alarm(ID);
        a.ringing = ringing;
        // Older releases used the wall-clock time as the stop token.
        a.firedWall = ringing == generation ? wallDeadline : ringing;
        a.waitUntil = waitUntil;
        a.waitWindow = waitWindow;
        a.soundSince = soundSince;
        a.soundDeadline = soundDeadline;
        a.soundBoot = boot;
        a.vibrate = vibrate;
        a.wakeScreen = wakeScreen;
        return a;
    }

    private void copySoundWindow(Alarm timer){
        soundSince=timer.soundSince;waitWindow=timer.waitWindow;
        soundDeadline=timer.soundDeadline;waitUntil=timer.waitUntil;boot=timer.soundBoot;
    }

    static void updateWait(Context c,Alarm timer){
        if(writeSoundWindow(c,timer) || writeSoundWindow(c,timer)){
            pendingSoundWindow=null;
        }else{
            pendingSoundWindow=timer;
            Reconcile.retryLater(c);
        }
    }

    private static boolean writeSoundWindow(Context c,Alarm timer){
        return prefs(c).edit().putLong("soundSince",timer.soundSince).putLong("waitUntil",timer.waitUntil).putLong("waitWindow",timer.waitWindow).putLong("soundDeadline",timer.soundDeadline)
            .putInt("boot",timer.soundBoot).commit();
    }

    void beginQueuedSound(Context c, long now) {
        soundSince = now;
        soundDeadline = SystemClock.elapsedRealtime() + Timetable.MAX_RING;
        boot = bootCount(c);
        waitUntil=0;waitWindow=0;
        updateWait(c,ringingAlarm());
    }

    boolean dismiss(Context c, long stamp) {
        if (phase != RINGING || ringing != stamp || stamp <= 0) return false;
        phase = IDLE;
        ringing = 0;
        remaining = duration;
        if (!saveOccurrence(c)) return false;
        c.getSystemService(android.app.NotificationManager.class).cancel(TimerNotifications.FINISHED_ID);
        Timetable.notifyScreens(c,true);
        return true;
    }

    void reconcile(Context c, String action) {
        boolean bootBroadcast=Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action) || Intent.ACTION_BOOT_COMPLETED.equals(action);
        bootConversionPending=phase==RUNNING && bootBroadcast;
        if (retryOccurrenceWrite) {
            // Persist the current state, including any replacement started before the retry.
            if (!read(c).write(c)) throw new IllegalStateException("カウントダウンの保存を再試行します");
            retryOccurrenceWrite=false;
        }
        if(pendingSoundWindow!=null){
            if(phase==RINGING && ringing==pendingSoundWindow.ringing){
                if(!writeSoundWindow(c,pendingSoundWindow))throw new IllegalStateException("タイマーの鳴動時間を再保存します");
                copySoundWindow(pendingSoundWindow);
            }
            pendingSoundWindow=null;
        }
        long now = System.currentTimeMillis(), elapsed = SystemClock.elapsedRealtime();
        if (phase == RINGING) {
            Alarm alarm = ringingAlarm();
            if(alarm.updateSoundWallTime(c,now,action)){
                copySoundWindow(alarm);
                updateWait(c,alarm);
                if(pendingSoundWindow!=null)throw new IllegalStateException("タイマーの鳴動時間を再保存します");
            }
            if (RingService.instance != null) return;
            if (!Timetable.canResumeSound(c, alarm, now)) { dismiss(c, ringing); return; }
            Reconcile.resumeRinging(c, PendingIntent.getActivity(c, 0, TimerSettingsActivity.open(c), Timetable.FLAGS));
            return;
        } else if (phase == RUNNING) {
            int currentBoot = bootCount(c);
            // A missing boot counter alone isn't a restart. A clock adjustment must not
            // discard elapsed time when the settings provider is temporarily unavailable.
            boolean reboot = boot >= 0 && currentBoot >= 0 ? boot != currentBoot :
                    bootBroadcast || elapsed < deadline - remaining;
            if (reboot) deadline = elapsed + Math.min(remaining, wallDeadline - now);
            if (reboot || currentBoot >= 0) boot = currentBoot;
        } else return;
        if (elapsed - deadline >= Timetable.MAX_RING) {
            if(!reset(c))throw new IllegalStateException("期限切れのカウントダウンを保存できませんでした");
            return;
        }
        wallDeadline = now + (deadline - elapsed);
        remaining = Math.max(0,deadline-elapsed);
        // Keep this boot's elapsed deadline even if Android temporarily refuses the
        // reservation and the wall clock changes again before the next attempt.
        if (!write(c) && !write(c)) throw new IllegalStateException("カウントダウンの復元を保存できませんでした");
        bootConversionPending=false;
        schedule(c);
        CountdownOverlay.sync(c,this);
    }
}

package app.hiro.clocknext;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.*;
public final class Reconcile extends BroadcastReceiver {
    private static final String OLD_MINUTE_TICK = "app.hiro.clocknext.TIMER_STATUS_ICON";

    private static Context restoredApplication;
    private static final String RETRY_ACTION="retryAlarmRestoreAction";
    private static final String RETRY_TIMER_STATE="retryCountdownState";
    private static final String LOCKED_BOOT_ELAPSED="lockedBootRestoreElapsed";
    private static final String LOCKED_BOOT_COUNT="lockedBootRestoreCount";
    private static final String SYSTEM_RETRY="app.hiro.clocknext.RETRY_RESERVATIONS";
    private static long systemRetryAt;
    static final String RESUME_RINGING="app.hiro.clocknext.RESUME_RINGING";
    private static final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
    private static final long FIRST_RETRY=5000;
    private static long retryDelay=FIRST_RETRY;
    private static Runnable pendingRetry;

    // All interrupted occurrences share one wake-up. The service reads current state on delivery.
    static void resumeRinging(Context c,PendingIntent show){
        PendingIntent operation=PendingIntent.getForegroundService(c,0,
            new Intent(c,RingService.class).setAction(RESUME_RINGING),Timetable.FLAGS);
        AlarmManager.AlarmClockInfo wake=new AlarmManager.AlarmClockInfo(System.currentTimeMillis(),show);
        c.getSystemService(AlarmManager.class).setAlarmClock(wake,operation);
    }
    private static PendingIntent systemRetry(Context c,int flags){
        return PendingIntent.getBroadcast(c,0,new Intent(c,Reconcile.class).setAction(SYSTEM_RETRY),flags);
    }
    static void retryLater(Context c){
        restoredApplication=null;
        long now=android.os.SystemClock.elapsedRealtime();
        if(systemRetryAt==0 || (pendingRetry==null && systemRetryAt<=now))systemRetryAt=now+retryDelay;
        // Reuse the intent and deadline. A retry that has already left Android's queue
        // must not prevent another failed write from registering its recovery wake-up.
        try{
            c.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                systemRetryAt,systemRetry(c,Timetable.FLAGS));
        }catch(SecurityException | IllegalStateException refused){
            android.util.Log.w("Reconcile","System retry unavailable",refused);
        }
        if(pendingRetry!=null)return;
        Context app=c.getApplicationContext();
        pendingRetry=()->{pendingRetry=null;onOpen(app);};
        handler.postDelayed(pendingRetry,retryDelay);
        retryDelay=Math.min(300_000,retryDelay*2);
    }
    static void onOpen(Context c){
        if(RingService.instance==null)new AlarmVolume(c).restore();
        if(restoredApplication!=c.getApplicationContext())restore(c,null);
    }
    static void restore(Context c,String action){
        android.content.SharedPreferences prefs=Timetable.prefs(c);
        if(prefs.contains("lastMusicFailure"))prefs.edit().remove("lastMusicFailure").apply();
        RingService.migrateLegacyQueue(c);
        Countdown timer=Countdown.read(c);
        String timerState=timer.generation+"/"+timer.phase+"/"+timer.deadline;
        // Only the same countdown whose boot conversion could not be written can
        // need the original broadcast again. Other alarms already have current state.
        String timerAction=action;
        if(action==null && timerState.equals(Timetable.string(c,RETRY_TIMER_STATE,null)))
            timerAction=Timetable.string(c,RETRY_ACTION,null);
        boolean timerReady=true;
        try{timer.reconcile(c,timerAction);}
        catch(SecurityException | IllegalStateException refused){
            timerReady=false;android.util.Log.w("Reconcile","Countdown re-registration deferred",refused);
        }
        if(!timerReady && timer.bootConversionPending){
            prefs.edit().putString(RETRY_ACTION,timerAction).putString(RETRY_TIMER_STATE,timerState).apply();
        }else if(prefs.contains(RETRY_ACTION) || prefs.contains(RETRY_TIMER_STATE)){
            prefs.edit().remove(RETRY_ACTION).remove(RETRY_TIMER_STATE).apply();
        }
        boolean restored=Timetable.reconcile(c,action) && timerReady;
        restoredApplication=restored?c.getApplicationContext():null;
        if(restored){
            if(pendingRetry!=null){handler.removeCallbacks(pendingRetry);pendingRetry=null;}
            retryDelay=FIRST_RETRY;
            systemRetryAt=0;
            PendingIntent retry=systemRetry(c,PendingIntent.FLAG_NO_CREATE|PendingIntent.FLAG_IMMUTABLE);
            if(retry!=null){c.getSystemService(AlarmManager.class).cancel(retry);retry.cancel();}
        }else retryLater(c);
    }

    @Override public void onReceive(Context c,Intent i){
        String action=i.getAction();
        if (OLD_MINUTE_TICK.equals(action)) return;
        if(SYSTEM_RETRY.equals(action)){
            systemRetryAt=0;
            onOpen(c);
            return;
        }
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            // Remove any v1.0.18 notification and minute alarm without touching the expiry alarm.
            c.getSystemService(NotificationManager.class).cancel(731);
            PendingIntent tick = PendingIntent.getBroadcast(c, 0, new Intent(c, Reconcile.class).setAction(OLD_MINUTE_TICK),
                    PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
            if (tick != null) {
                c.getSystemService(AlarmManager.class).cancel(tick);
                tick.cancel();
            }
            Timetable.prefs(c).edit().remove("timer_status_icon").remove("lastScreenWake").apply();
        }
        if(RingService.instance==null)new AlarmVolume(c).restore();
        boolean lockedBoot=Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action);
        boolean unlockedBoot=Intent.ACTION_BOOT_COMPLETED.equals(action);
        if(!lockedBoot && !unlockedBoot){restore(c,action);return;}
        android.content.SharedPreferences prefs=Timetable.prefs(c);
        int boot=Countdown.bootCount(c);
        long elapsed=android.os.SystemClock.elapsedRealtime();
        // Direct-boot-aware clocks already switched to this boot's elapsed clock while
        // locked. The first unlock is a second opportunity to register, not a second reboot.
        if(unlockedBoot && restoredWhileLocked(prefs,boot,elapsed))action=null;
        restore(c,action);
        if(lockedBoot)prefs.edit().putLong(LOCKED_BOOT_ELAPSED,elapsed).putInt(LOCKED_BOOT_COUNT,boot).commit();
        else if(prefs.contains(LOCKED_BOOT_ELAPSED))
            prefs.edit().remove(LOCKED_BOOT_ELAPSED).remove(LOCKED_BOOT_COUNT).apply();
    }
    private static boolean restoredWhileLocked(SharedPreferences prefs,int boot,long elapsed){
        try{
            long anchor=prefs.getLong(LOCKED_BOOT_ELAPSED,-1);
            int previous=prefs.getInt(LOCKED_BOOT_COUNT,-1);
            return anchor>=0 && elapsed>=anchor && (previous<0 || boot<0 || previous==boot);
        }catch(ClassCastException damaged){return false;}
    }
}

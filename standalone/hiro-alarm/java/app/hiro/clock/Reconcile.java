package app.hiro.clock;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.*;
public final class Reconcile extends BroadcastReceiver {
    private static final String OLD_MINUTE_TICK = "app.hiro.clock.TIMER_STATUS_ICON";

    private static Context restoredApplication;
    private static final String RETRY_ACTION="retryAlarmRestoreAction";
    static final String RESUME_RINGING="app.hiro.clock.RESUME_RINGING";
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
    static void retryLater(Context c){
        restoredApplication=null;
        if(pendingRetry!=null)return;
        Context app=c.getApplicationContext();
        pendingRetry=()->{pendingRetry=null;onOpen(app);};
        handler.postDelayed(pendingRetry,retryDelay);
        retryDelay=Math.min(300_000,retryDelay*2);
    }
    static void onOpen(Context c){
        if(RingService.instance==null)new AlarmVolume(c).restore();
        if(restoredApplication!=c.getApplicationContext())restore(c,Timetable.prefs(c).getString(RETRY_ACTION,null));
    }
    private static void restore(Context c,String action){
        android.content.SharedPreferences prefs=Timetable.prefs(c);
        if(prefs.contains("lastMusicFailure"))prefs.edit().remove("lastMusicFailure").apply();
        boolean timerReady=true;
        try{Countdown.read(c).reconcile(c,action);}
        catch(SecurityException | IllegalStateException refused){
            timerReady=false;android.util.Log.w("Reconcile","Countdown re-registration deferred",refused);
        }
        boolean restored=Timetable.reconcile(c,action) && timerReady;
        restoredApplication=restored?c.getApplicationContext():null;
        if(restored){
            if(pendingRetry!=null){handler.removeCallbacks(pendingRetry);pendingRetry=null;}
            retryDelay=FIRST_RETRY;
            if(prefs.contains(RETRY_ACTION))prefs.edit().remove(RETRY_ACTION).apply();
        }else{
            if(action!=null)prefs.edit().putString(RETRY_ACTION,action).apply();
            retryLater(c);
        }
    }

    @Override public void onReceive(Context c,Intent i){
        String action=i.getAction();
        if (OLD_MINUTE_TICK.equals(action)) return;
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
        restore(c,action);
    }
}

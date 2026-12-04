package app.hiro.clock;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.*;
public final class Reconcile extends BroadcastReceiver {
    private static final String OLD_MINUTE_TICK = "app.hiro.clock.TIMER_STATUS_ICON";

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
        Countdown.read(c).reconcile(c,action);
        Timetable.reconcile(c,Intent.ACTION_TIME_CHANGED.equals(action)||Intent.ACTION_TIMEZONE_CHANGED.equals(action));
    }
}

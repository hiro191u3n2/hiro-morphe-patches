package app.hiro.clock;
import android.content.*;
public final class Reconcile extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i){
        String action=i.getAction();
        if (TimerStatusIcon.UPDATE.equals(action)) {
            TimerNotifications.refreshStatusIcon(c);
            return;
        }
        if(RingService.instance==null)new AlarmVolume(c).restore();
        Countdown.read(c).reconcile(c,action);
        Timetable.reconcile(c,Intent.ACTION_TIME_CHANGED.equals(action)||Intent.ACTION_TIMEZONE_CHANGED.equals(action));
    }
}

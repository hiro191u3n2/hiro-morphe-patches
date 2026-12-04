package app.hiro.clock;
import android.content.*;
public final class Reconcile extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i){
        if(RingService.instance==null)new AlarmVolume(c).restore();
        String action=i.getAction();
        Countdown.read(c).reconcile(c,action);
        Timetable.reconcile(c,Intent.ACTION_TIME_CHANGED.equals(action)||Intent.ACTION_TIMEZONE_CHANGED.equals(action));
    }
}

package app.hiro.clock;

import android.app.*;
import android.content.*;
import android.net.Uri;
import java.time.*;
import java.util.*;
import org.json.JSONException;

final class Timetable {
    static final String FIRE="app.hiro.clock.FIRE", STOP="app.hiro.clock.STOP", SNOOZE="app.hiro.clock.SNOOZE";
    static final long MAX_RING=15*60000L;
    static SharedPreferences prefs(Context c) {
        return c.createDeviceProtectedStorageContext().getSharedPreferences("alarms",Context.MODE_PRIVATE);
    }
    static Alarm load(Context c,String id) {
        String raw=prefs(c).getString("alarm."+id,null);
        if(raw==null)return null;
        try{return Alarm.decode(id,raw);}catch(JSONException e){return null;}
    }
    static Alarm occurrence(Context c,String id) {
        return Countdown.ID.equals(id)?Countdown.read(c).ringingAlarm():load(c,id);
    }
    static List<Alarm> all(Context c) {
        ArrayList<Alarm> list=new ArrayList<>();
        for(String k:prefs(c).getAll().keySet())if(k.startsWith("alarm.")){
            Alarm a=load(c,k.substring(6)); if(a!=null)list.add(a);
        }
        list.sort(Comparator.comparingInt((Alarm a)->a.hour*60+a.minute).thenComparing(a->a.id));return list;
    }
    static void store(Context c,Alarm a) {prefs(c).edit().putString("alarm."+a.id,a.encode()).commit();}
    static Intent identity(Context c,Class<?> cls,String action,String id,long stamp){
        Uri uri=new Uri.Builder().scheme("hiroalarm").authority("local").appendPath(id).appendPath(Long.toString(stamp)).build();
        return new Intent(c,cls).setAction(action).setData(uri).putExtra("id",id).putExtra("stamp",stamp);
    }
    static final int FLAGS=PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE;
    static PendingIntent editor(Context c,String id) {
        return PendingIntent.getActivity(c,0,identity(c,Editor.class,"edit",id,0),FLAGS);
    }
    static PendingIntent operation(Context c,Alarm a) {
        return PendingIntent.getForegroundService(c,0,identity(c,RingService.class,FIRE,a.id,a.due),FLAGS);
    }
    static void cancel(Context c,Alarm a){
        if(a.due!=0)cancel(c,a.id,a.due);
    }
    private static void cancel(Context c,String id,long stamp){
        PendingIntent op=PendingIntent.getForegroundService(c,0,identity(c,RingService.class,FIRE,id,stamp),
                PendingIntent.FLAG_NO_CREATE|PendingIntent.FLAG_IMMUTABLE);
        if(op!=null){c.getSystemService(AlarmManager.class).cancel(op);op.cancel();}
    }
    static void install(Context c,Alarm a) {
        if(a.enabled && a.due>0) {
            AlarmManager manager=c.getSystemService(AlarmManager.class);
            manager.setAlarmClock(new AlarmManager.AlarmClockInfo(a.due,editor(c,a.id)),operation(c,a));
        }
        store(c,a);
    }
    static boolean save(Context c,Alarm a) {
        Alarm previous=load(c,a.id);
        if(previous!=null && previous.enabled==a.enabled && previous.hour==a.hour &&
                previous.minute==a.minute && previous.days==a.days &&
                (!a.enabled || previous.ringing!=0 || previous.due!=0)){
            // Changing sound or vibration must not consume an occurrence or its next snooze.
            previous.playlist=a.playlist;previous.choice=a.choice;previous.vibrate=a.vibrate;
            store(c,previous);changed(c);return true;
        }
        a.ringing=0;a.soundSince=0;a.snoozeNumber=0;a.snoozeDeadline=0;
        a.due=a.enabled?a.next(Instant.now(),ZoneId.systemDefault()):0;
        try{
            install(c,a);
        }catch(SecurityException | IllegalStateException refused){
            android.util.Log.w("Timetable","Alarm registration refused",refused);
            android.widget.Toast.makeText(c,"アラームを予約できませんでした",android.widget.Toast.LENGTH_LONG).show();
            return false;
        }
        if(previous!=null && previous.due!=a.due)cancel(c,previous);
        changed(c);return true;
    }
    static void delete(Context c,Alarm a) {
        Alarm saved=load(c,a.id);if(saved!=null)cancel(c,saved);
        prefs(c).edit().remove("alarm."+a.id).commit();changed(c);
    }
    static boolean fire(Context c,String id,long stamp,long now){
        if(Countdown.ID.equals(id))return Countdown.read(c).fire(c,stamp,now);
        Alarm a=load(c,id);
        if(a==null||!a.enabled||stamp<=0||a.due!=stamp||a.ringing!=0)return false;
        if(a.snoozeNumber>0){
            long adjusted=snoozeDue(c,a);
            if(Math.abs(adjusted-stamp)>1000){
                // The old RTC intent can arrive before Android broadcasts its clock correction.
                scheduleSnooze(c,a,a.snoozeNumber,adjusted,now);
                if(a.due!=stamp)cancel(c,id,stamp);
                changed(c);return false;
            }
        }
        if(now+1000<stamp){install(c,a);return false;}
        if(a.snoozeNumber>0 && now-stamp>=Alarm.SNOOZE_RING){
            scheduleSnooze(c,a,a.snoozeNumber,stamp,now);changed(c);return false;
        }
        a.wakeScreen=AlarmScreenWake.asleep(c);
        a.due=0;a.ringing=stamp;
        a.soundSince=RingService.speakerBusy()?Alarm.WAITING_FOR_SPEAKER:
            (a.snoozeNumber==0 && now-stamp>=MAX_RING?now:stamp);
        store(c,a);changed(c);return true;
    }
    static boolean finish(Context c,String id,long stamp,boolean snooze,long now){
        if(Countdown.ID.equals(id))return !snooze && Countdown.read(c).dismiss(c,stamp);
        Alarm a=load(c,id); if(a==null||a.ringing!=stamp||stamp<=0)return false;
        scheduleSnooze(c,a,a.snoozeNumber+1,now+Alarm.SNOOZE_INTERVAL,now);
        changed(c);return true;
    }
    static void expire(Context c,Alarm a,long now){
        if(Countdown.ID.equals(a.id)){Countdown.read(c).dismiss(c,a.ringing);return;}
        Alarm live=load(c,a.id);
        if(live==null || live.ringing==0 || live.ringing!=a.ringing)return;
        // Keep an unanswered repeat on its original five-minute cadence.
        long last=live.snoozeNumber==0?now:live.soundStart();
        scheduleSnooze(c,live,live.snoozeNumber+1,last+Alarm.SNOOZE_INTERVAL,now);
        changed(c);
    }
    private static long snoozeDue(Context c,Alarm a){
        if(a.snoozeDeadline<=0 || a.snoozeBoot!=Countdown.bootCount(c))return a.due;
        return System.currentTimeMillis()+(a.snoozeDeadline-android.os.SystemClock.elapsedRealtime());
    }
    private static void scheduleSnooze(Context c,Alarm a,int number,long due,long now){
        a.ringing=0;a.soundSince=0;
        // After a reboot or delayed delivery skip elapsed slots, without playing them in a burst.
        long missed=now-due;
        if(missed>=Alarm.SNOOZE_RING){
            long skip=1+(missed-Alarm.SNOOZE_RING)/Alarm.SNOOZE_INTERVAL;
            number+=(int)Math.min(skip,Alarm.SNOOZE_LIMIT+1);
            due+=skip*Alarm.SNOOZE_INTERVAL;
        }
        if(number<=Alarm.SNOOZE_LIMIT){
            a.snoozeNumber=number;a.due=due;
            a.snoozeDeadline=android.os.SystemClock.elapsedRealtime()+(due-System.currentTimeMillis());
            a.snoozeBoot=Countdown.bootCount(c);
        }else{
            a.snoozeNumber=0;a.snoozeDeadline=0;a.enabled=a.days!=0;
            a.due=a.enabled?a.next(Instant.ofEpochMilli(now),ZoneId.systemDefault()):0;
        }
        install(c,a);
    }
    static boolean reconcile(Context c,String action){
        long now=System.currentTimeMillis();
        boolean restored=true;
        for(Alarm a:all(c)){
            try{reconcileAlarm(c,a,action,now);}
            catch(SecurityException | IllegalStateException refused){
                restored=false;android.util.Log.w("Timetable","Alarm re-registration deferred",refused);
            }
        }
        changed(c);return restored;
    }
    private static void reconcileAlarm(Context c,Alarm a,String action,long now){
        boolean zoneChange=Intent.ACTION_TIMEZONE_CHANGED.equals(action);
        boolean wallClockChange=zoneChange || Intent.ACTION_TIME_CHANGED.equals(action);
        if(!a.enabled)return;
        if(a.ringing!=0 && (RingService.active(a.id,a.ringing) ||
                (a.soundSince==Alarm.WAITING_FOR_SPEAKER && RingService.speakerBusy())))return;
        if(a.snoozeNumber>0){
            long due=a.ringing!=0?a.soundStart():a.due;
            if(a.ringing==0 && wallClockChange)due=snoozeDue(c,a);
            long old=a.due;
            scheduleSnooze(c,a,a.snoozeNumber,due,now);
            if(old!=0 && old!=a.due)cancel(c,a.id,old);
            return;
        }
        if(a.ringing!=0){
            long old=a.soundStart();a.ringing=0;a.soundSince=0;
            if(now>=old && now-old<MAX_RING){a.due=now+1000;install(c,a);return;}
            if(a.days==0){a.enabled=false;a.due=0;store(c,a);return;}
        }
        if(a.due>0 && a.due<=now && !zoneChange && (!wallClockChange || now-a.due<MAX_RING)){
            if(now-a.due<MAX_RING){install(c,a);return;}
            if(a.days==0){a.enabled=false;a.due=0;store(c,a);return;}
        }
        long old=a.due;
        if(wallClockChange || a.due<=now)a.due=a.next(Instant.ofEpochMilli(now),ZoneId.systemDefault());
        install(c,a);
        if(old!=0 && old!=a.due)cancel(c,a.id,old);
    }
    static void changed(Context c) {
        notifyScreens(c,false);
        try{AlarmWidget.refresh(c);}
        catch(RuntimeException hostError){android.util.Log.w("Timetable","Widget update deferred",hostError);}
    }
    static void notifyScreens(Context c,boolean countdownOnly) {
        RingService.postSync();
        c.sendBroadcast(new Intent("app.hiro.clock.CHANGED").putExtra(Countdown.ID,countdownOnly).setPackage(c.getPackageName()));
    }
}

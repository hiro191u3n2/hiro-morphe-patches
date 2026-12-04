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
        if(a.due!=0){
            PendingIntent op=operation(c,a);
            c.getSystemService(AlarmManager.class).cancel(op);op.cancel();
        }
    }
    static void install(Context c,Alarm a) {
        store(c,a);
        if(a.enabled && a.due>0) {
            AlarmManager manager=c.getSystemService(AlarmManager.class);
            manager.setAlarmClock(new AlarmManager.AlarmClockInfo(a.due,editor(c,a.id)),operation(c,a));
        }
    }
    static void save(Context c,Alarm a) {
        Alarm previous=load(c,a.id); if(previous!=null)cancel(c,previous);
        a.ringing=0;a.snoozed=false;
        a.due=a.enabled?a.next(Instant.now(),ZoneId.systemDefault()):0;
        install(c,a);changed(c);
    }
    static void delete(Context c,Alarm a) {
        cancel(c,a);prefs(c).edit().remove("alarm."+a.id).commit();changed(c);
    }
    static boolean fire(Context c,String id,long stamp,long now){
        if(Countdown.ID.equals(id))return Countdown.read(c).fire(c,stamp,now);
        Alarm a=load(c,id);
        if(a==null||!a.enabled||stamp<=0||a.due!=stamp||a.ringing!=0)return false;
        if(now+1000<stamp){install(c,a);return false;}
        a.due=0;a.ringing=stamp;a.snoozeMinutes=Alarm.DEFAULT_SNOOZE;store(c,a);changed(c);return true;
    }
    static boolean selectSnooze(Context c,String id,long stamp,int minutes){
        Alarm a=load(c,id);
        if(minutes<1 || minutes>Alarm.MAX_SNOOZE || stamp<=0 || a==null || a.ringing!=stamp)return false;
        if(a.snoozeMinutes!=minutes){
            a.snoozeMinutes=minutes;
            store(c,a);
            notifyScreens(c,false);
        }
        return true;
    }
    static boolean finish(Context c,String id,long stamp,boolean snooze,long now){
        if(Countdown.ID.equals(id))return !snooze && Countdown.read(c).dismiss(c,stamp);
        Alarm a=load(c,id); if(a==null||a.ringing!=stamp||stamp<=0)return false;
        a.ringing=0;a.snoozed=snooze;
        if(snooze)a.due=now+a.snoozeMinutes*60_000L;
        else {
            a.enabled=a.days!=0;
            a.due=a.enabled?a.next(Instant.ofEpochMilli(now),ZoneId.systemDefault()):0;
        }
        install(c,a);changed(c);return true;
    }
    static void reconcile(Context c,boolean wallClockChange){
        long now=System.currentTimeMillis();
        for(Alarm a:all(c)){
            if(!a.enabled)continue;
            if(a.ringing!=0){
                if(RingService.active(a.id,a.ringing))continue;
                long old=a.ringing;a.ringing=0;
                if(now>=old && now-old<MAX_RING){a.due=now+1000;install(c,a);continue;}
                if(a.days==0){a.enabled=false;a.due=0;store(c,a);continue;}
            }
            if(a.due>0 && a.due<=now && !wallClockChange){
                if(now-a.due<MAX_RING){a.due=now+1000;install(c,a);continue;}
                if(a.days==0){a.enabled=false;a.due=0;store(c,a);continue;}
            }
            if(wallClockChange && !a.snoozed || a.due<=now){
                cancel(c,a); a.due=a.next(Instant.ofEpochMilli(now),ZoneId.systemDefault());a.snoozed=false;
            }
            install(c,a);
        }
        changed(c);
    }
    static void changed(Context c) {
        AlarmWidget.refresh(c);
        notifyScreens(c,false);
    }
    static void notifyScreens(Context c,boolean countdownOnly) {
        RingService.postSync();
        c.sendBroadcast(new Intent("app.hiro.clock.CHANGED").putExtra(Countdown.ID,countdownOnly).setPackage(c.getPackageName()));
    }
}

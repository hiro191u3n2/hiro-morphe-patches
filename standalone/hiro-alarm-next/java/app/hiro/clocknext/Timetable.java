package app.hiro.clocknext;

import android.app.*;
import android.content.*;
import android.net.Uri;
import java.time.*;
import java.util.*;
import org.json.JSONException;

final class Timetable {
    static final String FIRE="app.hiro.clocknext.FIRE", STOP="app.hiro.clocknext.STOP", SNOOZE="app.hiro.clocknext.SNOOZE";
    static final long MAX_RING=15*60000L;
    static SharedPreferences prefs(Context c) {
        return c.createDeviceProtectedStorageContext().getSharedPreferences("alarms",Context.MODE_PRIVATE);
    }
    static boolean flag(Context c,String key,boolean fallback){
        try{return prefs(c).getBoolean(key,fallback);}
        catch(ClassCastException invalid){return fallback;}
    }
    static String string(Context c,String key,String fallback){
        try{return prefs(c).getString(key,fallback);}
        catch(ClassCastException invalid){return fallback;}
    }
    static Alarm load(Context c,String id) {
        try{return decode(id,prefs(c).getString("alarm."+id,null));}
        catch(ClassCastException invalidRecord){return null;}
    }
    private static Alarm decode(String id,Object raw){
        if(!(raw instanceof String))return null;
        try{return Alarm.decode(id,(String)raw);}catch(JSONException invalidRecord){return null;}
    }
    static Alarm occurrence(Context c,String id) {
        return Countdown.ID.equals(id)?Countdown.read(c).ringingAlarm():load(c,id);
    }
    static List<Alarm> all(Context c) {
        ArrayList<Alarm> list=new ArrayList<>();
        for(Map.Entry<String,?> entry:prefs(c).getAll().entrySet()){
            if(!entry.getKey().startsWith("alarm."))continue;
            Alarm a=decode(entry.getKey().substring(6),entry.getValue());
            if(a!=null)list.add(a);
        }
        list.sort(Comparator.comparingInt((Alarm a)->a.hour*60+a.minute).thenComparing(a->a.id));return list;
    }
    private static boolean alarmWritePending;
    static void store(Context c,Alarm a){store(c,a,false);}
    private static void store(Context c,Alarm a,boolean shareWake){
        SharedPreferences storage=prefs(c);
        String key="alarm."+a.id,value=a.encode();
        Map<String,String> peers=Collections.emptyMap();
        if(shareWake){
            // Record the original screen mode on the outstanding bookings themselves.
            // Their source may leave the speaker queue or be deleted before Android delivers them.
            peers=new HashMap<>();
            for(Alarm other:all(c)){
                if(other.id.equals(a.id) || !other.enabled || other.ringing!=0 ||
                        other.due!=a.firedAt() || other.sharedWakeSlot==other.due)continue;
                other.sharedWakeSlot=other.due;
                peers.put("alarm."+other.id,other.encode());
            }
        }
        // Commit the occurrence and peer hints together, including on a transient disk failure.
        for(int attempt=0;attempt<2;attempt++){
            SharedPreferences.Editor editor=storage.edit().putString(key,value);
            for(Map.Entry<String,String> peer:peers.entrySet())editor.putString(peer.getKey(),peer.getValue());
            if(editor.commit()){alarmWritePending=false;return;}
        }
        alarmWritePending=true;Reconcile.retryLater(c);
    }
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
    private static void register(Context c,Alarm a) {
        if(a.sharedWakeSlot!=a.due)a.sharedWakeSlot=0;
        if(a.enabled && a.due>0) {
            if(a.snoozeNumber==0 && a.due%60000==0){
                ZoneId zone=ZoneId.systemDefault();
                if(matchesLocalSlot(a,zone))a.bookedDay=Instant.ofEpochMilli(a.due).atZone(zone).toLocalDate().toEpochDay();
            }
            AlarmManager manager=c.getSystemService(AlarmManager.class);
            manager.setAlarmClock(new AlarmManager.AlarmClockInfo(a.due,editor(c,a.id)),operation(c,a));
        }
    }
    static void install(Context c,Alarm a){
        register(c,a);store(c,a);
    }
    private static boolean writeUserChange(Context c,String id,String change,String previous){
        String key="alarm."+id;
        SharedPreferences storage=prefs(c);
        if(storage.edit().putString(key,change).commit())return true;
        // commit() can update the in-process value even when the disk write failed.
        storage.edit().putString(key,previous).commit();
        android.widget.Toast.makeText(c,"アラームの変更を保存できませんでした",android.widget.Toast.LENGTH_LONG).show();
        return false;
    }
    private static boolean keepOccurrenceAfterWeekdayEdit(Alarm previous,int days,long now,ZoneId zone){
        long regular=previous.lastRegularSlot;
        if(previous.snoozeNumber==0 && previous.ringing==0){
            regular=previous.due;
            if(regular<=0 || regular>now || now-regular>=MAX_RING || !matchesBookedSlot(previous,zone))return false;
        }
        // The weekday belongs to the original regular occurrence, even for a snooze after midnight.
        if(regular<=0)return false;
        long day=previous.bookedDay!=Long.MIN_VALUE?previous.bookedDay:
            Instant.ofEpochMilli(regular).atZone(zone).toLocalDate().toEpochDay();
        int weekday=(int)Math.floorMod(day+3,7L); // 1970-01-01 was Thursday, index 3.
        return days==0 || (days & (1<<weekday))!=0;
    }
    static boolean save(Context c,Alarm a) {
        Alarm previous=load(c,a.id);
        String backup=previous==null?null:previous.encode();
        Instant now=Instant.now();
        ZoneId zone=ZoneId.systemDefault();
        if(previous!=null && previous.enabled==a.enabled && previous.hour==a.hour && previous.minute==a.minute &&
                (!a.enabled || previous.ringing!=0 || previous.due!=0) &&
                (previous.days==a.days || (a.enabled && keepOccurrenceAfterWeekdayEdit(previous,a.days,now.toEpochMilli(),zone)))){
            // Keep the delivered occurrence and any pending snoozes while updating the user's choices.
            if(previous.days!=a.days){previous.days=a.days;previous.switchRevision++;}
            previous.playlist=a.playlist;previous.choice=a.choice;previous.vibrate=a.vibrate;
            if(!writeUserChange(c,a.id,previous.encode(),backup))return false;
            changed(c);return true;
        }
        if(previous!=null){
            a.lastRingToken=Math.max(a.lastRingToken,previous.lastRingToken);
            a.switchRevision=previous.switchRevision+1;
        }
        a.lastRegularSlot=0;a.firedWall=0;a.sharedWakeSlot=0;
        a.ringing=0;a.soundSince=0;a.snoozeNumber=0;a.snoozeDeadline=0;
        a.due=a.enabled?a.next(now,zone):0;
        try{
            register(c,a);
        }catch(SecurityException | IllegalStateException refused){
            android.util.Log.w("Timetable","Alarm registration refused",refused);
            android.widget.Toast.makeText(c,"アラームを予約できませんでした",android.widget.Toast.LENGTH_LONG).show();
            return false;
        }
        if(!writeUserChange(c,a.id,a.encode(),backup)){
            if(previous==null || previous.due!=a.due)cancel(c,a);
            return false;
        }
        if(previous!=null && previous.due!=a.due)cancel(c,previous);
        changed(c);return true;
    }
    static boolean delete(Context c,Alarm a) {
        Alarm saved=load(c,a.id);
        if(saved==null)return true;
        if(!writeUserChange(c,a.id,null,saved.encode()))return false;
        cancel(c,saved);changed(c);return true;
    }
    private static boolean matchesLocalSlot(Alarm a,ZoneId zone){
        return a.next(Instant.ofEpochMilli(a.due-1),zone)==a.due;
    }
    private static boolean matchesBookedSlot(Alarm a,ZoneId zone){
        return matchesLocalSlot(a,zone) && (a.bookedDay==Long.MIN_VALUE ||
            a.bookedDay==Instant.ofEpochMilli(a.due).atZone(zone).toLocalDate().toEpochDay());
    }
    static boolean fire(Context c,String id,long stamp,long now){
        if(Countdown.ID.equals(id))return Countdown.read(c).fire(c,stamp,now);
        Alarm a=load(c,id);
        if(a==null||!a.enabled||stamp<=0||a.due!=stamp||a.ringing!=0)return false;
        if(a.snoozeNumber>0){
            long adjusted=rebaseSnoozeDue(c,a,now,false);
            if(Math.abs(adjusted-stamp)>1000){
                // The old RTC intent can arrive before Android broadcasts its clock correction.
                scheduleSnooze(c,a,a.snoozeNumber,adjusted,now);
                if(a.due!=stamp)cancel(c,id,stamp);
                changed(c);return false;
            }
        }
        if(a.snoozeNumber==0 && stamp%60000==0){
            ZoneId zone=ZoneId.systemDefault();
            if(!matchesBookedSlot(a,zone)){
                rebookMovedAlarm(c,a,zone,now);changed(c);return false;
            }
        }
        if(now+1000<stamp){installContinuation(c,a);return false;}
        if(a.snoozeNumber>0 && now-stamp>=Alarm.SNOOZE_RING){
            scheduleSnooze(c,a,a.snoozeNumber,stamp,now);changed(c);return false;
        }
        boolean dark=AlarmScreenWake.asleep(c),shared=a.sharedWakeSlot==stamp;
        a.wakeScreen=dark || (shared && TimerNotifications.lockedOrAsleep(c));
        a.sharedWakeSlot=0;
        if(a.snoozeNumber==0)a.lastRegularSlot=stamp;
        a.due=0;a.firedWall=stamp;
        a.ringing=Math.max(stamp,a.lastRingToken+1);
        a.lastRingToken=a.ringing;
        RingService.prepareDelivery(c,a,now,a.snoozeNumber==0?now:stamp);
        store(c,a,dark && !shared);changed(c);return true;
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
        continueAfterTimeout(c,live,now);
        changed(c);
    }
    private static boolean continueAfterTimeout(Context c,Alarm a,long now){
        long start=a.soundStart(c,now);
        long last=a.snoozeNumber==0?Math.min(now,start+MAX_RING):start;
        return scheduleSnooze(c,a,a.snoozeNumber+1,last+Alarm.SNOOZE_INTERVAL,now);
    }
    private static long rebaseSnoozeDue(Context c,Alarm a,long now,boolean bootBroadcast){
        int currentBoot=Countdown.bootCount(c);
        long elapsed=android.os.SystemClock.elapsedRealtime();
        boolean reboot=a.snoozeBoot>=0 && currentBoot>=0 ? a.snoozeBoot!=currentBoot :
            bootBroadcast || elapsed<a.snoozeDeadline-Alarm.SNOOZE_INTERVAL;
        if(reboot || currentBoot>=0)a.snoozeBoot=currentBoot;
        if(a.snoozeDeadline<=0 || reboot){
            // The previous boot's elapsed clock is gone. A wall-clock rollback cannot
            // make a pending five-minute snooze longer than a fresh one.
            return Math.min(a.due,now+Alarm.SNOOZE_INTERVAL);
        }
        return System.currentTimeMillis()+(a.snoozeDeadline-elapsed);
    }
    private static boolean scheduleSnooze(Context c,Alarm a,int number,long due,long now){
        // A new snooze needs a new boot reference. Rebooking the same one retains the
        // identity updated by rebaseSnoozeDue, even if the counter is temporarily hidden.
        if(number!=a.snoozeNumber)a.snoozeBoot=Countdown.bootCount(c);
        a.ringing=0;a.soundSince=0;
        // After a reboot or delayed delivery skip elapsed slots, without playing them in a burst.
        long endOfSeries=due+(Alarm.SNOOZE_LIMIT-number)*Alarm.SNOOZE_INTERVAL+Alarm.SNOOZE_RING;
        long missed=now-due;
        if(missed>=Alarm.SNOOZE_RING){
            long skip=1+(missed-Alarm.SNOOZE_RING)/Alarm.SNOOZE_INTERVAL;
            number+=(int)Math.min(skip,Alarm.SNOOZE_LIMIT+1);
            due+=skip*Alarm.SNOOZE_INTERVAL;
        }
        if(number<=Alarm.SNOOZE_LIMIT){
            a.snoozeNumber=number;a.due=due;
            a.snoozeDeadline=android.os.SystemClock.elapsedRealtime()+(due-System.currentTimeMillis());
        }else{
            a.snoozeNumber=0;a.snoozeDeadline=0;a.enabled=a.days!=0;
            if(!a.enabled)a.switchRevision++;
            // A previous day's snoozes can still be on disk when today's repeat is due.
            long from=Math.min(now,Math.max(endOfSeries-1,now-MAX_RING));
            a.due=a.enabled?a.next(Instant.ofEpochMilli(from),ZoneId.systemDefault()):0;
        }
        return installContinuation(c,a);
    }
    private static boolean installContinuation(Context c,Alarm a){
        try{install(c,a);return true;}
        catch(SecurityException | IllegalStateException refused){
            // Stopping is final even when the OS temporarily refuses the next reservation.
            store(c,a);
            android.util.Log.w("Timetable","Next alarm registration deferred",refused);
            Reconcile.retryLater(c);
            return false;
        }
    }
    static boolean canResumeSound(Context c,Alarm alarm,long now){
        if(alarm.soundSince!=Alarm.WAITING_FOR_SPEAKER)return alarm.soundAge(c,now)<alarm.ringDuration();
        if(alarm.waitUntil>0){
            return alarm.withinSpeakerWait(c,now);
        }else if(now-alarm.firedAt()<MAX_RING)return true;
        // A long queue may still have an audible owner, even across a process restart.
        List<Alarm> others=all(c);
        Alarm timer=Countdown.read(c).ringingAlarm();
        if(timer!=null)others.add(timer);
        for(Alarm other:others){
            if(other.ringing>0 && other.soundSince!=Alarm.WAITING_FOR_SPEAKER &&
                other.soundAge(c,now)<other.ringDuration())return true;
        }
        return false;
    }
    static boolean reconcile(Context c,String action){
        long now=System.currentTimeMillis();
        boolean restored=true;
        for(Alarm a:all(c)){
            try{restored &= reconcileAlarm(c,a,action,now);}
            catch(SecurityException | IllegalStateException refused){
                restored=false;android.util.Log.w("Timetable","Alarm re-registration deferred",refused);
            }
        }
        // A synchronous commit flushes the current preferences generation, including any
        // pending stop, without replaying a stale copy over later edits.
        if(alarmWritePending)alarmWritePending=!prefs(c).edit().commit();
        changed(c);return restored && !alarmWritePending;
    }
    static boolean reconcileAlarm(Context c,Alarm a,String action,long now){
        boolean zoneChange=Intent.ACTION_TIMEZONE_CHANGED.equals(action);
        boolean wallClockChange=zoneChange || Intent.ACTION_TIME_CHANGED.equals(action);
        if(!a.enabled)return true;
        if(a.ringing!=0){
            if(a.updateSoundWallTime(c,now,action))store(c,a);
            if(RingService.active(a.id,a.ringing) ||
                    (a.soundSince==Alarm.WAITING_FOR_SPEAKER && RingService.speakerBusy()))return true;
            if(!canResumeSound(c,a,now))return continueAfterTimeout(c,a,now);
            Reconcile.resumeRinging(c,editor(c,a.id));
            return true;
        }
        if(a.snoozeNumber>0){
            // A cold start may be our first opportunity to notice a wall-clock change.
            boolean bootBroadcast=Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action);
            long due=rebaseSnoozeDue(c,a,now,bootBroadcast);
            if(Math.abs(due-a.due)<=1000)due=a.due;
            long old=a.due;
            boolean registered=scheduleSnooze(c,a,a.snoozeNumber,due,now);
            if(old!=0 && old!=a.due)cancel(c,a.id,old);
            return registered;
        }
        ZoneId zone=ZoneId.systemDefault();
        // User-set times are whole minutes. Older versions could also store an immediate recovery wake.
        boolean calendarSlot=a.due>0 && a.due%60000==0;
        if(calendarSlot && !matchesBookedSlot(a,zone))return rebookMovedAlarm(c,a,zone,now);
        if(a.due>0 && a.due<=now){
            boolean dueLocally=calendarSlot || !zoneChange;
            if(dueLocally && now-a.due<MAX_RING){install(c,a);return true;}
            if(calendarSlot && now-a.due>=MAX_RING){
                long replacement=0;
                if(a.days==0){
                    // An unplayed one-shot can still be due in the second half of a clock overlap.
                    long later=Instant.ofEpochMilli(a.due).atZone(zone).withLaterOffsetAtOverlap().toInstant().toEpochMilli();
                    if(now-later<MAX_RING)replacement=later;
                }else{
                    // A shutdown can span several scheduled days, including a change to an equivalent zone.
                    long recent=a.next(Instant.ofEpochMilli(now-MAX_RING),zone);
                    if(recent<=now && (!zoneChange || eligibleMovedDate(a,recent,zone)))replacement=recent;
                }
                if(replacement>a.due){
                    long previous=a.due;a.due=replacement;
                    return replaceCalendarReservation(c,a,previous);
                }
            }
            if(dueLocally && !wallClockChange && a.days==0){
                long previousDue=a.due;
                a.enabled=false;a.switchRevision++;a.due=0;
                store(c,a);cancel(c,a.id,previousDue);return true;
            }
        }
        long old=a.due;
        if(calendarSlot || wallClockChange || a.due<=now)a.due=a.next(Instant.ofEpochMilli(now),zone);
        return replaceCalendarReservation(c,a,old);
    }
    private static boolean rebookMovedAlarm(Context c,Alarm a,ZoneId zone,long now){
        long old=a.due;
        long from=now-MAX_RING;
        // Crossing the date line can preserve the hour and minute while changing the local date.
        // A booking may now be more than a day ahead of the time at our destination.
        if(a.bookedDay!=Long.MIN_VALUE && a.bookedDay>Instant.ofEpochMilli(from).atZone(zone).toLocalDate().toEpochDay() &&
                a.bookedDay<=Instant.ofEpochMilli(old).atOffset(ZoneOffset.MAX).toLocalDate().toEpochDay()){
            from=LocalDate.ofEpochDay(a.bookedDay).atStartOfDay(zone).toInstant().toEpochMilli()-1;
        }
        long recent=a.next(Instant.ofEpochMilli(from),zone);
        a.due=recent<=now && !eligibleMovedDate(a,recent,zone) ? a.next(Instant.ofEpochMilli(now),zone) : recent;
        return replaceCalendarReservation(c,a,old);
    }
    private static boolean eligibleMovedDate(Alarm a,long recent,ZoneId zone){
        LocalDate localDay=Instant.ofEpochMilli(recent).atZone(zone).toLocalDate();
        if(a.bookedDay!=Long.MIN_VALUE)return localDay.toEpochDay()>=a.bookedDay;
        // Older records only have an instant. If a later booked date was possible in an
        // original zone, retain that future date instead of sounding an unarmed local slot.
        Instant old=Instant.ofEpochMilli(a.due);
        if(!old.atOffset(ZoneOffset.MAX).toLocalDate().isAfter(localDay))return true;
        for(String name:ZoneId.getAvailableZoneIds()){
            ZoneId possible=ZoneId.of(name);
            if(old.atZone(possible).toLocalDate().isAfter(localDay) && matchesLocalSlot(a,possible))return false;
        }
        return true;
    }
    private static boolean replaceCalendarReservation(Context c,Alarm a,long old){
        // Persist the intended local slot even if Android cannot register it until after it is due.
        boolean registered=installContinuation(c,a);
        if(old!=0 && old!=a.due)cancel(c,a.id,old);
        return registered;
    }
    static void changed(Context c) {
        notifyScreens(c,false);
        try{AlarmWidget.refresh(c);}
        catch(RuntimeException hostError){android.util.Log.w("Timetable","Widget update deferred",hostError);}
        LockAlarmWidget.refresh(c);
    }
    static void notifyScreens(Context c,boolean countdownOnly) {
        RingService.postSync();
        c.sendBroadcast(new Intent("app.hiro.clocknext.CHANGED").putExtra(Countdown.ID,countdownOnly).setPackage(c.getPackageName()));
    }
}

package app.hiro.clock;

import java.time.*;
import java.util.*;
import org.json.*;

final class Alarm {
    static final int SNOOZE_MINUTES = 5, SNOOZE_LIMIT = 10;
    static final long SNOOZE_INTERVAL = SNOOZE_MINUTES * 60_000L;
    static final long SNOOZE_RING = 3 * 60_000L;
    final String id;
    // Zero for a normal occurrence, 1–10 for a scheduled or ringing snooze.
    int snoozeNumber;
    long ringDuration(){return snoozeNumber>0?SNOOZE_RING:Timetable.MAX_RING;}
    int hour, minute, days;
    boolean enabled = true, vibrate = true;
    boolean wakeScreen; // Captured once when this occurrence fires.
    long due, ringing, lastRingToken, lastRegularSlot, switchRevision;
    // Local civil date of the pending calendar reservation, absent from older records.
    long bookedDay=Long.MIN_VALUE;
    // Monotonic deadline for a pending snooze on this boot.
    long snoozeDeadline;
    int snoozeBoot=-1;
    // Keep the occurrence token stable while another alarm owns the speaker.
    static final long WAITING_FOR_SPEAKER = -1;
    long soundSince, soundDeadline, waitUntil;
    int soundBoot=-1;
    // An action identifies a single occurrence even if the user sets the wall clock back.
    long firedWall;
    long firedAt(){return firedWall>0?firedWall:ringing;}
    long soundStart(){return soundSince>0?soundSince:firedAt();}
    void rememberSoundClock(android.content.Context c,long now,Alarm speaker){
        soundBoot=Countdown.bootCount(c);
        long elapsed=android.os.SystemClock.elapsedRealtime();
        if(soundSince==WAITING_FOR_SPEAKER){
            // Allow the pending alarm a recovery window after the current speaker's turn.
            long remaining=speaker==null?0:Math.max(0,speaker.ringDuration()-speaker.soundAge(c,now));
            long window=remaining+Timetable.MAX_RING;
            waitUntil=now+window;
            soundDeadline=elapsed+window;
        }else{
            waitUntil=0;
            soundDeadline=elapsed+ringDuration()-Math.max(0,now-soundStart());
        }
    }
    private long maximumSoundWindow(){
        return soundSince==WAITING_FOR_SPEAKER?2*Timetable.MAX_RING:ringDuration();
    }
    private boolean sameSoundClock(int currentBoot,long elapsed,boolean bootBroadcast){
        if(soundDeadline<=0)return false;
        if(soundBoot>=0 && currentBoot>=0)return soundBoot==currentBoot;
        // A reset uptime cannot leave more than an entire sound or speaker-wait window.
        return !bootBroadcast && elapsed>=soundDeadline-maximumSoundWindow();
    }
    long soundStart(android.content.Context c,long now){
        if(soundSince==WAITING_FOR_SPEAKER)return firedAt();
        long elapsed=android.os.SystemClock.elapsedRealtime();
        if(!sameSoundClock(Countdown.bootCount(c),elapsed,false))return soundStart();
        return now+(soundDeadline-elapsed)-ringDuration();
    }
    boolean withinSpeakerWait(android.content.Context c,long now){
        long elapsed=android.os.SystemClock.elapsedRealtime();
        return sameSoundClock(Countdown.bootCount(c),elapsed,false)?elapsed<soundDeadline:now<waitUntil;
    }
    boolean updateSoundWallTime(android.content.Context c,long now,String action){
        boolean waiting=soundSince==WAITING_FOR_SPEAKER;
        if(soundDeadline<=0 || (waiting && waitUntil<=0))return false;
        long elapsed=android.os.SystemClock.elapsedRealtime();
        int currentBoot=Countdown.bootCount(c);
        boolean bootBroadcast=android.content.Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action) ||
            android.content.Intent.ACTION_BOOT_COMPLETED.equals(action);
        boolean changed=false;
        if(!sameSoundClock(currentBoot,elapsed,bootBroadcast)){
            // Re-anchor once on this boot, retaining any already-expired wall booking.
            long wallEnd=waiting?waitUntil:soundStart()+ringDuration();
            soundDeadline=elapsed+Math.min(maximumSoundWindow(),wallEnd-now);
            soundBoot=currentBoot;changed=true;
        }else if(currentBoot>=0 && soundBoot!=currentBoot){
            soundBoot=currentBoot;changed=true;
        }
        long end=now+(soundDeadline-elapsed);
        if(waiting){
            if(Math.abs(end-waitUntil)>1000){waitUntil=end;changed=true;}
        }else{
            long start=end-ringDuration();
            if(Math.abs(start-soundStart())>1000){soundSince=start;changed=true;}
        }
        return changed;
    }
    long soundAge(android.content.Context c,long now){
        return soundSince==WAITING_FOR_SPEAKER?0:Math.max(0,now-soundStart(c,now));
    }
    String playlist = "";
    MusicChoice choice;

    Alarm(String id) { this.id = id; }
    static Alarm fresh() {
        Alarm a = new Alarm(UUID.randomUUID().toString());
        LocalTime t = LocalTime.now().plusMinutes(5);
        a.hour=t.getHour(); a.minute=t.getMinute();
        return a;
    }
    long next(Instant from, ZoneId zone) {
        LocalDate today=from.atZone(zone).toLocalDate();
        for (int i=0;i<=(lastRegularSlot!=0 && days!=0?14:7);i++) {
            LocalDate date=today.plusDays(i);
            if (days!=0 && (days & (1 << (date.getDayOfWeek().getValue()-1)))==0) continue;
            ZonedDateTime t=date.atTime(hour,minute).atZone(zone);
            ZonedDateTime later=t.withLaterOffsetAtOverlap();
            if(days!=0 && lastRegularSlot!=0 && (lastRegularSlot==t.toInstant().toEpochMilli() ||
                    lastRegularSlot==later.toInstant().toEpochMilli()))continue;
            if (t.toInstant().isAfter(from)) return t.toInstant().toEpochMilli();
            if (later.toInstant().isAfter(from)) return later.toInstant().toEpochMilli();
        }
        throw new IllegalStateException("次回時刻を計算できません");
    }
    String time() { return String.format(Locale.ROOT,"%02d:%02d",hour,minute); }
    String pattern() {
        if(days==0)return "1回のみ";
        if(days==127)return "毎日";
        if(days==31)return "平日";
        StringBuilder s=new StringBuilder();
        for(int i=0;i<7;i++)if((days & (1<<i))!=0)s.append("月火水木金土日".charAt(i));
        return s.toString();
    }
    String encode() {
        try { return new JSONObject().put("h",hour).put("m",minute).put("days",days)
            .put("bookedDay",bookedDay).put("waitUntil",waitUntil).put("switchRevision",switchRevision).put("lastRingToken",lastRingToken).put("firedWall",firedWall).put("lastRegularSlot",lastRegularSlot)
            .put("vibrate",vibrate).put("enabled",enabled).put("due",due).put("ringing",ringing).put("soundSince",soundSince).put("soundDeadline",soundDeadline).put("soundBoot",soundBoot).put("wakeScreen",wakeScreen).put("snoozed",snoozeNumber>0).put("snoozeNumber",snoozeNumber).put("snoozeDeadline",snoozeDeadline).put("snoozeBoot",snoozeBoot)
            .put("playlist",playlist).put("choice",choice==null?null:choice.json()).toString(); }
        catch(JSONException e){ throw new IllegalStateException(e); }
    }
    static Alarm decode(String id,String value) throws JSONException {
        JSONObject j=new JSONObject(value);
        Alarm a=new Alarm(id); a.hour=j.getInt("h"); a.minute=j.getInt("m"); a.days=j.optInt("days") & 127;
        if(a.hour<0 || a.hour>23 || a.minute<0 || a.minute>59)throw new JSONException("Invalid alarm time");
        a.snoozeDeadline=j.optLong("snoozeDeadline");a.snoozeBoot=j.optInt("snoozeBoot",-1);
        a.soundDeadline=j.optLong("soundDeadline");a.soundBoot=j.optInt("soundBoot",-1);
        a.waitUntil=j.optLong("waitUntil");a.bookedDay=j.optLong("bookedDay",Long.MIN_VALUE);
        a.wakeScreen=j.optBoolean("wakeScreen",false);
        a.snoozeNumber=Math.max(0,Math.min(SNOOZE_LIMIT,j.optInt("snoozeNumber",j.optBoolean("snoozed")?1:0)));
        a.vibrate=j.optBoolean("vibrate",true);
        a.enabled=j.getBoolean("enabled");a.due=j.optLong("due");a.ringing=j.optLong("ringing");a.soundSince=j.optLong("soundSince");
        // Legacy notification actions used arbitrary wall times. Reserve a separate range for future actions on migrated alarms.
        a.lastRingToken=Math.max(a.ringing,j.optLong("lastRingToken",1L<<50));
        a.switchRevision=j.optLong("switchRevision");
        a.firedWall=j.optLong("firedWall");
        a.lastRegularSlot=j.optLong("lastRegularSlot",a.snoozeNumber==0?a.firedAt():0);
        a.playlist=j.optString("playlist","");
        try{
            a.choice=MusicChoice.parse(j.optJSONObject("choice"));
            // Older editors could pair newly typed text with another edit's pinned song.
            if(a.choice!=null && !MusicChoice.sameLabel(a.playlist.trim(),a.choice.label.trim()))a.choice=null;
        }
        catch(JSONException | IllegalArgumentException invalidSelection){a.playlist="";}
        return a;
    }
}

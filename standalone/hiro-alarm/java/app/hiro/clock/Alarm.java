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
    long due, ringing;
    // Monotonic deadline for a pending snooze on this boot.
    long snoozeDeadline;
    int snoozeBoot=-1;
    // Keep the occurrence token stable while another alarm owns the speaker.
    static final long WAITING_FOR_SPEAKER = -1;
    long soundSince, soundDeadline;
    int soundBoot=-1;
    // A countdown uses its run number for actions and its wall time for sound and queue order.
    long timerFiredAt;
    long firedAt(){return timerFiredAt>0?timerFiredAt:ringing;}
    long soundStart(){return soundSince>0?soundSince:firedAt();}
    void rememberSoundClock(android.content.Context c,long now){
        soundBoot=Countdown.bootCount(c);
        soundDeadline=soundSince==WAITING_FOR_SPEAKER?0:
            android.os.SystemClock.elapsedRealtime()+ringDuration()-Math.max(0,now-soundStart());
    }
    long soundStart(android.content.Context c,long now){
        if(soundDeadline<=0 || soundBoot<0 || soundBoot!=Countdown.bootCount(c))return soundStart();
        return now+(soundDeadline-android.os.SystemClock.elapsedRealtime())-ringDuration();
    }
    boolean updateSoundWallTime(android.content.Context c,long now){
        if(soundSince==WAITING_FOR_SPEAKER)return false;
        long adjusted=soundStart(c,now);
        if(Math.abs(adjusted-soundStart())<=1000)return false;
        // Keep a wall-clock fallback for the next boot, when this elapsed deadline no longer applies.
        soundSince=adjusted;
        return true;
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
        for (int i=0;i<=7;i++) {
            LocalDate date=today.plusDays(i);
            if (days!=0 && (days & (1 << (date.getDayOfWeek().getValue()-1)))==0) continue;
            ZonedDateTime t=date.atTime(hour,minute).atZone(zone);
            if (t.toInstant().isAfter(from)) return t.toInstant().toEpochMilli();
            ZonedDateTime later=t.withLaterOffsetAtOverlap();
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
        a.wakeScreen=j.optBoolean("wakeScreen",false);
        a.snoozeNumber=Math.max(0,Math.min(SNOOZE_LIMIT,j.optInt("snoozeNumber",j.optBoolean("snoozed")?1:0)));
        a.vibrate=j.optBoolean("vibrate",true);
        a.enabled=j.getBoolean("enabled");a.due=j.optLong("due");a.ringing=j.optLong("ringing");a.soundSince=j.optLong("soundSince");
        a.playlist=j.optString("playlist","");
        try{a.choice=MusicChoice.parse(j.optJSONObject("choice"));}
        catch(JSONException | IllegalArgumentException invalidSelection){a.playlist="";}
        return a;
    }
}

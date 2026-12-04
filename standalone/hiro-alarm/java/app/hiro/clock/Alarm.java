package app.hiro.clock;

import java.time.*;
import java.util.*;
import org.json.*;

final class Alarm {
    static final int DEFAULT_SNOOZE = 5, MAX_SNOOZE = 30;
    final String id;
    int snoozeMinutes = DEFAULT_SNOOZE;
    int hour, minute, days;
    boolean enabled = true, vibrate = true, snoozed;
    boolean wakeScreen; // Captured once when this occurrence fires.
    long due, ringing;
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
            .put("vibrate",vibrate).put("enabled",enabled).put("due",due).put("ringing",ringing).put("wakeScreen",wakeScreen).put("snoozed",snoozed).put("snoozeMinutes",snoozeMinutes)
            .put("playlist",playlist).put("choice",choice==null?null:choice.json()).toString(); }
        catch(JSONException e){ throw new IllegalStateException(e); }
    }
    static Alarm decode(String id,String value) throws JSONException {
        JSONObject j=new JSONObject(value);
        Alarm a=new Alarm(id); a.hour=j.getInt("h"); a.minute=j.getInt("m"); a.days=j.optInt("days");
        a.wakeScreen=j.optBoolean("wakeScreen",false);
        a.snoozeMinutes=Math.max(1,Math.min(MAX_SNOOZE,j.optInt("snoozeMinutes",DEFAULT_SNOOZE)));
        a.vibrate=j.optBoolean("vibrate",true);
        a.enabled=j.getBoolean("enabled");a.due=j.optLong("due");a.ringing=j.optLong("ringing");
        a.snoozed=j.optBoolean("snoozed");a.playlist=j.optString("playlist","");a.choice=MusicChoice.parse(j.optJSONObject("choice"));
        return a;
    }
}

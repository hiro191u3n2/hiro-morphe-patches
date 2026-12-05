import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Map;
import java.util.TimeZone;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {36,37}, application = Application.class)
public class SunsetCompatibilityTest {
    private final LocalDate today = LocalDate.of(2026, 12, 5);
    private final LocalDateTime base = today.atTime(6, 0);
    private final b10 area = area("registered", "90001", "テスト市");
    private final ja7 fixed = widget("registered", "90001", "テスト市");
    private Context app;

    @Before public void clear() {
        app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("hiro_live_sunset_v1", 0).edit().clear().commit();
    }

    static b10 area(String id, String jis, String name) {
        b10 area = new b10();
        area.a = id; area.b = jis; area.c = name;
        return area;
    }
    static ja7 widget(String id, String jis, String name) {
        ja7 widget = new ja7();
        widget.a = id; widget.b = name; widget.c = jis;
        return widget;
    }
    static gq3 day(LocalDate date, LocalDateTime reference, String sunset) {
        gq3 row = new gq3();
        row.a = new y76(); row.a.a = date;
        if (reference != null) { row.b = new i86(); row.b.a = reference; }
        if (sunset != null) { row.r = new q96(); row.r.a = LocalTime.parse(sunset); }
        return row;
    }
    static mr3 forecast(gq3... days) {
        mr3 forecast = new mr3();
        forecast.c = Arrays.asList(days);
        return forecast;
    }

    @Test public void twoPlacesWithSameNameAreIndependentEvenWhenRequestsFinishOutOfOrder() {
        b10 oldArea = area("current","13206","府中市");
        b10 newArea = area("current","34208","府中市");
        ja7 moving = widget("current","13206","府中市");
        HiroSunset.select(app, oldArea);
        HiroSunset.captureForDate(app,oldArea,forecast(day(today,base,"16:24")),today);
        assertEquals("16:24",HiroSunset.readForDate(app,moving,today));
        HiroSunset.select(app,newArea);
        assertEquals("--:--",HiroSunset.readForDate(app,moving,today));
        HiroSunset.captureForDate(app,newArea,forecast(day(today,base,"17:02")),today);
        // The old request legitimately updates its original municipality's stored data.
        HiroSunset.captureForDate(app,oldArea,forecast(day(today,base.plusHours(1),"16:25")),today);
        // The old committed state still contains the other municipality's observations.
        assertEquals("--:--",HiroSunset.readForDate(app,moving,today));
        moving.c=newArea.b;
        assertEquals("17:02",HiroSunset.readForDate(app,moving,today));
        assertEquals("16:25",HiroSunset.readForDate(app,widget("fixed","13206","府中市"),today));
        assertEquals("--:--",HiroSunset.readForDate(app,widget("current","13206","別の市"),today));
    }

    @Test public void eachMorningAndEveningUseSameDaysSunsetAndRollAtJapanMidnight() {
        HiroSunset.captureForDate(app,area,forecast(day(today.plusDays(1),base,"16:35"),
                day(today.minusDays(1),base,"16:20"),day(today,base,"16:29")),today);
        ZoneId jp=ZoneId.of("Asia/Tokyo");
        for (String time : Arrays.asList("2026-12-05T01:00:00Z","2026-12-05T14:59:59Z")) {
            assertEquals("16:29",HiroSunset.readForDate(app,fixed,Instant.parse(time).atZone(jp).toLocalDate()));
        }
        assertEquals("16:35",HiroSunset.readForDate(app,fixed,
                Instant.parse("2026-12-05T15:00:00Z").atZone(jp).toLocalDate()));
        assertEquals("--:--",HiroSunset.readForDate(app,fixed,today.minusDays(1)));
        assertEquals("--:--",HiroSunset.readForDate(app,fixed,today.plusDays(2)));
    }

    @Test public void publicReadAndCaptureIgnoreHandsetsLocalDay() {
        TimeZone previous=TimeZone.getDefault();
        try {
            LocalDate jp=LocalDate.now(ZoneId.of("Asia/Tokyo"));
            String overseas=jp.equals(LocalDate.now(ZoneId.of("-12:00")))?"GMT+14:00":"GMT-12:00";
            TimeZone.setDefault(TimeZone.getTimeZone(overseas));
            assertNotEquals(jp,LocalDate.now());
            HiroSunset.capture(app,area,forecast(day(jp,jp.atStartOfDay(),"17:07")));
            assertEquals("17:07",HiroSunset.read(app,fixed));
        } finally { TimeZone.setDefault(previous); }
    }

    @Test public void delayedHistoricalOrUnversionedReplyCannotBlankOrReplaceNewerDate() {
        HiroSunset.captureForDate(app,area,forecast(day(today,base,"16:29")),today);
        Object[] delayed={null,new Object(),forecast(),forecast(day(today.minusDays(1),base,"16:27")),
                forecast(day(today,null,null)),forecast(day(today,null,"15:55")),
                forecast(day(today,base.minusDays(1),"15:56"))};
        for(Object response : delayed) {
            HiroSunset.captureForDate(app,area,response,today);
            assertEquals("16:29",HiroSunset.readForDate(app,fixed,today));
        }
        HiroSunset.captureForDate(app,area,forecast(day(today,base.plusMinutes(1),null)),today);
        assertEquals("--:--",HiroSunset.readForDate(app,fixed,today));
        HiroSunset.captureForDate(app,area,forecast(day(today,base,"16:29")),today);
        assertEquals("--:--",HiroSunset.readForDate(app,fixed,today));
        HiroSunset.captureForDate(app,area,forecast(day(today,base.plusMinutes(2),"16:30")),today);
        assertEquals("16:30",HiroSunset.readForDate(app,fixed,today));
        HiroSunset.captureForDate(app,area,forecast(day(today.plusDays(1),base.plusHours(1),"16:31")),today);
        assertEquals("--:--",HiroSunset.readForDate(app,fixed,today));
        HiroSunset.captureForDate(app,area,forecast(day(today,base,"16:27")),today);
        assertEquals("--:--",HiroSunset.readForDate(app,fixed,today));
    }

    @Test public void coldPreferencesReloadContainsTheResolvedLocationAndDatedForecast() throws Exception {
        b10 current=area("current","90001","テスト市");
        HiroSunset.select(app,current);
        HiroSunset.captureForDate(app,current,forecast(day(today,base,"16:29:26")),today);
        SharedPreferences first=app.getSharedPreferences("hiro_live_sunset_v1",Context.MODE_PRIVATE);
        assertTrue(first.edit().commit()); // drain outstanding apply() disk writes before simulating process loss
        java.lang.reflect.Field cache=Class.forName("android.app.ContextImpl").getDeclaredField("sSharedPrefsCache");
        cache.setAccessible(true);
        ((Map<?,?>)cache.get(null)).clear();
        SharedPreferences second=app.getSharedPreferences("hiro_live_sunset_v1",Context.MODE_PRIVATE);
        assertNotSame(first,second);
        assertEquals("--:--",HiroSunset.readForDate(app,widget("current","","テスト市"),today));
        assertEquals("16:29",HiroSunset.readForDate(app,widget("current","90001","テスト市"),today));
    }
}

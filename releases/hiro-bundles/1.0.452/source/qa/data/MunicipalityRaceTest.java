import android.app.Application;
import android.content.Context;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Arrays;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37}, application=Application.class)
public class MunicipalityRaceTest {
    private static final LocalDate TODAY=LocalDate.of(2026,12,5);
    private static final LocalDateTime ISSUE=TODAY.atTime(6,0);
    private final b10 first=area("current","90001"), next=area("current","90002");
    private Context context;

    @Before public void reset() {
        context=RuntimeEnvironment.getApplication();
        context.getSharedPreferences("hiro_live_sunset_v1",0).edit().clear().commit();
        h66.b=new h66(); h66.c=new h66(); vh.i=new vh();
    }
    private static b10 area(String key,String jis) {
        b10 place=new b10(); place.a=key;place.b=jis;place.c="テスト市";return place;
    }
    private static ja7 widget(b10 place) {
        ja7 state=new ja7();state.a=place.a;state.b=place.c;state.c=place.b;state.d=h66.b;return state;
    }
    private static gq3 day(LocalDate date, LocalDateTime issue, String sunset) {
        gq3 row=new gq3();row.a=new y76();row.a.a=date;row.b=new i86();row.b.a=issue;
        if(sunset!=null){row.r=new q96();row.r.a=LocalTime.parse(sunset);}
        return row;
    }
    private void capture(b10 area,gq3...rows) {
        mr3 forecast=new mr3();forecast.c=Arrays.asList(rows);
        HiroSunset.captureForDate(context,area,forecast,TODAY);
    }
    private String read(ja7 state,LocalDate day){return HiroSunset.readForDate(context,state,day);}

    @Test public void overlappingCurrentAndFixedWidgetsNeverMixTwoSameNameMunicipalities() {
        ja7 currentA=widget(first), currentB=widget(next);
        ja7 fixedA=widget(area("registered-a",first.b)), fixedB=widget(area("registered-b",next.b));
        HiroSunset.select(context,first);
        capture(first,day(TODAY,ISSUE,"16:24"));
        capture(area("registered-b",next.b),day(TODAY,ISSUE,"17:02"));
        assertEquals("16:24",read(currentA,TODAY));
        // One widget is already resolving B. Another still has A's committed observations;
        // B's sunset is immediately available because a fixed widget previously cached it.
        HiroSunset.select(context,next);
        assertEquals("--:--",read(currentA,TODAY));
        assertEquals("17:02",read(currentB,TODAY));
        assertEquals("16:24",read(fixedA,TODAY));assertEquals("17:02",read(fixedB,TODAY));
        capture(first,day(TODAY,ISSUE.plusHours(1),"16:25"));
        assertEquals("--:--",read(currentA,TODAY));
        assertEquals("16:25",read(fixedA,TODAY));
        assertEquals("17:02",read(currentB,TODAY));
        currentA.c=next.b;
        assertEquals("17:02",read(currentA,TODAY));
    }
    @Test public void legacyColdStateRequiresCommittedIdentityButCanUseAnExistingFixedCache() throws Exception {
        b10 fixed=area("registered",next.b);
        capture(fixed,day(TODAY,ISSUE,"17:02"));
        // Installation over an older card: a preexisting valid state can reuse the exact
        // JIS. An absent JIS can never disambiguate matching municipality names.
        assertEquals("17:02",read(widget(next),TODAY));
        HiroSunset.select(context,next);
        context.getSharedPreferences("hiro_live_sunset_v1",0).edit().commit();
        java.lang.reflect.Field cache=Class.forName("android.app.ContextImpl").getDeclaredField("sSharedPrefsCache");
        cache.setAccessible(true);
        ((java.util.Map<?,?>)cache.get(null)).clear();
        ja7 outdated=widget(first), legacy=widget(next);
        legacy.c="";
        assertEquals("--:--",read(legacy,TODAY));assertEquals("--:--",read(outdated,TODAY));
        legacy.c=next.b;
        assertEquals("17:02",read(legacy,TODAY));assertEquals("17:02",read(widget(fixed),TODAY));
    }
    @Test public void mixedRevisionSnapshotCannotRestoreAnOlderOmittedDay() {
        capture(first,day(TODAY.plusDays(1),ISSUE.plusHours(2),"16:30"));
        capture(first,day(TODAY,ISSUE,"16:15"),day(TODAY.plusDays(1),ISSUE.plusHours(3),"16:31"));
        ja7 fixed=widget(area("registered",first.b));
        assertEquals("--:--",read(fixed,TODAY));assertEquals("16:31",read(fixed,TODAY.plusDays(1)));
        capture(first,day(TODAY,ISSUE.plusHours(4),"16:20"));
        assertEquals("16:20",read(fixed,TODAY));
    }
    @Test public void delayedSuccessfulConditionCannotRegressAnOlderButLegitimateForecastIssue() {
        long now=1_000_000_000L;
        b10 saved=area("registered",first.b);
        ja7 target=widget(saved), request=widget(saved);
        target.h=20;target.i="曇り";target.j=now-70*60_000;
        HiroLiveObservations tx=HiroLiveObservations.begin(target,request,saved,new sh());
        target.h=10;target.i="晴れ";target.j=now-90*60_000;
        tx.conditionApplied();tx.finishAt(target,now);
        assertEquals(20,target.h);assertEquals("曇り",target.i);assertEquals(now-70*60_000,target.j);
        // On an actual fetch failure the one-hour fallback cutoff still applies.
        tx=HiroLiveObservations.begin(target,request,saved,new Object());tx.finishAt(target,now);
        assertEquals(0,target.h);
    }

    @Test public void explicitlyUnpublishedFutureIssueCannotEraseOrLockOutTodaysValidSunset() {
        ja7 fixed=widget(area("registered",first.b));
        capture(first,day(TODAY,ISSUE,"16:40"));
        capture(first,day(TODAY,ISSUE.plusDays(1),null),day(TODAY.plusDays(1),ISSUE.plusDays(1),"16:41"));
        assertEquals("16:40",read(fixed,TODAY));assertEquals("--:--",read(fixed,TODAY.plusDays(1)));
        capture(first,day(TODAY,ISSUE.plusHours(1),"16:42"));
        assertEquals("16:42",read(fixed,TODAY));
    }

    @Test public void aMissingDuplicateAtTheSameIssueCannotEraseItsValidSameDayValue() {
        ja7 fixed=widget(area("registered",first.b));
        gq3 valid=day(TODAY,ISSUE,"16:40"), missing=day(TODAY,ISSUE,null);
        capture(first,valid,missing);assertEquals("16:40",read(fixed,TODAY));
        capture(first,missing,valid);assertEquals("16:40",read(fixed,TODAY));
        // The same observation revision can also arrive in a second response.
        capture(first,missing);assertEquals("16:40",read(fixed,TODAY));
        capture(first,day(TODAY,ISSUE.plusMinutes(1),null));assertEquals("--:--",read(fixed,TODAY));
    }

    @Test public void changedPlaceAndPrimaryMetricCannotApplyPreviousTemperatureRequest() {
        ja7 old=widget(first), reconfigured=widget(area("new-fixed",next.b));
        reconfigured.d=h66.c;
        HiroSunset.select(context,first);
        assertNull(HiroLiveObservations.begin(reconfigured,old,first,new sh()));
        ja7 untouched=widget(area("new-fixed",next.b));untouched.d=h66.c;
        assertNotNull(HiroLiveObservations.begin(reconfigured,untouched,area("new-fixed",next.b),new sh()));
    }
}

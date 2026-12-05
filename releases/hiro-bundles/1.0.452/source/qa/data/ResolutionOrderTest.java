import android.app.Application;
import android.content.Context;
import java.lang.reflect.Method;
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
public class ResolutionOrderTest {
    private final Context context=RuntimeEnvironment.getApplication();
    private final b10 a=area("90001"), b=area("90002"), c=area("90003");
    private final LocalDateTime now=LocalDateTime.of(2026,12,5,16,0);
    private final ja7 state=new ja7();
    private static b10 area(String jis) {
        b10 result=new b10();result.a="current";result.b=jis;result.c="テスト市";return result;
    }
    @Before public void reset() {
        context.getSharedPreferences("hiro_live_sunset_v1",0).edit().clear().commit();
        state.a="current";state.b=a.c;state.c=a.b;HiroSunset.select(context,a);
    }
    // Replay both generations of the actual q66.d/r99.m hooks using identical completion orders.
    private static Method hook(String name, Class<?>... signature) {
        try {return HiroSunset.class.getMethod(name,signature);}
        catch (NoSuchMethodException legacy) {return null;}
    }
    private Object start(b10 cached) throws Exception {
        Object frame=new Object();
        Method begin=hook("beginResolution",Object.class,ja7.class);
        if (begin!=null) begin.invoke(null,frame,state);
        Method note=hook("cachedArea",Object.class,b10.class);
        if (note!=null) note.invoke(null,frame,cached);
        return frame;
    }
    private void reply(Object frame,b10 area) throws Exception {
        Method selected=hook("select",Context.class,b10.class,Object.class);
        if (selected==null) HiroSunset.select(context,area);
        else selected.invoke(null,context,area,frame);
    }
    @Test public void anEarlierFreshGeocodeCannotUndoANewerFreshGeocode() throws Exception {
        Object slow=start(a),fast=start(a);
        reply(fast,b);reply(slow,c);
        assertTrue(HiroSunset.currentSelectionMatches(b.b));
        state.c=b.b;assertTrue(HiroSunset.matchesDisplayArea(context,state));
    }
    @Test public void aDelayedCachedAnswerCannotUndoACompletedRelocation() throws Exception {
        Object slow=start(a),fresh=start(a);
        reply(fresh,b);reply(slow,a);
        assertTrue(HiroSunset.currentSelectionMatches(b.b));
    }
    @Test public void aParallelReadOfTheSameCacheDoesNotCancelFreshGps() throws Exception {
        Object slow=start(a),fast=start(a);
        reply(fast,a);reply(slow,b);
        assertTrue(HiroSunset.currentSelectionMatches(b.b));
    }
    @Test public void aChangedCacheWinsOverAnOlderLookupBasedOnADifferentCache() throws Exception {
        Object slow=start(a),fast=start(b);
        reply(fast,b);reply(slow,c);
        assertTrue(HiroSunset.currentSelectionMatches(b.b));
    }
    @Test public void freshGpsCannotBeOverwrittenByALaterStartedReadOfTheOldCache() throws Exception {
        Object fresh=start(a),cached=start(a);
        reply(fresh,b);reply(cached,a);
        assertTrue(HiroSunset.currentSelectionMatches(b.b));
        // An independent cache read after the fix may report a genuine return to A.
        reply(start(a),a);assertTrue(HiroSunset.currentSelectionMatches(a.b));
    }
    @Test public void aChangedSavedSnapshotAndTwoFreshFixesWinInEitherCompletionOrder() throws Exception {
        for(boolean reverse : new boolean[]{false,true}) {
            for(boolean olderFresh : new boolean[]{false,true}) {
                for(boolean newerFresh : new boolean[]{false,true}) {
                    HiroSunset.select(context,a);
                    Object older=start(a),newer=start(newerFresh ? a : c);
                    b10 oldAnswer=olderFresh ? b : a;
                    if (reverse) {reply(newer,c);reply(older,oldAnswer);}
                    else {reply(older,oldAnswer);reply(newer,c);}
                    assertTrue(HiroSunset.currentSelectionMatches(c.b));
                }
            }
        }
    }
    @Test public void anOlderGpsResultCannotSurviveACachedReturnToItsStartingCity() throws Exception {
        Object old=start(a);
        reply(start(b),b);reply(start(a),a);
        reply(old,c);
        assertTrue(HiroSunset.currentSelectionMatches(a.b));
        // A new GPS fix at the same JIS has its own resolution and can move the widget again.
        reply(start(a),c);reply(start(c),area(a.b));
        assertTrue(HiroSunset.currentSelectionMatches(a.b));
    }
    @Test public void anOlderFreshFixCannotUndoFreshGpsTravelAwayAndBack() throws Exception {
        Object old=start(a);
        reply(start(a),b);reply(start(b),area(a.b));
        reply(old,c);assertTrue(HiroSunset.currentSelectionMatches(a.b));
    }
    @Test public void aLaterCacheCanResumeWithAStaleSavedAreaAfterTheFreshFixCompleted() throws Exception {
        Object fresh=start(a),late=new Object();
        Method begin=hook("beginResolution",Object.class,ja7.class);
        if(begin!=null)begin.invoke(null,late,state);
        reply(fresh,b);
        Method note=hook("cachedArea",Object.class,b10.class);
        if(note!=null)note.invoke(null,late,a);
        reply(late,a);assertTrue(HiroSunset.currentSelectionMatches(b.b));
    }
    @Test public void aNewerUnresolvedLookupDoesNotCancelAnEarlierSuccess() throws Exception {
        Object slow=start(a);start(a);
        reply(slow,b);
        assertTrue(HiroSunset.currentSelectionMatches(b.b));
    }
    private gq3 day(int offset, LocalDateTime issued,String sunset){
        gq3 row=new gq3();row.a=new y76();row.a.a=now.toLocalDate().plusDays(offset);
        row.b=new i86();row.b.a=issued;
        if(sunset!=null){row.r=new q96();row.r.a=LocalTime.parse(sunset);}
        return row;
    }
    private void capture(gq3... days) {
        mr3 result=new mr3();result.c=Arrays.asList(days);HiroSunset.captureAt(context,a,result,now);
    }
    @Test public void delayedRevisionsWithinOneSecondRetainTheirNativeOrder() {
        LocalDateTime issued=now.minusHours(1);
        capture(day(0,issued.plusNanos(901_000_000),"16:31"));
        capture(day(0,issued.plusNanos(99_000_000),"16:28"));
        assertEquals("16:31",HiroSunset.readAt(context,state,now));
        capture(day(0,issued.plusNanos(901_000_001),null));
        assertEquals("--:--",HiroSunset.readAt(context,state,now));
        capture(day(0,issued.plusNanos(901_000_000),"16:31"));
        assertEquals("--:--",HiroSunset.readAt(context,state,now));
    }
    @Test public void olderCacheWithWholeSecondPrecisionAcceptsANewerFractionalIssue() {
        context.getSharedPreferences("hiro_live_sunset_v1",0).edit()
                .putString(now.toLocalDate()+"/"+a.b,"2026-12-05T15:00:00|16:28").commit();
        capture(day(0,now.minusHours(1).plusNanos(1),null));
        assertEquals("--:--",HiroSunset.readAt(context,state,now));
    }
    @Test public void aRejectedDateOnTheFirstSnapshotCanReceiveItsFirstPublishedTime() {
        capture(day(0,now.plusMinutes(2),null),day(1,now.minusMinutes(10),"16:32"));
        assertEquals("--:--",HiroSunset.readAt(context,state,now));
        capture(day(0,now.minusHours(1),"16:29"));
        assertEquals("16:29",HiroSunset.readAt(context,state,now));
        assertEquals("16:32",HiroSunset.readAt(context,state,now.plusDays(1)));
    }
    @Test public void anInvalidRowCannotUndoAnEarlierAuthoritativeOmissionOnFirstInstall() {
        capture(day(1,now.minusHours(2),"16:32"));
        capture(day(0,now.plusMinutes(2),null),day(1,now.minusMinutes(10),"16:33"));
        capture(day(0,now.minusHours(3),"16:29"));
        assertEquals("--:--",HiroSunset.readAt(context,state,now));
        capture(day(0,now.minusHours(1),"16:30"));
        assertEquals("16:30",HiroSunset.readAt(context,state,now));
    }
    @Test public void rejectingAnUnpublishedRowCannotTurnItIntoAnAuthoritativeOmission() {
        capture(day(0,now.minusHours(2),"16:29"));
        capture(day(0,now.plusMinutes(2),null),day(1,now.minusMinutes(10),"16:32"));
        assertEquals("16:29",HiroSunset.readAt(context,state,now));
        assertEquals("16:32",HiroSunset.readAt(context,state,now.plusDays(1)));
        capture(day(1,now.minusMinutes(5),"16:33"));
        assertEquals("--:--",HiroSunset.readAt(context,state,now));
    }
}

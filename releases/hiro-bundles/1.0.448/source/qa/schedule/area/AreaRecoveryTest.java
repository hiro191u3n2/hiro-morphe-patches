import android.app.Application;
import android.content.Context;
import android.os.PowerManager;
import java.time.Duration;
import java.util.concurrent.CancellationException;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowSystemClock;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37},application=Application.class)
public class AreaRecoveryTest {
    Context app;
    r99 resolver;
    b10 prior=new b10("old city");
    p66 live=new p66();
    @Before public void start(){
        app=RuntimeEnvironment.getApplication();HiroLiveSchedule.preferences(app).edit().clear().commit();
        power(true);iv9.calls=0;iv9.result=new x44("new city");yb6.permission=true;
        resolver=new r99();resolver.a=app;pt2 lazy=new pt2();lazy.value=new kv9();resolver.c=lazy;
    }
    void power(boolean lit){Shadows.shadowOf(app.getSystemService(PowerManager.class)).setIsInteractive(lit);}
    Object lookup(au1 caller){return HiroLiveArea.cached(prior,resolver,new CacheFrame(caller));}
    @Test public void afterSeveralOffTicksFirstCurrentLookupUsesTheRealMovedCityOnce(){
        power(false);HiroLiveArea.skipped(app);HiroLiveArea.skipped(app);
        assertSame(prior,lookup(live));assertEquals(0,iv9.calls);
        power(true);assertEquals("new city",((b10)lookup(live)).jis);
        assertSame(prior,lookup(live));assertEquals(1,iv9.calls);
        // Native iv9 persisted the new city. Subsequent cached lookups in the real app see that stored value.
        assertTrue(HiroLiveArea.catchupRecent(app));
    }
    @Test public void fixedOrOtherLookupCannotConsumeDebtAndPermissionIsRespected(){
        HiroLiveArea.skipped(app);
        assertSame(prior,lookup(new CacheFrame(null)));
        yb6.permission=false;assertSame(prior,lookup(live));assertEquals(0,iv9.calls);
        yb6.permission=true;assertEquals("new city",((b10)lookup(live)).jis);assertEquals(1,iv9.calls);
    }
    @Test public void lossOfFixUsesValidPreviousJisAndBoundsAttemptsToThirtyMinutes(){
        HiroLiveArea.skipped(app);iv9.result=new yx9(new IllegalStateException("test no fix"));
        assertSame(prior,lookup(live));assertSame(prior,lookup(live));assertEquals(1,iv9.calls);
        ShadowSystemClock.advanceBy(Duration.ofMinutes(29));assertSame(prior,lookup(live));assertEquals(1,iv9.calls);
        ShadowSystemClock.advanceBy(Duration.ofMinutes(1));iv9.result=new x44("recovered");
        assertEquals("recovered",((b10)lookup(live)).jis);assertEquals(2,iv9.calls);
    }
    @Test public void suspendedLocationResumesNativeLiveCallerExactlyOnceAndChecksScreenBeforeGeocode(){
        HiroLiveArea.skipped(app);iv9.result=cw1.a;
        assertSame(cw1.a,lookup(live));assertEquals(0,live.resumes);
        assertSame(prior,lookup(new p66()));assertEquals(1,iv9.calls);
        CacheFrame nativeFrame=new CacheFrame(iv9.continuation);
        assertTrue(HiroLiveArea.mayGeocode(nativeFrame));power(false);assertFalse(HiroLiveArea.mayGeocode(nativeFrame));
        assertTrue(HiroLiveArea.mayGeocode(new CacheFrame(new CacheFrame(null))));
        iv9.continuation.resumeWith(new ey9(null));assertSame(prior,live.received);assertEquals(1,live.resumes);
    }
    @Test public void suspendedFreshLocationIsConvertedAndCancellationRemainsCancellation(){
        HiroLiveArea.skipped(app);iv9.result=cw1.a;
        assertSame(cw1.a,lookup(live));iv9.continuation.resumeWith(new ey9(new x44("moved")));
        assertEquals("moved",((b10)live.received).jis);assertEquals(1,live.resumes);
        ShadowSystemClock.advanceBy(Duration.ofMinutes(30));HiroLiveArea.skipped(app);
        assertSame(cw1.a,lookup(live));CancellationException stop=new CancellationException();
        iv9.continuation.resumeWith(new yx9(stop));assertSame(stop,((yx9)live.received).a);
    }
    @Test public void freshlyPreparedSharedLocationPreventsDuplicateWorkAndNoDebtMeansNoWork(){
        assertSame(prior,lookup(live));assertEquals(0,iv9.calls);
        assertTrue(HiroLiveArea.sharedPermitted(app));HiroLiveArea.skipped(app);
        assertSame(prior,lookup(live));assertEquals(0,iv9.calls);
        ShadowSystemClock.advanceBy(Duration.ofMinutes(30));assertEquals("new city",((b10)lookup(live)).jis);
    }

    @Test public void firstConfigurationWithoutCachedAreaDoesNotLocateTwiceForTwoWidgets() {
        HiroLiveArea.skipped(app);
        b10 first=HiroLiveArea.resolvedFresh(new x44("newly configured"),new t0d(live,resolver));
        assertEquals("newly configured",first.jis);
        assertSame(first,HiroLiveArea.cached(first,resolver,new CacheFrame(new p66())));
        assertEquals(0,iv9.calls);
    }

    @Test public void aFrozenSharedWorkerCannotLeaveTheOldMunicipalityAfterLongSleep() {
        assertTrue(HiroLiveArea.sharedPermitted(app));
        power(false);ShadowSystemClock.advanceBy(Duration.ofHours(8));
        assertSame(prior,lookup(live));assertEquals(0,iv9.calls);
        power(true);iv9.result=new x44("new city after travel");
        assertEquals("new city after travel",((b10)lookup(live)).jis);
        assertSame(prior,lookup(new p66()));assertEquals(1,iv9.calls);
    }

    @Test public void firstConfiguredCurrentWidgetThenRepeatedShortScreenSessionsShareOneLocationFix() {
        HiroLiveArea.skipped(app);
        b10 first=(b10)lookup(live);assertEquals("new city",first.jis);assertEquals(1,iv9.calls);
        for(int n=0;n<29;n++){
            power(false);HiroLiveArea.skipped(app);ShadowSystemClock.advanceBy(Duration.ofMinutes(1));power(true);
            assertSame(first,HiroLiveArea.cached(first,resolver,new CacheFrame(new p66())));
        }
        assertEquals(1,iv9.calls);
        ShadowSystemClock.advanceBy(Duration.ofMinutes(1));iv9.result=new x44("next due");
        assertEquals("next due",((b10)HiroLiveArea.cached(first,resolver,new CacheFrame(live))).jis);
        assertEquals(2,iv9.calls);
    }
}

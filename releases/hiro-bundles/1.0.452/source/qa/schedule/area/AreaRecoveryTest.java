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
    iv9 sharedLocator() {return new iv9(new f54(),new yl4(),new i12());}
    Object runShared(cu1 caller) {
        iv9 nativeLocator=sharedLocator();
        try {
            return HiroLiveArea.class.getMethod("shared",iv9.class,cu1.class,Context.class)
                    .invoke(null,nativeLocator,caller,app);
        } catch(NoSuchMethodException stockRoute) {return nativeLocator.a(caller);}
        catch(ReflectiveOperationException failure){throw new AssertionError(failure);}
    }
    void completeShared() {
        assertTrue(HiroLiveArea.sharedPermitted(app));
        int previous=iv9.calls;Object fixed=new x44("shared prep");iv9.result=fixed;
        assertSame(fixed,runShared(live));iv9.calls=previous;iv9.result=new x44("new city");
    }
    boolean allowFresh(t0d frame,boolean afterFix) {
        try {
            return (Boolean)(afterFix ? HiroLiveArea.class.getMethod("freshGeocode",cu1.class)
                    .invoke(null,new CacheFrame(frame)) : HiroLiveArea.class.getMethod("freshPermitted",Context.class,t0d.class)
                    .invoke(null,app,frame));
        } catch(NoSuchMethodException stockRoute) {return afterFix || yb6.a(app);}
        catch(ReflectiveOperationException failure){throw new AssertionError(failure);}
    }
    void sibling(int id,String receiver) {
        android.appwidget.AppWidgetProviderInfo info=new android.appwidget.AppWidgetProviderInfo();
        info.provider=new android.content.ComponentName(app.getPackageName(),
            "jp.co.yahoo.android.weather.feature.widget."+receiver);
        Shadows.shadowOf(android.appwidget.AppWidgetManager.getInstance(app)).addBoundWidget(id,info);
    }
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
        completeShared();HiroLiveArea.skipped(app);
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
        completeShared();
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
    @Test public void interruptedGeocoderAllowsTheMovedCityOnALaterWakeWithoutScreenBouncePolling() {
        HiroLiveArea.skipped(app);iv9.result=cw1.a;
        assertSame(cw1.a,lookup(live));
        CacheFrame nativeFrame=new CacheFrame(iv9.continuation);
        power(false);assertFalse(HiroLiveArea.mayGeocode(nativeFrame));
        power(true);iv9.continuation.resumeWith(new ey9(null));
        assertSame(prior,live.received);iv9.result=new x44("moved after interrupted fix");
        for(int i=0;i<4;i++){power(false);power(true);assertSame(prior,lookup(live));}
        assertEquals(1,iv9.calls);
        ShadowSystemClock.advanceBy(Duration.ofMinutes(2));
        assertFalse(HiroLiveArea.catchupRecent(app));
        assertEquals("moved after interrupted fix",((b10)lookup(live)).jis);
        assertEquals(2,iv9.calls);assertTrue(HiroLiveArea.catchupRecent(app));
    }

    @Test public void cancelledCoroutineAllowsNextDueCurrentFixAndLeavesFixedLookupsAlone() {
        HiroLiveArea.skipped(app);iv9.result=cw1.a;
        assertSame(cw1.a,lookup(live));
        CancellationException stop=new CancellationException();
        iv9.continuation.resumeWith(new yx9(stop));assertSame(stop,((yx9)live.received).a);
        ShadowSystemClock.advanceBy(Duration.ofMinutes(2));
        assertSame(prior,lookup(new CacheFrame(null)));assertEquals(1,iv9.calls);
        iv9.result=new x44("new area");assertEquals("new area",((b10)lookup(live)).jis);
        assertEquals(2,iv9.calls);
    }

    @Test public void deadProcessPendingFixObservesCooldownAndLaterRecovers() {
        // These are the values left by a claim that never reached a result callback.
        long at=android.os.SystemClock.elapsedRealtime();
        HiroLiveSchedule.preferences(app).edit().putLong("locationPending",at)
                .putBoolean("locationDue",true).commit();
        assertSame(prior,lookup(live));assertEquals(0,iv9.calls);
        ShadowSystemClock.advanceBy(Duration.ofMinutes(2));
        assertEquals("new city",((b10)lookup(live)).jis);
        assertEquals(1,iv9.calls);
    }

    @Test public void aStillRunningLocationRequestDoesNotRestartAfterTwoMinutes() {
        HiroLiveArea.skipped(app);iv9.result=cw1.a;
        assertSame(cw1.a,lookup(live));
        ShadowSystemClock.advanceBy(Duration.ofMinutes(3));
        assertSame(prior,lookup(new p66()));assertEquals(1,iv9.calls);
        iv9.continuation.resumeWith(new ey9(new x44("finished")));
        assertEquals("finished",((b10)live.received).jis);
        assertTrue(HiroLiveArea.catchupRecent(app));
    }

    @Test public void sharedOnlyLiveGpsStopsBeforeGeocoderThenReacquiresMovedCity() {
        iv9.result=cw1.a;assertTrue(HiroLiveArea.sharedPermitted(app));assertSame(cw1.a,runShared(live));
        power(false);assertFalse(HiroLiveArea.mayGeocode(new CacheFrame(iv9.continuation)));
        ey9 boxed=new ey9(null);iv9.continuation.resumeWith(boxed);assertSame(boxed,live.received);
        power(true);assertSame(prior,lookup(live));
        ShadowSystemClock.advanceBy(Duration.ofMinutes(2));iv9.result=new x44("after shared interruption");
        assertEquals("after shared interruption",((b10)lookup(live)).jis);assertEquals(2,iv9.calls);
    }
    @Test public void sharedGpsWhenAnotherWidgetExistsPreservesBoxedNativeResultsWhileOff() {
        sibling(41,"ForecastWidgetReceiver");iv9.result=cw1.a;assertTrue(HiroLiveArea.sharedPermitted(app));
        assertSame(cw1.a,runShared(live));power(false);
        assertTrue(HiroLiveArea.mayGeocode(new CacheFrame(iv9.continuation)));
        ey9 boxed=new ey9(new x44("sibling"));iv9.continuation.resumeWith(boxed);
        assertSame(boxed,live.received);assertEquals(1,iv9.calls);
        ShadowSystemClock.advanceBy(Duration.ofMinutes(2));power(true);assertSame(prior,lookup(live));
    }
    @Test public void sharedGpsCancellationPreservesNativeErrorAndCooldown() {
        iv9.result=cw1.a;assertTrue(HiroLiveArea.sharedPermitted(app));assertSame(cw1.a,runShared(live));
        yx9 failed=new yx9(new CancellationException());iv9.continuation.resumeWith(failed);
        assertSame(failed,live.received);assertSame(prior,lookup(live));assertEquals(1,iv9.calls);
        ShadowSystemClock.advanceBy(Duration.ofMinutes(2));iv9.result=new x44("after cancellation");
        assertEquals("after cancellation",((b10)lookup(live)).jis);
    }
    @Test public void firstFixLiveOnlyRechecksScreenAfterCacheAndAfterPosition() {
        t0d widget=new t0d(live,resolver);t0d appLookup=new t0d(new CacheFrame(null),resolver);
        assertTrue(allowFresh(widget,false));power(false);
        assertFalse(allowFresh(widget,false));assertFalse(allowFresh(widget,true));
        assertTrue(allowFresh(appLookup,false));assertTrue(allowFresh(appLookup,true));
        assertNull(HiroLiveArea.resolvedFresh(null,widget));
        power(true);assertTrue(allowFresh(widget,false));assertTrue(allowFresh(widget,true));
        assertEquals("first city",HiroLiveArea.resolvedFresh(new x44("first city"),widget).jis);
        yb6.permission=false;assertFalse(allowFresh(widget,false));assertFalse(allowFresh(appLookup,false));
    }

    @Test public void sharedDispatchRechecksWhenLiveCatchupWasClaimedAfterItsEntryCheck() {
        HiroLiveArea.skipped(app);
        assertTrue(HiroSharedWidgetLocation.needed(app));
        assertTrue(HiroLiveArea.sharedPermitted(app));
        iv9.result=cw1.a;
        assertSame(cw1.a,lookup(live));
        cu1 first=iv9.continuation;
        assertNull(runShared(new p66()));
        assertEquals(1,iv9.calls);
        first.resumeWith(new ey9(new x44("moved")));
        assertEquals("moved",((b10)live.received).jis);
        assertTrue(HiroLiveArea.catchupRecent(app));
    }

    @Test public void sharedDispatchRechecksIfTheNewCityFinishedAfterItsEntryCheck() {
        HiroLiveArea.skipped(app);
        assertTrue(HiroSharedWidgetLocation.needed(app));
        assertEquals("new city",((b10)lookup(live)).jis);
        assertNull(runShared(new p66()));
        assertEquals(1,iv9.calls);
        ShadowSystemClock.advanceBy(Duration.ofMinutes(30));
        assertTrue(HiroSharedWidgetLocation.needed(app));
        assertTrue(runShared(new p66()) instanceof x44);
        assertEquals(2,iv9.calls);
    }

    @Test public void delayedSharedDispatchStillUsesNativeLocatorWhenAnotherWidgetNeedsIt() {
        sibling(51,"ForecastWidgetReceiver");
        HiroLiveArea.skipped(app);
        assertTrue(HiroSharedWidgetLocation.needed(app));
        assertEquals("new city",((b10)lookup(live)).jis);
        power(false);
        assertTrue(runShared(new p66()) instanceof x44);
        assertEquals(2,iv9.calls);
    }
}

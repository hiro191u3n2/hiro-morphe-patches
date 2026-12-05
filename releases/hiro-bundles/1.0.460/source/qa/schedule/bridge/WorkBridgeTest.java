import android.app.Application;
import android.content.Context;
import android.os.Looper;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37},application=Application.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class WorkBridgeTest {
    Context app;
    long now;
    @Before public void setUp() {
        app=RuntimeEnvironment.getApplication();
        l8d.instance=new l8d();now=System.currentTimeMillis();HiroLiveSchedule.caught=HiroLiveSchedule.next=0;HiroLiveSchedule.starts=0;HiroLiveSchedule.screen=true;c18.defaultPolicy=c18.a;
    }
    @Test public void connectsOnlyToNamedYahooWorkerAndMarksOnlyOurRequests() {
        AtomicInteger failed=new AtomicInteger();
        assertTrue(HiroLiveRefreshWork.enqueue(app,new int[]{8,11},false,()->{},failed::incrementAndGet));
        l8d manager=l8d.instance;
        assertSame(v93.b,manager.policy);assertEquals("hiro.live-weather.interactive.update",manager.name);
        assertSame(il7.b,manager.request.spec.j.network);
        assertTrue(manager.request.spec.q);
        assertSame(c18.a,manager.request.spec.r);
        assertSame(jp.co.yahoo.android.weather.feature.widget.impl.live.LiveWorker.class,manager.request.type);
        assertArrayEquals(new int[]{8,11},(int[])manager.request.input.values.get("KEY_APP_WIDGET_IDS"));
        HiroLiveRefreshWork.started(app,new x42());assertEquals(0,HiroLiveSchedule.starts);
        HiroLiveRefreshWork.started(app,manager.request.input);assertEquals(1,HiroLiveSchedule.starts);
        manager.future.complete(null);Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(0,failed.get());
        assertTrue(HiroLiveRefreshWork.enqueue(app,new int[]{9},true,()->{},failed::incrementAndGet));
        assertSame(v93.a,manager.policy);
        HiroLiveRefreshWork.cancel(app);assertEquals(manager.name,manager.cancelled);
    }
    @Test public void aNonFallbackQuotaPolicyKeepsTheRequestRegular() {
        c18.defaultPolicy=c18.b;
        assertTrue(HiroLiveRefreshWork.enqueue(app,new int[]{10},false,()->{},() -> fail("submission failed")));
        assertFalse(l8d.instance.request.spec.q);
        assertSame(il7.b,l8d.instance.request.spec.j.network);
    }

    private cu1 scheduled() {
        x42 input=new x42();
        input.values.put("hiro.live.scheduled",true);
        cu1 worker=new cu1(null);
        HiroLiveObservationRetry.beginAt(app,input,worker,now);
        return worker;
    }
    private static cu1 observation(cu1 worker) { return new cu1(new cu1(new cu1(worker))); }
    private static void failure(cu1 worker,int id) {
        HiroLiveObservationRetry.observe(new yx9(new java.io.IOException()),new ny(id),observation(worker));
    }
    @Test public void retriesOnlyFailedObservationsOnceWithoutMovingTheRegularDeadline() {
        l8d wm=l8d.instance;
        cu1 worker=scheduled(), manual=new cu1(null);
        HiroLiveObservationRetry.begin(app,new x42(),manual);
        failure(manual,1);failure(worker,2);failure(worker,2);failure(worker,3);
        HiroLiveObservationRetry.observe(new sh(System.currentTimeMillis()),new ny(4),observation(worker)); // valid observation
        HiroLiveObservationRetry.observe(null,new ny(5),observation(worker)); // missing response
        HiroLiveObservationRetry.observe(new yx9(new java.util.concurrent.CancellationException()),new ny(6),observation(worker));
        HiroLiveObservationRetry.finish(manual);
        assertNull(wm.request);
        HiroLiveObservationRetry.finish(worker);
        assertEquals("hiro.live-weather.observation.retry",wm.name);
        assertArrayEquals(new int[]{2,3,5},(int[])wm.request.input.values.get("KEY_APP_WIDGET_IDS"));
        assertEquals(75_000,wm.request.spec.delay);assertSame(il7.b,wm.request.spec.j.network);
        assertFalse(wm.request.input.a("hiro.live.scheduled"));
        qy7 retry=wm.request;
        cu1 retryFrame=new cu1(null);
        HiroLiveRefreshWork.started(app,retry.input);
        HiroLiveObservationRetry.begin(app,retry.input,retryFrame);
        failure(retryFrame,2);HiroLiveObservationRetry.finish(retryFrame);
        assertEquals(0,HiroLiveSchedule.starts);assertSame(retry,wm.request);
    }
    @Test public void cancelledOrSupersededBatchCannotRevivePendingRetry() {
        cu1 previous=scheduled();failure(previous,3);
        cu1 next=scheduled();failure(previous,4);
        HiroLiveObservationRetry.finish(previous);HiroLiveObservationRetry.finish(next);
        assertNull(l8d.instance.request);
        cu1 third=scheduled();failure(third,5);HiroLiveSchedule.screen=false;
        HiroLiveObservationRetry.finish(third);assertNull(l8d.instance.request);
        HiroLiveSchedule.screen=true;cu1 removed=scheduled();failure(removed,6);
        HiroLiveObservationRetry.cancel(app);HiroLiveObservationRetry.finish(removed);
        assertNull(l8d.instance.request);assertEquals("hiro.live-weather.observation.retry",l8d.instance.cancelled);
    }
    static final long TWO_TWENTY = java.time.Instant.parse("2026-12-05T17:20:00Z").toEpochMilli();
    void wall(long millis) { now=millis; }
    void reading(cu1 frame,int id,long when) {
        HiroLiveObservationRetry.observeAt(new sh(when),new ny(id),observation(frame),now);
    }
    @Test public void oldSuccessAtTwoTwentyAdvancesToRealTwoTwentyAndTwoThirtyAfterPublication() {
        wall(TWO_TWENTY+2_000);
        cu1 normal=scheduled();
        reading(normal,4,TWO_TWENTY-600_000);reading(normal,9,TWO_TWENTY);reading(normal,10,TWO_TWENTY-600_000);
        HiroLiveObservationRetry.finishAt(normal,now);
        qy7 followup=l8d.instance.request;
        assertArrayEquals(new int[]{4,10},followup.input.e());
        assertEquals("hiro.live-weather.observation.publication",l8d.instance.name);
        assertEquals(418_000,followup.spec.delay);
        wall(TWO_TWENTY+420_000);
        cu1 catchup=new cu1(null);
        assertTrue(HiroLiveObservationRetry.beginAt(app,followup.input,catchup,now));
        reading(catchup,4,TWO_TWENTY);reading(catchup,10,TWO_TWENTY);
        HiroLiveObservationRetry.finishAt(catchup,now);
        assertEquals(TWO_TWENTY,HiroLiveSchedule.caught);
        assertSame(followup,l8d.instance.request);
        wall(TWO_TWENTY+1_020_000);
        cu1 regular=scheduled();reading(regular,4,TWO_TWENTY+600_000);reading(regular,10,TWO_TWENTY+600_000);
        HiroLiveObservationRetry.finishAt(regular,now);
        assertSame("fresh 02:30 needs no recovery",followup,l8d.instance.request);
    }
    @Test public void initialAreaFailureAndCancelledWidgetAreSeparated() {
        wall(TWO_TWENTY + 2_000);
        x42 input = new x42();
        input.values.put("hiro.live.scheduled", true);
        input.values.put("KEY_APP_WIDGET_IDS", new int[]{4, 5, 6});
        cu1 frame = new cu1(null);
        assertTrue(HiroLiveObservationRetry.beginAt(app, input, frame, now));
        reading(frame, 5, TWO_TWENTY);
        HiroLiveObservationRetry.observeAt(new yx9(new java.util.concurrent.CancellationException()), new ny(6), observation(frame), now);
        HiroLiveObservationRetry.finishAt(frame, now);
        assertEquals("hiro.live-weather.observation.retry", l8d.instance.name);
        assertArrayEquals(new int[]{4}, l8d.instance.request.input.e());
    }
    @Test public void staleAndMissingWidgetsDoNotDelayRegularChecksForMissingLocation() {
        wall(TWO_TWENTY + 2_000);
        cu1 frame = scheduled();
        reading(frame, 4, TWO_TWENTY - 600_000);
        failure(frame, 8);
        HiroLiveObservationRetry.finishAt(frame, now);
        qy7 retry = l8d.instance.request;
        assertEquals("hiro.live-weather.observation.publication", l8d.instance.name);
        assertArrayEquals(new int[]{4}, retry.input.e());
        wall(TWO_TWENTY + 420_000);
        cu1 recovered = new cu1(null);
        assertTrue(HiroLiveObservationRetry.beginAt(app, retry.input, recovered, now));
        reading(recovered, 4, TWO_TWENTY);
        HiroLiveObservationRetry.finishAt(recovered, now);
        assertEquals(0, HiroLiveSchedule.caught);
    }
    @Test public void obsoleteLateOrScreenOffPublicationCannotFetchOrMoveTheDeadline() {
        wall(TWO_TWENTY+60_000);cu1 first=scheduled();reading(first,4,TWO_TWENTY-600_000);
        HiroLiveObservationRetry.finishAt(first,now);qy7 followup=l8d.instance.request;
        HiroLiveSchedule.screen=false;
        assertFalse(HiroLiveObservationRetry.beginAt(app,followup.input,new cu1(null),now));
        HiroLiveSchedule.screen=true;
        wall(TWO_TWENTY+660_000);
        assertFalse(HiroLiveObservationRetry.beginAt(app,followup.input,new cu1(null),now));
        wall(TWO_TWENTY+610_000);cu1 second=scheduled();
        assertFalse(HiroLiveObservationRetry.beginAt(app,followup.input,new cu1(null),now));
        reading(second,4,TWO_TWENTY+600_000);HiroLiveObservationRetry.finishAt(second,now);
        assertEquals(0,HiroLiveSchedule.caught);
    }
    @Test public void staleFutureAndPartialCatchupCannotStartAnotherRetryOrRephase() {
        wall(TWO_TWENTY+390_000);
        cu1 first=scheduled();reading(first,4,TWO_TWENTY-600_000);reading(first,10,TWO_TWENTY-600_000);reading(first,11,TWO_TWENTY-600_000);
        HiroLiveObservationRetry.finishAt(first,now);qy7 followup=l8d.instance.request;
        assertEquals(75_000,followup.spec.delay);
        wall(TWO_TWENTY+465_000);
        cu1 catchup=new cu1(null);
        assertTrue(HiroLiveObservationRetry.beginAt(app,followup.input,catchup,now));
        reading(catchup,4,TWO_TWENTY);reading(catchup,10,TWO_TWENTY+600_000);reading(catchup,11,TWO_TWENTY-600_000);
        HiroLiveObservationRetry.finishAt(catchup,now);
        assertEquals(0,HiroLiveSchedule.caught);assertSame(followup,l8d.instance.request);
    }
    @Test public void ninetySecondsBeforeBoundaryCanStillFetchTheNewerUnseenSlot() {
        wall(TWO_TWENTY+550_000);cu1 worker=scheduled();reading(worker,4,TWO_TWENTY-600_000);
        HiroLiveObservationRetry.finishAt(worker,now);qy7 retry=l8d.instance.request;
        assertEquals(75_000,retry.spec.delay);wall(TWO_TWENTY+625_000);
        cu1 resumed=new cu1(null);assertTrue(HiroLiveObservationRetry.beginAt(app,retry.input,resumed,now));
        reading(resumed,4,TWO_TWENTY);HiroLiveObservationRetry.finishAt(resumed,now);
        assertEquals("no phase learning from the previous slot",0,HiroLiveSchedule.caught);
        assertSame(retry,l8d.instance.request);
    }
    @Test public void queuedFailureAlsoYieldsToAnImminentRegularRequest() {
        wall(TWO_TWENTY);cu1 worker=scheduled();failure(worker,3);HiroLiveObservationRetry.finishAt(worker,now);
        qy7 retry=l8d.instance.request;assertEquals(75_000,retry.spec.delay);
        wall(TWO_TWENTY+90_000);HiroLiveSchedule.next=android.os.SystemClock.elapsedRealtime()+15_000;
        assertFalse(HiroLiveObservationRetry.beginAt(app,retry.input,new cu1(null),now));
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(20));
        assertFalse("overdue regular work takes priority",HiroLiveObservationRetry.beginAt(app,retry.input,new cu1(null),now+20_000));
    }
    @Test public void pendingRegularSlotCoalescesTooCloseFollowup() {
        wall(TWO_TWENTY+350_000);cu1 first=scheduled();
        HiroLiveSchedule.next=android.os.SystemClock.elapsedRealtime()+95_000;
        reading(first,4,TWO_TWENTY-600_000);failure(first,8);HiroLiveObservationRetry.finishAt(first,now);
        assertNull(l8d.instance.request);
    }
    private android.content.BroadcastReceiver protectedDelivery() {
        String action="qa.HIRO_COLD_DELIVERY";
        android.content.BroadcastReceiver receiver=new android.content.BroadcastReceiver() {
            @Override public void onReceive(Context context,android.content.Intent intent) {
                HiroLiveRefreshWork.holdForCommit(this,context);
            }
        };
        app.registerReceiver(receiver,new android.content.IntentFilter(action),Context.RECEIVER_NOT_EXPORTED);
        app.sendOrderedBroadcast(new android.content.Intent(action).setPackage(app.getPackageName()),null);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        app.unregisterReceiver(receiver);
        return receiver;
    }
    private java.util.concurrent.Future<?> heldReceipt(android.content.BroadcastReceiver receiver) {
        org.robolectric.shadows.ShadowBroadcastReceiver original=Shadows.shadowOf(receiver);
        assertTrue("hold only pending WorkManager writes",original.wentAsync());
        org.robolectric.shadows.ShadowBroadcastPendingResult receipt=
                org.robolectric.shadow.api.Shadow.extract(original.getOriginalPendingResult());
        return receipt.getFuture();
    }
    @Test public void twoColdBroadcastsAreReleasedAfterTheSameDatabaseCommit() {
        AtomicInteger success=new AtomicInteger();
        assertTrue(HiroLiveRefreshWork.enqueue(app,new int[]{9},false,success::incrementAndGet,()->fail("rejected")));
        java.util.concurrent.Future<?> first=heldReceipt(protectedDelivery());
        java.util.concurrent.Future<?> second=heldReceipt(protectedDelivery());
        assertFalse(first.isDone());assertFalse(second.isDone());assertEquals(0,success.get());
        l8d.instance.future.complete(null);Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(first.isDone());assertTrue(second.isDone());assertEquals(1,success.get());
        assertFalse("persisted work needs no async broadcast",Shadows.shadowOf(protectedDelivery()).wentAsync());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(10));
    }
    @Test public void stalledDatabaseReleasesItsBroadcastAndStillHandlesLateFailure() {
        AtomicInteger failures=new AtomicInteger();
        assertTrue(HiroLiveRefreshWork.enqueue(app,new int[]{9},false,()->fail("false success"),failures::incrementAndGet));
        java.util.concurrent.Future<?> receipt=heldReceipt(protectedDelivery());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(5_999));
        assertFalse(receipt.isDone());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1));
        assertTrue(receipt.isDone());
        l8d.instance.future.completeExceptionally(new IllegalStateException("disk"));
        Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(1,failures.get());
    }

    @Test public void asynchronousAndAlreadyCompletedFailuresAreObservedExactlyOnce() {
        AtomicInteger failed=new AtomicInteger();
        assertTrue(HiroLiveRefreshWork.enqueue(app,new int[]{9},false,()->{},failed::incrementAndGet));
        assertEquals(0,failed.get());l8d.instance.future.completeExceptionally(new IllegalStateException("test db rejection"));
        Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(1,failed.get());
        l8d.instance.preFail=true;
        assertTrue(HiroLiveRefreshWork.enqueue(app,new int[]{9},false,()->{},failed::incrementAndGet));
        Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(2,failed.get());
        l8d.instance.throwNow=true;
        assertFalse(HiroLiveRefreshWork.enqueue(app,new int[]{9},false,()->{},failed::incrementAndGet));
        Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(2,failed.get());
    }
}

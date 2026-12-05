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
    @Before public void setUp() {
        app=RuntimeEnvironment.getApplication();
        l8d.instance=new l8d();HiroLiveSchedule.starts=0;HiroLiveSchedule.screen=true;c18.defaultPolicy=c18.a;
    }
    @Test public void connectsOnlyToNamedYahooWorkerAndMarksOnlyOurRequests() {
        AtomicInteger failed=new AtomicInteger();
        assertTrue(HiroLiveRefreshWork.enqueue(app,new int[]{8,11},false,failed::incrementAndGet));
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
        assertTrue(HiroLiveRefreshWork.enqueue(app,new int[]{9},true,failed::incrementAndGet));
        assertSame(v93.a,manager.policy);
        HiroLiveRefreshWork.cancel(app);assertEquals(manager.name,manager.cancelled);
    }
    @Test public void aNonFallbackQuotaPolicyKeepsTheRequestRegular() {
        c18.defaultPolicy=c18.b;
        assertTrue(HiroLiveRefreshWork.enqueue(app,new int[]{10},false,() -> fail("submission failed")));
        assertFalse(l8d.instance.request.spec.q);
        assertSame(il7.b,l8d.instance.request.spec.j.network);
    }

    private cu1 scheduled() {
        x42 input=new x42();
        input.values.put("hiro.live.scheduled",true);
        cu1 worker=new cu1(null);
        HiroLiveObservationRetry.begin(app,input,worker);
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
        HiroLiveObservationRetry.observe(new Object(),new ny(4),observation(worker)); // valid observation
        HiroLiveObservationRetry.observe(null,new ny(5),observation(worker)); // no observation provided
        HiroLiveObservationRetry.observe(new yx9(new java.util.concurrent.CancellationException()),new ny(6),observation(worker));
        HiroLiveObservationRetry.finish(manual);
        assertNull(wm.request);
        HiroLiveObservationRetry.finish(worker);
        assertEquals("hiro.live-weather.observation.retry",wm.name);
        assertArrayEquals(new int[]{2,3},(int[])wm.request.input.values.get("KEY_APP_WIDGET_IDS"));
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
    @Test public void asynchronousAndAlreadyCompletedFailuresAreObservedExactlyOnce() {
        AtomicInteger failed=new AtomicInteger();
        assertTrue(HiroLiveRefreshWork.enqueue(app,new int[]{9},false,failed::incrementAndGet));
        assertEquals(0,failed.get());l8d.instance.future.completeExceptionally(new IllegalStateException("test db rejection"));
        Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(1,failed.get());
        l8d.instance.preFail=true;
        assertTrue(HiroLiveRefreshWork.enqueue(app,new int[]{9},false,failed::incrementAndGet));
        Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(2,failed.get());
        l8d.instance.throwNow=true;
        assertFalse(HiroLiveRefreshWork.enqueue(app,new int[]{9},false,failed::incrementAndGet));
        Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(2,failed.get());
    }
}

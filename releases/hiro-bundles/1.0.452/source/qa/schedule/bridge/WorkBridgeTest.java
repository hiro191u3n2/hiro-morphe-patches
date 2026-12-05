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
        l8d.instance=new l8d();HiroLiveSchedule.starts=0;
    }
    @Test public void connectsOnlyToNamedYahooWorkerAndMarksOnlyOurRequests() {
        AtomicInteger failed=new AtomicInteger();
        assertTrue(HiroLiveRefreshWork.enqueue(app,new int[]{8,11},false,failed::incrementAndGet));
        l8d manager=l8d.instance;
        assertSame(v93.b,manager.policy);assertEquals("hiro.live-weather.interactive.update",manager.name);
        assertSame(il7.b,manager.request.spec.j.network);
        assertSame(jp.co.yahoo.android.weather.feature.widget.impl.live.LiveWorker.class,manager.request.type);
        assertArrayEquals(new int[]{8,11},(int[])manager.request.input.values.get("KEY_APP_WIDGET_IDS"));
        HiroLiveRefreshWork.started(app,new x42());assertEquals(0,HiroLiveSchedule.starts);
        HiroLiveRefreshWork.started(app,manager.request.input);assertEquals(1,HiroLiveSchedule.starts);
        manager.future.complete(null);Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(0,failed.get());
        assertTrue(HiroLiveRefreshWork.enqueue(app,new int[]{9},true,failed::incrementAndGet));
        assertSame(v93.a,manager.policy);
        HiroLiveRefreshWork.cancel(app);assertEquals(manager.name,manager.cancelled);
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

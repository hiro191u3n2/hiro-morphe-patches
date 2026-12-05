package app.hiro.copysms;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Looper;
import android.provider.Telephony;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37, manifest=Config.NONE, shadows=ColdSmsTest.Result.class)
public class ColdSmsTest {
    static final Intent SMS = new Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION);

    static class Counter {
        final AtomicInteger count = new AtomicInteger();
        final CountDownLatch finished = new CountDownLatch(1);
    }
    @Implements(BroadcastReceiver.PendingResult.class)
    public static class Result {
        static final ConcurrentHashMap<BroadcastReceiver.PendingResult,Counter> counters = new ConcurrentHashMap<>();
        @RealObject BroadcastReceiver.PendingResult real;
        @Implementation protected void finish() {
            Counter counter = counters.get(real);
            counter.count.incrementAndGet(); counter.finished.countDown();
        }
    }

    static class Receiver extends BroadcastReceiver {
        final CountDownLatch gate = new CountDownLatch(1);
        final AtomicInteger runs = new AtomicInteger();
        volatile boolean wasMain;
        @Override public void onReceive(Context c, Intent i) {
            if (ColdSms.defer(this,c,i,gate)) return;
            wasMain = Looper.myLooper() == Looper.getMainLooper();
            runs.incrementAndGet();
        }
        Counter attach() {
            BroadcastReceiver.PendingResult p = new BroadcastReceiver.PendingResult(0,null,null,1,true,false,null,0,0);
            Counter counter = new Counter();
            Result.counters.put(p,counter); setPendingResult(p); return counter;
        }
    }
    Context context() {
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.RECEIVE_SMS);
        return RuntimeEnvironment.getApplication();
    }
    void finished(Counter counter) throws Exception {
        assertTrue(counter.finished.await(9,TimeUnit.SECONDS)); assertEquals(1,counter.count.get());
    }
    @Test public void warmIsSynchronousAndInvalidActionNeverWaits() {
        Receiver r = new Receiver(); Counter c = r.attach();
        r.onReceive(context(), new Intent("unrelated")); assertEquals(0,r.runs.get());
        assertNotNull(r.getPendingResult());
        r.gate.countDown(); r.onReceive(context(),SMS);
        assertEquals(1,r.runs.get()); assertTrue(r.wasMain); assertEquals(0,c.count.get());
    }
    @Test public void coldReceiverReturnsBeforeReadinessAndProcessesExactlyOnceOffMain() throws Exception {
        Receiver r = new Receiver(); Counter c = r.attach();
        r.onReceive(context(),SMS);
        assertEquals(0,r.runs.get()); assertNull(r.getPendingResult());
        r.gate.countDown(); finished(c); assertEquals(1,r.runs.get()); assertFalse(r.wasMain);
    }
    @Test public void revokedPermissionOrDisabledComponentNeverReplay() throws Exception {
        for (boolean disable : new boolean[]{false,true}) {
            Context app = context(); Receiver r = new Receiver(); Counter c = r.attach();
            ComponentName name = new ComponentName(app,r.getClass());
            r.onReceive(app,SMS);
            if (disable) app.getPackageManager().setComponentEnabledSetting(name,PackageManager.COMPONENT_ENABLED_STATE_DISABLED,0);
            else Shadows.shadowOf(RuntimeEnvironment.getApplication()).denyPermissions(Manifest.permission.RECEIVE_SMS);
            r.gate.countDown(); finished(c); assertEquals(0,r.runs.get());
            if (disable) app.getPackageManager().setComponentEnabledSetting(name,PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,0);
        }
    }
    @Test public void failedInitializationTimesOutAndNeverCallsBackLater() throws Exception {
        Receiver r = new Receiver(); Counter c = r.attach(); r.onReceive(context(),SMS);
        finished(c); r.gate.countDown(); assertEquals(0,r.runs.get());
    }
    @Test public void stalledStockCallbackFinishesBroadcastOnlyOnce() throws Exception {
        Context app = context(); CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1), done = new CountDownLatch(1);
        Receiver r = new Receiver() {
            @Override public void onReceive(Context c, Intent i) {
                if (ColdSms.defer(this,c,i,gate)) return;
                try { inside.countDown(); release.await(12,TimeUnit.SECONDS); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                finally { done.countDown(); }
            }
        };
        Counter count = r.attach(); r.onReceive(app,SMS); r.gate.countDown();
        try { assertTrue(inside.await(2,TimeUnit.SECONDS)); finished(count); }
        finally { release.countDown(); }
        assertTrue(done.await(1,TimeUnit.SECONDS)); assertEquals(1,count.count.get());
    }
    private static long stamp(Context context, boolean sms) {
        Map<String,Object> data = new HashMap<>();
        data.put("is_sms", sms);
        CopyOrder.fit(data, context);
        return Long.parseLong((String)data.get("hiro.display.order"));
    }

    @Test public void multipleOriginsInOneDeferredDeliveryReceiveDistinctEarlierNumbers() throws Exception {
        Context app = context();
        // Exercise a delivery larger than the allocator's normal 64-number reservation.
        long[] stamps = new long[70];
        long[] unrelated = new long[1];
        Receiver r = new Receiver() {
            @Override public void onReceive(Context c, Intent i) {
                if (ColdSms.defer(this, c, i, gate)) return;
                unrelated[0] = stamp(c, false);
                for (int j=0; j<stamps.length; j++) stamps[j] = stamp(c, true);
            }
        };
        Counter count = r.attach();
        r.onReceive(app, new Intent(SMS).putExtra("pdus", new Object[stamps.length]));
        long warm = stamp(app, true);
        r.gate.countDown(); finished(count);
        assertTrue(stamps[0] > 0);
        for (int j=1; j<stamps.length; j++) assertTrue(stamps[j] > stamps[j-1]);
        assertTrue(stamps[stamps.length-1] < warm);
        assertTrue(unrelated[0] > warm);
        assertTrue(stamp(app, true) > unrelated[0]);
    }

    @Test public void independentSimultaneousDeliveriesFinishOnceEach() throws Exception {
        Context app = context(); Receiver a = new Receiver(); Receiver b = new Receiver();
        Counter first=a.attach(), second=b.attach(); a.onReceive(app,SMS); b.onReceive(app,SMS);
        a.gate.countDown(); b.gate.countDown(); finished(first); finished(second);
        assertEquals(1,a.runs.get()); assertEquals(1,b.runs.get());
    }
}

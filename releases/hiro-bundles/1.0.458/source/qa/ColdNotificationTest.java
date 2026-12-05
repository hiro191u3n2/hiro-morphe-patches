package app.hiro.copysms;

import android.app.Notification;
import android.content.ComponentName;
import android.os.Looper;
import android.os.UserHandle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk=37, manifest=Config.NONE, shadows=ListenerLifecycleTest.Approval.class)
public class ColdNotificationTest {
    public static class Service extends NotificationListenerService {
        final LinkedHashMap<String, StatusBarNotification> active = new LinkedHashMap<>();
        final List<Integer> seen = new ArrayList<>();
        final CountDownLatch gate = new CountDownLatch(1);
        int queries;
        boolean disconnectedDuringQuery;
        @Override public StatusBarNotification[] getActiveNotifications(String[] keys) {
            ++queries;
            if (disconnectedDuringQuery) throw new IllegalStateException("disconnected");
            ArrayList<StatusBarNotification> result = new ArrayList<>();
            for (String k : keys) if (active.containsKey(k)) result.add(active.get(k));
            return result.toArray(new StatusBarNotification[0]);
        }
        @Override public void onNotificationPosted(StatusBarNotification n) {
            if (!ColdNotification.defer(this, n, gate)) {
                assertSame(Looper.getMainLooper(), Looper.myLooper());
                seen.add(n.getId());
            }
        }
        StatusBarNotification post(int id, long when, int flags) {
            Notification n = new Notification();
            n.flags = flags;
            StatusBarNotification event = new StatusBarNotification("example.sms","example.sms",id,null,
                    1234,0,n,UserHandle.of(0),null,when);
            active.put(event.getKey(),event);
            onNotificationPosted(event);
            return event;
        }
        void signal() {
            gate.countDown();
            ColdNotification.ready(gate);
        }
    }
    Service service;
    @Before public void create() {
        service = Robolectric.buildService(Service.class).create().get();
        ListenerLifecycleTest.Approval.approved = new ComponentName(service, "io.github.jd1378.otphelper.NotificationListener");
    }
    @After public void disconnect() {
        ColdNotification.disconnect(service);
        shadowOf(Looper.getMainLooper()).idle();
    }
    @Test public void settingsSignalReplaysCurrentRevisionOnceOnMain() throws Exception {
        service.post(1,10,0); service.post(1,15,0); service.post(2,17,0);
        assertTrue(service.seen.isEmpty());
        Thread io = new Thread(service::signal); io.start(); io.join();
        service.signal();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(List.of(1,2),service.seen);
        assertEquals(1, service.queries);
    }
    @Test public void newWarmPostSupersedesQueuedRevisionAfterOneScopedLookup() {
        service.post(1,10,0); service.signal(); service.post(1,21,0);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(List.of(1),service.seen); assertEquals(1,service.queries);
    }
    @Test public void removedPostAndReplacementNeverReplayOldContent() {
        StatusBarNotification old=service.post(1,10,0);
        StatusBarNotification replacement=new StatusBarNotification("example.sms","example.sms",1,null,
                1234,0,new Notification(),UserHandle.of(0),null,11);
        service.active.put(old.getKey(),replacement);
        StatusBarNotification removed=service.post(2,12,0); service.active.remove(removed.getKey());
        service.signal(); shadowOf(Looper.getMainLooper()).idle();
        assertTrue(service.seen.isEmpty());
    }
    @Test public void ignoresForegroundAndOngoingDuringStartup() {
        service.post(1,10,Notification.FLAG_ONGOING_EVENT);
        service.post(2,11,Notification.FLAG_FOREGROUND_SERVICE);
        service.signal(); shadowOf(Looper.getMainLooper()).idle();
        assertEquals(0,service.queries); assertTrue(service.seen.isEmpty());
    }
    @Test public void stalledInitializationExpiresWithoutBlockingMain() {
        service.post(1,10,0);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(16));
        service.signal(); shadowOf(Looper.getMainLooper()).idle();
        assertTrue(service.seen.isEmpty()); assertEquals(0,service.queries);
    }
    @Test public void disconnectBeforeQueuedReplayCancelsIt() {
        service.post(1,10,0); service.signal(); ColdNotification.disconnect(service);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(service.seen.isEmpty()); assertEquals(0,service.queries);
    }
    @Test public void binderDisconnectDuringQueryDoesNotCrashListener() {
        service.post(1,10,0); service.disconnectedDuringQuery = true;
        service.signal(); shadowOf(Looper.getMainLooper()).idle();
        assertTrue(service.seen.isEmpty()); assertEquals(1,service.queries);
    }
    @Test public void revokedAccessSkipsQueryAndReplay() {
        service.post(1,10,0); ListenerLifecycleTest.Approval.approved = null;
        service.signal(); shadowOf(Looper.getMainLooper()).idle();
        assertTrue(service.seen.isEmpty()); assertEquals(0,service.queries);
    }
}

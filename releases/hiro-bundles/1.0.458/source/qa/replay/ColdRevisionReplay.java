import android.app.Notification;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Looper;
import android.service.notification.StatusBarNotification;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk=37,manifest=Config.NONE,shadows={GrantReplay.Approval.class,ActionReplay.SmsDefaults.class})
public class ColdRevisionReplay {
    private final CountDownLatch gate = new CountDownLatch(1);
    private RemovedReplay fixture;

    @Before public void start() throws Exception {
        GrantReplay.Approval.granted = true;
        GrantReplay.Approval.queryDenied = false;
        fixture = new RemovedReplay();
        fixture.accepted();
        var f = fixture.service.getClass().getDeclaredField("g");
        f.setAccessible(true);
        QueueReplay.set(f.get(fixture.service),"h7.a","b",gate);
    }

    private StatusBarNotification notice(long stamp, String text, String action) {
        PendingIntent tap = PendingIntent.getBroadcast(fixture.app,321,new Intent(action)
                .setPackage(fixture.app.getPackageName()),PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(fixture.app,"sms").setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("1234").setContentText(text).addAction(new Notification.Action.Builder(0,"既読にする",tap)
                        .setSemanticAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ).build()).build();
        return new StatusBarNotification("test.sms","test.sms",41,null,12121,0,n,
                android.os.Process.myUserHandle(),null,stamp);
    }

    private void postCurrent(StatusBarNotification current) {
        Shadows.shadowOf(fixture.service).addActiveNotification(current);
        fixture.service.onNotificationPosted(current);
    }

    private void signal() throws Exception {
        gate.countDown();
        QueueReplay.cl("app.hiro.copysms.ColdNotification").getMethod("ready",CountDownLatch.class)
                .invoke(null,gate);
    }

    private void idle(long ms) { Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); }

    private long reads(String action) {
        return Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication()).getBroadcastIntents()
                .stream().filter(i -> action.equals(i.getAction())).count();
    }

    private void delayOld(boolean duringHandoff, boolean sameTime) throws Exception {
        postCurrent(notice(200,RemovedReplay.SMS,"sms.actual.read"));
        if (duringHandoff) signal();
        fixture.service.onNotificationPosted(notice(sameTime ? 200 : 199,"別のメッセージ","sms.obsolete.read"));
        if (!duringHandoff) signal();
        idle(5);
        assertEquals(1,reads("sms.actual.read"));
        assertEquals(0,reads("sms.obsolete.read"));
        assertEquals(0,fixture.service.getActiveNotifications().length);
    }

    @Test public void earlierRevisionArrivesWhileSettingsLoad() throws Exception { delayOld(false,false); }
    @Test public void earlierRevisionArrivesWhileReadyBatchAwaitsMainThread() throws Exception { delayOld(true,false); }
    @Test public void ambiguousSameMillisecondHandoffUsesTheLiveNotice() throws Exception { delayOld(true,true); }
    @Test public void equalClockWhileSettingsLoadUsesTheLiveNotice() throws Exception { delayOld(false,true); }

    private void clockSetBack(boolean handoff, boolean reordered) throws Exception {
        StatusBarNotification old = notice(300,"以前のメッセージ","sms.obsolete.read");
        StatusBarNotification live = notice(100,RemovedReplay.SMS,"sms.actual.read");
        if (reordered) {
            postCurrent(live);
            if (handoff) signal();
            fixture.service.onNotificationPosted(old);
        } else {
            postCurrent(old);
            fixture.service.cancelNotification(old.getKey());
            if (handoff) signal();
            postCurrent(live);
        }
        if (!handoff) signal();
        idle(5);
        assertEquals(1,reads("sms.actual.read"));
        assertEquals(0,reads("sms.obsolete.read"));
        assertEquals(0,fixture.service.getActiveNotifications().length);
    }

    @Test public void correctedWallClockWhileColdUsesNewActiveRevision() throws Exception { clockSetBack(false,false); }
    @Test public void correctedWallClockDuringHandoffUsesNewActiveRevision() throws Exception { clockSetBack(true,false); }
    @Test public void delayedHigherClockWhileColdCannotReplaceActiveRevision() throws Exception { clockSetBack(false,true); }
    @Test public void delayedHigherClockDuringHandoffCannotReplaceActiveRevision() throws Exception { clockSetBack(true,true); }

    @Test public void delayedRemovalOfObservedPreCorrectionCardKeepsActiveReplacement() throws Exception {
        StatusBarNotification old = notice(300,"以前のメッセージ","sms.obsolete.read");
        postCurrent(old);
        fixture.service.cancelNotification(old.getKey());
        postCurrent(notice(100,RemovedReplay.SMS,"sms.actual.read"));
        fixture.service.onNotificationRemoved(old,null,android.service.notification.NotificationListenerService.REASON_CANCEL);
        signal();
        idle(5);
        assertEquals(1,reads("sms.actual.read"));
        assertEquals(0,reads("sms.obsolete.read"));
        assertEquals(0,fixture.service.getActiveNotifications().length);
    }

    @Test public void duplicateCallbacksCannotExtendAQueuedCardsLifetime() throws Exception {
        StatusBarNotification n = notice(200,RemovedReplay.SMS,"sms.actual.read");
        postCurrent(n);
        idle(14500);
        fixture.service.onNotificationPosted(n);
        idle(600);
        QueueReplay arrival = new QueueReplay(); arrival.reset(); arrival.read=true; arrival.dismiss=true;
        assertEquals("123456",arrival.run(true,RemovedReplay.SMS));
        signal();
        idle(5);
        assertEquals(0,reads("sms.actual.read"));
        assertEquals(1,fixture.service.getActiveNotifications().length);
    }

    @Test public void revokedApprovalDoesNotReadQueuedNoticeOnHandoff() throws Exception {
        postCurrent(notice(200,RemovedReplay.SMS,"sms.actual.read"));
        fixture.service.onNotificationPosted(notice(199,"別のメッセージ","sms.obsolete.read"));
        GrantReplay.Approval.granted = false;
        signal();
        idle(5);
        assertEquals(0,reads("sms.actual.read"));
        assertEquals(1,fixture.service.getActiveNotifications().length);
    }
}

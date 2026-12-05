import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.service.notification.StatusBarNotification;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk=37, manifest=Config.NONE, shadows=ActionReplay.SmsDefaults.class)
public class NotificationSequenceReplay {
    private RemovedReplay fixture;
    @Before public void setup() throws Exception {
        fixture = new RemovedReplay();
        fixture.accepted();
    }
    private StatusBarNotification notice(int id, long stamp, String text, String action) {
        Context app = fixture.app;
        PendingIntent tap = PendingIntent.getBroadcast(app, id, new Intent(action)
                .setPackage(app.getPackageName()), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(app,"sms").setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("1234").setContentText(text).addAction(new Notification.Action.Builder(0,"既読にする",tap)
                        .setSemanticAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ).build()).build();
        return new StatusBarNotification("test.sms","test.sms",id,null,12121,0,n,
                android.os.Process.myUserHandle(),null,stamp);
    }
    private void deliver(StatusBarNotification n) {
        Shadows.shadowOf(fixture.service).addActiveNotification(n);
        fixture.service.onNotificationPosted(n);
    }
    private long sent(String action) {
        return Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication()).getBroadcastIntents()
                .stream().filter(i -> action.equals(i.getAction())).count();
    }
    private void accept(String body)throws Exception {
        QueueReplay delivery = new QueueReplay(); delivery.reset(); delivery.read = true; delivery.dismiss = true;
        assertEquals("123456",delivery.run(true,body));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
    @Test public void callbackAfterRemovalCannotStarveLiveDirectNotification() {
        StatusBarNotification gone = notice(41,100,RemovedReplay.SMS,"test.removed");
        fixture.service.onNotificationPosted(gone);
        fixture.service.onNotificationRemoved(gone,null,android.service.notification.NotificationListenerService.REASON_CANCEL);
        deliver(notice(42,101,RemovedReplay.SMS,"test.direct"));
        assertEquals(0,sent("test.removed"));assertEquals(1,sent("test.direct"));
        assertEquals(0,fixture.service.getActiveNotifications().length);
    }
    @Test public void staleCallbackForReplacedCardCannotClaimSmsFromLiveCard() {
        StatusBarNotification stale = notice(41,100,RemovedReplay.SMS,"test.stale");
        StatusBarNotification current = notice(41,101,"別のメッセージ","test.other");
        Shadows.shadowOf(fixture.service).addActiveNotification(current);
        fixture.service.onNotificationPosted(stale);
        deliver(notice(42,102,RemovedReplay.SMS,"test.direct"));
        assertEquals(0,sent("test.stale"));assertEquals(0,sent("test.other"));
        assertEquals(1,sent("test.direct"));
        assertEquals(1,fixture.service.getActiveNotifications().length);
    }
    @Test public void olderNotificationCallbackCannotReplaceNewerObservationBeforeSms() throws Exception {
        // Drain setup SMS by handling it in a separate, genuine card.
        deliver(notice(40,90,RemovedReplay.SMS,"test.setup"));
        String second = "ログイン用の認証コード：123456";
        StatusBarNotification current = notice(41,102,second,"test.newest");
        deliver(current);
        fixture.service.onNotificationPosted(notice(41,101,"別のメッセージ","test.old"));
        accept(second);
        assertEquals(0,sent("test.old"));assertEquals(1,sent("test.newest"));
        assertEquals(0,fixture.service.getActiveNotifications().length);
    }
    @Test public void changedVisibleMessageWithIdenticalKeyAndClockTimeStillGetsItsOwnRead() throws Exception {
        deliver(notice(41,100,RemovedReplay.SMS,"test.first"));
        String second = "ログイン用の認証コード：123456";
        accept(second);
        deliver(notice(41,100,second,"test.second"));
        assertEquals(1,sent("test.first"));assertEquals(1,sent("test.second"));
    }
    @Test public void discardedStaleCallbackCannotExtendOriginalSmsLifetime() {
        fixture.service.onNotificationPosted(notice(41,100,RemovedReplay.SMS,"test.stale"));
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(15001));
        deliver(notice(42,101,RemovedReplay.SMS,"test.late"));
        assertEquals(0,sent("test.stale"));assertEquals(0,sent("test.late"));
        assertEquals(1,fixture.service.getActiveNotifications().length);
    }
    @Test public void unchangedCodeOnlyPreviewCannotReadTwoDifferentMessages() throws Exception {
        String owner="io.github.jd1378.otphelper.NotificationListener";
        var g=QueueReplay.cl(owner).getDeclaredField("g"); g.setAccessible(true);
        QueueReplay.set(g.get(fixture.service),"h7.a","d",false);
        StatusBarNotification first = notice(41,100,"123456","test.old");
        deliver(first);assertEquals(1,sent("test.old"));
        String second="別のご依頼の認証コード：123456";
        accept(second);
        fixture.service.onNotificationPosted(first);
        assertEquals("unchanged first card must not get a second mark",1,sent("test.old"));
        deliver(notice(42,102,second,"test.direct"));
        assertEquals(1,sent("test.direct"));
    }
}

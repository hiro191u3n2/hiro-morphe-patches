package app.hiro.copysms;

import android.app.Notification;
import android.os.Bundle;
import android.os.Looper;
import android.os.UserHandle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk=37, manifest=Config.NONE, shadows=SmsNotificationActionsTest.SmsRole.class)
public class SmsEventOrderTest {
    private static final String APP = "example.sms";
    private static final String SENDER = "+819012345678";
    private static final String BODY = "動作確認用の認証コードは123456です。";
    private StubListener listener;

    public static final class StubListener extends NotificationListenerService {
        final Map<String,StatusBarNotification> active = new LinkedHashMap<>();
        int reads, confirmed;
        boolean revoked;
        public StatusBarNotification[] getActiveNotifications(String[] keys) {
            reads++;
            if (revoked) throw new SecurityException();
            assertEquals(1,keys.length);
            StatusBarNotification n = active.get(keys[0]);
            return n==null ? new StatusBarNotification[0] : new StatusBarNotification[]{n};
        }
        public void onNotificationPosted(StatusBarNotification n) {
            if (SmsEvents.match(this,n)) confirmed++;
        }
        void deliver(StatusBarNotification n) {
            active.put(n.getKey(),n);
            onNotificationPosted(n);
        }
    }

    @Before public void setup() throws Exception {
        // Android keeps elapsed time monotonic for a process. Robolectric resets it between
        // tests but reuses our application classloader. Isolate the two simulated processes.
        for (String name : new String[]{"messages", "posted", "claims"}) {
            java.lang.reflect.Field field = SmsEvents.class.getDeclaredField(name);
            field.setAccessible(true);
            Object pending = field.get(null);
            if (pending instanceof Map) ((Map<?,?>)pending).clear();
            else ((java.util.Collection<?>)pending).clear();
        }
        SmsNotificationActionsTest.SmsRole.defaultPackage=APP;
        listener = new StubListener();
    }

    private StatusBarNotification notice(String pkg, String text, int id, long time, int flags) {
        Notification n=new Notification();
        n.flags=flags;
        n.extras = new Bundle();
        n.extras.putCharSequence(Notification.EXTRA_TITLE,SENDER);
        n.extras.putCharSequence(Notification.EXTRA_TEXT,text);
        return new StatusBarNotification(pkg,pkg,id,null,1000,1000,n,UserHandle.of(0),null,time);
    }
    private void sms() { SmsEvents.accepted(SENDER,BODY,"123456"); }
    private void flush() { shadowOf(Looper.getMainLooper()).idle(); }

    @Test public void smsFirstOnlyOneMatchingPostIsConsumed() {
        sms();
        StatusBarNotification n=notice(APP,BODY,1,1,0);
        listener.deliver(n); listener.deliver(n); flush();
        assertEquals(1,listener.confirmed);
    }
    @Test public void notificationFirstIsMatchedToActiveNotification() {
        listener.deliver(notice(APP,BODY,1,1,0));
        assertEquals(0,listener.confirmed);
        sms(); flush();
        assertEquals(1,listener.reads);
        assertEquals(1,listener.confirmed);
        assertFalse(SmsEvents.replaying());
    }
    @Test public void notificationRemovedBeforeSmsIsIgnored() {
        listener.deliver(notice(APP,BODY,1,1,0)); listener.active.clear();
        sms(); flush();
        assertEquals(0,listener.confirmed);
    }
    @Test public void sameKeyRepostedAfterInitialObservationIsNotReplayed() {
        listener.deliver(notice(APP,BODY,1,1,0));
        StatusBarNotification other=notice(APP,BODY,1,2,0);
        listener.active.put(other.getKey(),other);
        sms(); flush();
        assertEquals(0,listener.confirmed);
    }
    @Test public void expiredEventsDoNotMatchInEitherOrder() {
        sms();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20));
        listener.deliver(notice(APP,BODY,1,1,0));
        assertEquals(0,listener.confirmed);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20));
        sms(); flush(); assertEquals(0,listener.confirmed);
    }
    @Test public void unrelatedGroupsAndOngoingAreIgnored() {
        sms();
        listener.deliver(notice("example.mail",BODY,1,1,0));
        listener.deliver(notice(APP,BODY,2,1,Notification.FLAG_GROUP_SUMMARY));
        listener.deliver(notice(APP,BODY,3,1,Notification.FLAG_ONGOING_EVENT));
        listener.deliver(notice(APP,BODY,4,1,Notification.FLAG_FOREGROUND_SERVICE));
        listener.deliver(notice(APP,"商品が発送されました",5,1,0));
        assertEquals(0,listener.confirmed);
        listener.deliver(notice(APP,BODY,6,1,0));
        assertEquals(1,listener.confirmed);
    }
    @Test public void redactedContentDoesNotConsumeAnSms() {
        sms(); listener.deliver(notice(APP,"プライベートな通知内容は表示されません",1,1,0));
        assertEquals(0,listener.confirmed);
        listener.deliver(notice(APP,BODY,2,1,0));
        assertEquals(1,listener.confirmed);
    }
    @Test public void notificationAccessRevokedBeforeReplayIsHandled() {
        listener.deliver(notice(APP,BODY,1,1,0)); listener.revoked=true;
        sms(); flush(); assertFalse(SmsEvents.replaying()); assertEquals(0,listener.confirmed);
    }
    @Test public void simultaneousCodesFromDistinctNotificationsRemainSeparate() {
        StatusBarNotification second=notice(APP,"別のご依頼の確認コードは654321です",2,1,0);
        listener.deliver(second);
        SmsEvents.accepted(SENDER,"別のご依頼の確認コードは654321です","654321");
        sms();
        listener.deliver(notice(APP,BODY,1,1,0));
        flush(); assertEquals(2,listener.confirmed);
    }
}

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Process;
import android.service.notification.StatusBarNotification;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk=37,manifest=Config.NONE,shadows={ActionReplay.SmsDefaults.class,AuthenticatedActionReplay.Lock.class})
public class AuthenticatedActionReplay {
    @Implements(android.app.KeyguardManager.class)
    public static class Lock extends org.robolectric.shadows.ShadowKeyguardManager {
        static boolean locked;
        static Runnable querying;
        @Implementation protected boolean isDeviceLocked() {
            if (querying != null) {
                Runnable event = querying;
                querying = null;
                event.run();
            }
            return locked;
        }
    }
    private RemovedReplay fixture;
    private static final String READ = "test.read.CURRENT";
    private static final String NEW = "test.read.REPLACEMENT";

    @Before public void setup() throws Exception {
        Lock.querying=null; Lock.locked=false;
        fixture = new RemovedReplay();
        fixture.accepted();
    }

    private Notification.Action button(String token, String title, int semantics) {
        return button(token,title,semantics,true);
    }
    private Notification.Action button(String token, String title, int semantics, boolean protectedAction) {
        PendingIntent op=PendingIntent.getBroadcast(fixture.app, 51,
                new Intent(token).setPackage(fixture.app.getPackageName()), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(0,title,op).setSemanticAction(semantics)
                .setAuthenticationRequired(protectedAction).build();
    }
    private StatusBarNotification card(long time, String text, Notification.Action... buttons) {
        Notification.Builder builder=new Notification.Builder(fixture.app,"sms").setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("1234").setContentText(text);
        for (Notification.Action button:buttons) builder.addAction(button);
        return new StatusBarNotification("test.sms","test.sms",81,null,12121,0,builder.build(),
                Process.myUserHandle(),null,time);
    }
    private void post(StatusBarNotification original, Runnable duringCheck) {
        Shadows.shadowOf(fixture.service).addActiveNotification(original);
        Lock.querying=duringCheck;
        fixture.service.onNotificationPosted(original);
        assertNull("Expected the authenticated offer to consult keyguard",Lock.querying);
    }
    private long sent(String token) {
        return Shadows.shadowOf(RuntimeEnvironment.getApplication()).getBroadcastIntents()
                .stream().filter(i -> token.equals(i.getAction())).count();
    }
    private void replace(StatusBarNotification old,StatusBarNotification replacement) {
        fixture.service.cancelNotification(old.getKey());
        Shadows.shadowOf(fixture.service).addActiveNotification(replacement);
    }
    private Notification.Action read(String token) {
        return button(token,"既読にする", Notification.Action.SEMANTIC_ACTION_MARK_AS_READ);
    }
    @Test public void withdrawalOfCardWhileCheckingUnlockStopsDispatch() {
        StatusBarNotification old=card(100,RemovedReplay.SMS,read(READ));
        post(old,()->fixture.service.cancelNotification(old.getKey()));
        assertEquals(0,sent(READ));
    }
    @Test public void sameTimestampReplacementWithOtherTextCannotReuseReadToken() {
        StatusBarNotification old=card(100,RemovedReplay.SMS,read(READ));
        StatusBarNotification other=card(100,"荷物が届きました",read(READ));
        post(old,()->replace(old,other));
        assertEquals(0,sent(READ));
        assertEquals(1,fixture.service.getActiveNotifications().length);
    }
    @Test public void unrelatedLiveActionSharingTokenInvalidatesTheOldOffer() {
        StatusBarNotification old=card(100,RemovedReplay.SMS,read(READ));
        Notification.Action delete=button(READ,"削除",Notification.Action.SEMANTIC_ACTION_DELETE);
        StatusBarNotification replacement=card(100,RemovedReplay.SMS,read(READ),delete);
        post(old,()->replace(old,replacement));
        assertEquals(0,sent(READ));
    }
    @Test public void newReadTokenCanFinishOnTheReplacementCallback() {
        StatusBarNotification old=card(100,RemovedReplay.SMS,read(READ));
        StatusBarNotification replacement=card(101,RemovedReplay.SMS,read(NEW));
        post(old,()->replace(old,replacement));
        fixture.service.onNotificationPosted(replacement);
        assertEquals(0,sent(READ));
        assertEquals(1,sent(NEW));
        assertEquals(0,fixture.service.getActiveNotifications().length);
    }

    @Test public void lockedFallbackCannotDispatchAfterPublisherWithdrawsIt() {
        Lock.locked=true;
        Notification.Action fallback=button(NEW,"既読にする",Notification.Action.SEMANTIC_ACTION_MARK_AS_READ,false);
        StatusBarNotification old=card(100,RemovedReplay.SMS,read(READ),fallback);
        StatusBarNotification replacement=card(100,RemovedReplay.SMS,read(READ));
        post(old,()->replace(old,replacement));
        assertEquals(0,sent(READ));
        assertEquals(0,sent(NEW));
    }
    @Test public void fallbackWhichNowRequiresUnlockCannotRunWhileLocked() {
        Lock.locked=true;
        Notification.Action fallback=button(NEW,"既読にする",Notification.Action.SEMANTIC_ACTION_MARK_AS_READ,false);
        StatusBarNotification old=card(100,RemovedReplay.SMS,read(READ),fallback);
        StatusBarNotification replacement=card(100,RemovedReplay.SMS,read(READ),read(NEW));
        post(old,()->replace(old,replacement));
        assertEquals(0,sent(READ));
        assertEquals(0,sent(NEW));
    }
    @Test public void sameUnprotectedFallbackRemainsAvailableWhileLocked() {
        Lock.locked=true;
        Notification.Action fallback=button(NEW,"既読にする",Notification.Action.SEMANTIC_ACTION_MARK_AS_READ,false);
        StatusBarNotification current=card(100,RemovedReplay.SMS,read(READ),fallback);
        post(current,()->{});
        assertEquals(0,sent(READ));
        assertEquals(1,sent(NEW));
    }
    @Test public void unchangedOfferCanReadAndDismissOnce() {
        StatusBarNotification current=card(100,RemovedReplay.SMS,read(READ));
        post(current,()->{});
        assertEquals(1,sent(READ));
        assertEquals(0,fixture.service.getActiveNotifications().length);
    }
}

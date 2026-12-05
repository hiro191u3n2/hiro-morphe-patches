import android.content.ClipData;
import android.content.ClipboardManager;
import android.app.Notification;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import org.robolectric.Shadows;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37, manifest=Config.NONE)
public class ModeReplay {
    @Test public void smsWorkAfterSwitchToNotificationModeIsDiscarded() throws Exception { check(true, false); }
    @Test public void notificationWorkAfterSwitchToSmsModeIsDiscarded() throws Exception { check(false, true); }
    @Test public void notificationWorkStillCompletesInNotificationMode() throws Exception { check(false, false); }

    private void check(boolean smsSource, boolean smsMode) throws Exception {
        OrderReplay app = new OrderReplay();
        app.reset();
        app.setup();
        Object data = app.receive("認証コード：123456");
        if (!smsSource) {
            app.reset();
            String name = "io.github.jd1378.otphelper.NotificationListener";
            NotificationListenerService listener = (NotificationListenerService) QueueReplay.cl(name).getConstructor().newInstance();
            QueueReplay.set(listener, "android.content.ContextWrapper", "mBase", app.context);
            QueueReplay.set(app.lastSettings, "h7.a", "f", QueueReplay.cl("a7.t").getField("e").get(null));
            QueueReplay.set(listener, name, "g", app.lastSettings);
            QueueReplay.set(listener, name, "h", app.lastHolder);
            QueueReplay.set(listener, name, "i", QueueReplay.cl("h7.b").getConstructor().newInstance());
            QueueReplay.set(listener, name, "j", app.lastIgnored);
            Notification notice = new Notification.Builder(app.context, "source")
                .setSmallIcon(android.R.drawable.ic_dialog_info).setContentText("認証コード：123456").build();
            String pkg = "test.notifications";
            StatusBarNotification posted = new StatusBarNotification(pkg, pkg, 17, "sample", 12000, 0, notice,
                android.os.Process.myUserHandle(), null, System.currentTimeMillis());
            Shadows.shadowOf(listener).addActiveNotification(posted);
            listener.onNotificationPosted(posted);
            var request = QueueReplay.class.getDeclaredField("request");
            request.setAccessible(true);
            assertNotNull(request.get(null));
            data = QueueReplay.get(QueueReplay.get(request.get(null), "b"), "e");
        }
        app.context.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("", "manual"));
        app.runDetection(data, true, true, smsMode);
        boolean deliver = smsSource == smsMode;
        assertEquals(deliver ? "123456" : "manual", app.clipboard());
        assertEquals(deliver ? 1 : 0, app.manager.getActiveNotifications().length);
    }
}

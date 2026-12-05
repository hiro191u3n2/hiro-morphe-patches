import android.app.Notification;
import android.content.Context;
import android.os.UserHandle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.concurrent.CountDownLatch;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37, manifest=Config.NONE)
public class ColdListenerReplay {
    @Test public void postedCallbackCannotBlockMainPendingInitialSettings() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        String listener = "io.github.jd1378.otphelper.NotificationListener";
        NotificationListenerService actual = (NotificationListenerService) Class.forName(listener).getConstructor().newInstance();
        QueueReplay.set(actual, "android.content.ContextWrapper", "mBase", app);
        Object parserSettings = QueueReplay.allocate("h7.a");
        CountDownLatch unloaded = new CountDownLatch(1) {
            @Override public void await() {
                fail("notification callback called unbounded await() while settings were unavailable");
            }
        };
        QueueReplay.set(parserSettings, "h7.a", "b", unloaded);
        QueueReplay.set(actual, listener, "g", parserSettings);
        StatusBarNotification sbn = new StatusBarNotification("example.sms","example.sms",10,null,
                12121,0,new Notification(),UserHandle.of(0),null,1L);
        actual.onNotificationPosted(sbn);
        assertEquals(1L, unloaded.getCount());
    }
}

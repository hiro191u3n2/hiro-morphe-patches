import android.content.Context;
import android.os.Looper;
import android.provider.Telephony;
import java.time.Duration;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,manifest=Config.NONE,shadows=SmsRoleReplay.RoleLookup.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class SmsRoleReplay {
    @Implements(Telephony.Sms.class)
    public static class RoleLookup {
        static String name;
        static RuntimeException unable;
        static int calls;
        @Implementation protected static String getDefaultSmsPackage(Context context) {
            calls++;
            if (unable != null) throw unable;
            return name;
        }
    }

    @Before public void reset() {
        RoleLookup.name = "test.sms";
        RoleLookup.unable = null;
        RoleLookup.calls = 0;
        new QueueReplay().reset();
    }

    @Test public void failedRoleQueryLeavesHistoryDisabledCopyAvailable() throws Exception {
        RoleLookup.unable = new SecurityException("role information unavailable");
        QueueReplay receiver = new QueueReplay();
        assertEquals("123456", receiver.run(true,RemovedReplay.SMS));
        assertEquals(1,RoleLookup.calls);
    }

    @Test public void unavailableRoleServiceKeepsReceiveAndMatchingIndependent() throws Exception {
        RoleLookup.unable = new IllegalStateException("role service unavailable");
        RemovedReplay f = new RemovedReplay();
        f.accepted();
        f.post(100,true);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1700));
        assertEquals(0,f.reads());
        assertEquals(1,f.service.getActiveNotifications().length);
    }

    @Test public void lookupRecoveryRequiresFreshMatchingNotificationFromCurrentDefault() throws Exception {
        RoleLookup.unable = new SecurityException("role temporarily inaccessible");
        RemovedReplay f = new RemovedReplay();
        f.accepted();
        RoleLookup.unable = null;
        RoleLookup.name = "different.sms";
        var old = f.post(100,true);
        assertEquals(0,f.reads());
        assertEquals(1,f.service.getActiveNotifications().length);
        RoleLookup.name = "test.sms";
        // Model the framework replacing the old binder record at this notification key.
        f.service.cancelNotification(old.getKey());
        f.post(101,true);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1,f.reads());
        assertEquals(0,f.service.getActiveNotifications().length);
    }

    @Test public void absentDefaultStillCopiesButNeverMarksOrClosesTheNotification() throws Exception {
        RoleLookup.name = null;
        RemovedReplay f = new RemovedReplay();
        f.accepted();
        f.post(100,true);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1700));
        assertEquals(0,f.reads());
        assertEquals(1,f.service.getActiveNotifications().length);
    }

    @Test public void ignoredSenderStillSkippedBeforeRoleLookup() throws Exception {
        QueueReplay.ignoreOrigin = true;
        RoleLookup.unable = new SecurityException("role information unavailable");
        assertNull(new QueueReplay().run(true,RemovedReplay.SMS));
        assertEquals(0,RoleLookup.calls);
    }
}

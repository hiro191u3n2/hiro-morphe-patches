package app.hiro.copysms;

import android.content.ComponentName;
import android.os.Looper;
import android.service.notification.StatusBarNotification;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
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
public class ColdRemovalTest {
    private ColdNotificationTest.Service service;
    @Before public void setup() {
        service=Robolectric.buildService(ColdNotificationTest.Service.class).create().get();
        ListenerLifecycleTest.Approval.approved=new ComponentName(service,"io.github.jd1378.otphelper.NotificationListener");
    }
    @After public void cleanup(){ ColdNotification.disconnect(service); }
    @Test public void removedBeforeSettingsReadyNeverRequeriesRemovedKey(){
        StatusBarNotification old=service.post(31,100,0);
        service.signal();
        ColdNotification.removed(service,old);
        // Simulate the source reusing the key at the same clock tick without a new delivery.
        service.active.put(old.getKey(),old);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(service.seen.isEmpty()); assertEquals(0,service.queries);
    }
    @Test public void staleRemovalKeepsNewerQueuedRevision(){
        StatusBarNotification old=service.post(32,100,0);
        service.post(32,110,0);
        ColdNotification.removed(service,old);
        service.signal();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(java.util.List.of(32),service.seen);
    }
}

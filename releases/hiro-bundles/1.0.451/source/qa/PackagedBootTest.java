package app.hiro.volumeace.qa;

import android.app.AlarmManager;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.preference.PreferenceManager;
import it.braincrash.volumeace.MyReceiver;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowAppWidgetManager;
import static org.junit.Assert.*;

/** Exercises the actual BOOT_COMPLETED receiver from the signed, translated APK. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE, sdk=37, shadows=PackagedBootTest.WidgetHost.class)
public class PackagedBootTest {
    @Implements(AppWidgetManager.class)
    public static class WidgetHost extends ShadowAppWidgetManager {
        static boolean placed;
        @Implementation protected int[] getAppWidgetIds(ComponentName provider) {
            return placed && provider.getClassName().equals("app.hiro.volumeace.AmberWidget")
                    ? new int[]{61} : new int[0];
        }
    }
    static class BootContext extends ContextWrapper {
        Intent serviceRequest;
        int calls;
        boolean restricted;
        BootContext() {super(RuntimeEnvironment.getApplication());}
        @Override public ComponentName startForegroundService(Intent intent) {
            serviceRequest = intent;
            calls++;
            if (restricted) throw new IllegalStateException("Background start restricted");
            return intent.getComponent();
        }
        @Override public void startActivity(Intent intent) {
            throw new AssertionError("Boot must not open an activity");
        }
    }
    @Test public void bootReceiverChecksCurrentPlacementAndStoredOptOut() {
        BootContext context = new BootContext();
        var prefs = PreferenceManager.getDefaultSharedPreferences(context);
        prefs.edit().clear().commit();
        MyReceiver receiver = new MyReceiver();
        Intent boot = new Intent(Intent.ACTION_BOOT_COMPLETED);
        WidgetHost.placed = false;
        receiver.onReceive(context, boot);
        assertEquals(0,context.calls);
        WidgetHost.placed = true;
        prefs.edit().putBoolean("keep_widget_updated",false).commit();
        receiver.onReceive(context,boot);
        assertEquals(0,context.calls);
        prefs.edit().remove("keep_widget_updated").commit();
        receiver.onReceive(context,boot);
        assertEquals(1,context.calls);
        assertEquals("it.braincrash.volumeace.LockServicePro",
                context.serviceRequest.getComponent().getClassName());
    }
    @Test public void deniedLockOnlyBootLeavesOneNonWakingRetry() {
        BootContext context = new BootContext();
        context.restricted=true;
        WidgetHost.placed=false;
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear()
                .putBoolean("lock_media",true).commit();
        MyReceiver receiver = new MyReceiver();
        Intent boot = new Intent(Intent.ACTION_BOOT_COMPLETED);
        receiver.onReceive(context,boot);
        receiver.onReceive(context,boot);
        var shadowAlarms=Shadows.shadowOf(context.getSystemService(AlarmManager.class));
        assertEquals(1,shadowAlarms.getScheduledAlarms().size());
        assertEquals(AlarmManager.ELAPSED_REALTIME,shadowAlarms.getScheduledAlarms().get(0).getType());
    }
}

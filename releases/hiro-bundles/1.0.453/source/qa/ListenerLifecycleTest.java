package app.hiro.copysms;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37, manifest=Config.NONE, shadows={ListenerLifecycleTest.Approval.class, ListenerLifecycleTest.Request.class})
public class ListenerLifecycleTest {
    @Implements(NotificationManager.class)
    public static class Approval {
        static ComponentName approved;
        @Implementation
        protected boolean isNotificationListenerAccessGranted(ComponentName requested) {
            return requested.equals(approved);
        }
    }

    @Implements(NotificationListenerService.class)
    public static class Request {
        static ComponentName last;
        @Implementation
        protected static void requestRebind(ComponentName requested) { last = requested; }
    }

    public static class Screen extends Activity {
        @Override public boolean hasWindowFocus() { return true; }
    }

    @Test public void receiverNeverUsesReadInboxToGateDeliveredSms() {
        final boolean[] receive = {false};
        Context context = new ContextWrapper(RuntimeEnvironment.getApplication()) {
            @Override public int checkSelfPermission(String permission) {
                assertEquals(Manifest.permission.RECEIVE_SMS, permission);
                return receive[0] ? PackageManager.PERMISSION_GRANTED : PackageManager.PERMISSION_DENIED;
            }
        };
        assertFalse(ListenerLifecycle.smsAllowed(context));
        receive[0] = true;
        assertTrue(ListenerLifecycle.smsAllowed(context));
    }

    @Test public void smsModeIsIdempotentAndRecoversUponSwitchingBack() {
        Context context = RuntimeEnvironment.getApplication();
        ComponentName receiver = new ComponentName(context, "io.github.jd1378.otphelper.SmsListener");
        PackageManager pm = context.getPackageManager();
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, pm.getComponentEnabledSetting(receiver));
        ListenerLifecycle.smsMode(context, true);
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, pm.getComponentEnabledSetting(receiver));
        ListenerLifecycle.smsMode(context, false);
        ListenerLifecycle.smsMode(context, false);
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, pm.getComponentEnabledSetting(receiver));
        ListenerLifecycle.smsMode(context, true);
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, pm.getComponentEnabledSetting(receiver));
    }

    @Test public void recoveryMakesOldDisabledComponentDiscoverableWithoutGrantingItAccess() {
        Context context = RuntimeEnvironment.getApplication();
        ComponentName service = new ComponentName(context,"io.github.jd1378.otphelper.NotificationListener");
        context.getPackageManager().setComponentEnabledSetting(service, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        ListenerLifecycle.restoreNotificationComponent(context);
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, context.getPackageManager().getComponentEnabledSetting(service));
        Approval.approved = new ComponentName(context,"another.Listener");
        Request.last = null;
        assertFalse(ListenerLifecycle.notificationAllowed(context));
        ListenerLifecycle.rebind(context);
        assertNull(Request.last);
        Approval.approved = service;
        assertTrue(ListenerLifecycle.notificationAllowed(context));
        ListenerLifecycle.rebind(context);
        assertEquals(service, Request.last);
    }

    @Test public void enablingFeatureOffersScopedSystemSettingsAndReturningRespectsGrant() {
        Screen screen = Robolectric.buildActivity(Screen.class).setup().get();
        ComponentName service = new ComponentName(screen,"io.github.jd1378.otphelper.NotificationListener");
        Approval.approved = null;
        Request.last = null;
        ListenerLifecycle.onScreenStart(screen);
        ListenerLifecycle.notificationActionToggled(false);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertNull(Shadows.shadowOf(screen).getNextStartedActivity());
        ListenerLifecycle.notificationActionToggled(true);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        Intent settings = Shadows.shadowOf(screen).getNextStartedActivity();
        assertEquals(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS, settings.getAction());
        assertEquals(service.flattenToString(), settings.getStringExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME));
        ListenerLifecycle.onScreenStart(screen);
        assertNull(Request.last);
        Approval.approved = service;
        ListenerLifecycle.notificationActionToggled(true);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertNull(Shadows.shadowOf(screen).getNextStartedActivity());
        assertEquals(service, Request.last);
    }
}

package app.hiro.copysms;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import java.lang.ref.WeakReference;

public final class ListenerLifecycle {
    private static final String APP = "io.github.jd1378.otphelper.";

    private static WeakReference<Activity> settingsHost = new WeakReference<>(null);
    private static boolean returningFromGrant;

    private ListenerLifecycle() {}

    public static void onScreenStart(Activity screen) {
        settingsHost = new WeakReference<>(screen);
        if (returningFromGrant) {
            returningFromGrant = false;
            rebind(screen);
        }
    }

    public static void notificationActionToggled(boolean enabled) {
        if (!enabled) return;
        // Only run for an explicit interaction with one of the two action switches.
        new Handler(Looper.getMainLooper()).post(() -> {
            Activity screen = settingsHost.get();
            if (screen == null || screen.isFinishing() || screen.isDestroyed()
                    || !screen.hasWindowFocus() || returningFromGrant) return;
            if (notificationAllowed(screen)) {
                rebind(screen);
                return;
            }
            Intent list = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
            Intent details = list;
            if (Build.VERSION.SDK_INT >= 30) {
                details = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                        new ComponentName(screen, APP + "NotificationListener").flattenToString());
            }
            try {
                screen.startActivity(details);
                returningFromGrant = true;
            } catch (ActivityNotFoundException noDetailsPage) {
                if (details == list) return;
                try {
                    screen.startActivity(list);
                    returningFromGrant = true;
                } catch (ActivityNotFoundException noListPage) {
                    // The app's existing Permissions screen remains available.
                }
            }
        });
    }

    public static void restoreNotificationComponent(Context context) {
        ComponentName service = new ComponentName(context, APP + "NotificationListener");
        PackageManager pm = context.getPackageManager();
        // A process interrupted between the stock disable/enable calls can leave the service hidden.
        if (pm.getComponentEnabledSetting(service) == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
            pm.setComponentEnabledSetting(service, PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                PackageManager.DONT_KILL_APP);
        }
    }

    public static void smsMode(Context context, boolean enabled) {
        PackageManager pm = context.getPackageManager();
        ComponentName receiver = new ComponentName(context, APP + "SmsListener");
        int state = pm.getComponentEnabledSetting(receiver);
        boolean alreadyEnabled = state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            || state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        if (state != PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                && state != PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                && state != PackageManager.COMPONENT_ENABLED_STATE_ENABLED) return;
        if (alreadyEnabled == enabled) return;
        pm.setComponentEnabledSetting(receiver, enabled ? PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            : PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
    }

    public static boolean smsAllowed(Context context) {
        return context.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean notificationAllowed(Context context) {
        ComponentName service = new ComponentName(context, APP + "NotificationListener");
        if (Build.VERSION.SDK_INT >= 27) {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            return manager != null && manager.isNotificationListenerAccessGranted(service);
        }
        String enabled = Settings.Secure.getString(context.getContentResolver(), "enabled_notification_listeners");
        if (enabled == null) return false;
        for (String value : enabled.split(":")) {
            if (service.equals(ComponentName.unflattenFromString(value))) return true;
        }
        return false;
    }

    public static void rebind(Context context) {
        if (!notificationAllowed(context)) return;
        try {
            NotificationListenerService.requestRebind(new ComponentName(context, APP + "NotificationListener"));
        } catch (SecurityException revokedDuringRequest) {
            if (notificationAllowed(context)) throw revokedDuringRequest;
        }
    }
}

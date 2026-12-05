package app.hiro.copysms;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.NotificationChannel;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.service.notification.StatusBarNotification;
import java.util.UUID;

public final class NotificationActionGuard {
    private static final String GENERATION = "app.hiro.copysms.generation";
    private static final String REFRESH = "app.hiro.copysms.refresh";
    private static final int DETECTED_ID = 2131230793;
    private static final int TOKEN_LENGTH = 36;

    // NotificationManager posts asynchronously. A caller can observe A after notify(B) returned.
    // Retain only the most recent opaque token and still require an active platform notification.
    private static String latestPosted;

    private NotificationActionGuard() {}

    // A click from a notification posted before this patch can only refresh that same legacy generation.
    private static final String LEGACY = "app.hiro.copysms.refreshLegacy";

    public static Bundle refresh(Bundle input) {
        Bundle fresh = new Bundle(input);
        fresh.putBoolean(LEGACY, input.getString(GENERATION) == null);
        return fresh;
    }

    public static Bundle prepare(Bundle input) {
        Bundle extras = new Bundle(input);
        boolean refresh = extras.getString(GENERATION) != null;
        if (!refresh) extras.putString(GENERATION, UUID.randomUUID().toString());
        extras.putBoolean(REFRESH, refresh);
        return extras;
    }

    public static PendingIntent pending(Context context, int request, Intent intent, int flags, Bundle owner) {
        String generation = owner.getString(GENERATION);
        intent.setClassName(context, "io.github.jd1378.otphelper.NotifActionReceiver");
        intent.setData(new Uri.Builder().scheme("otphelper-action").authority("local")
                .appendPath(generation).build());
        return PendingIntent.getBroadcast(context, request, intent, flags);
    }

    public static String workAction(Intent intent) {
        String action = intent.getAction();
        Uri data = intent.getData();
        if (data == null || action == null) return action;
        String token = data.getLastPathSegment();
        if (!"otphelper-action".equals(data.getScheme()) || !"local".equals(data.getAuthority())
                || token == null || token.length() != TOKEN_LENGTH) return null;
        return action + "|" + token;
    }

    public static String name(String encoded) {
        if (encoded == null) return null;
        int divider = encoded.indexOf('|');
        return divider < 0 ? encoded : encoded.substring(0, divider);
    }

    private static String token(String action) {
        if (action == null) return null;
        int divider = action.indexOf('|');
        return divider < 0 ? null : action.substring(divider + 1);
    }

    private static synchronized StatusBarNotification[] matching(NotificationManager manager, String generation) {
        if (latestPosted != null && !latestPosted.equals(generation)) return new StatusBarNotification[0];
        if (manager != null) {
            for (StatusBarNotification sbn : manager.getActiveNotifications()) {
                if (sbn.getId() != DETECTED_ID || sbn.getTag() != null || sbn.getNotification() == null
                        || sbn.getNotification().extras == null) continue;
                Bundle extras = sbn.getNotification().extras;
                if (extras.getString("packageName") == null) continue;
                String active = extras.getString(GENERATION);
                if (generation == null ? active == null : generation.equals(active))
                    return new StatusBarNotification[]{sbn};
            }
        }
        return new StatusBarNotification[0];
    }

    public static StatusBarNotification[] forWorker(NotificationManager manager, String encodedAction) {
        return encodedAction == null ? new StatusBarNotification[0] : matching(manager, token(encodedAction));
    }

    private static boolean blocked(NotificationManager manager, Notification notification) {
        if (Build.VERSION.SDK_INT < 37) return false;
        try {
            if (!manager.areNotificationsEnabled()) return true;
            NotificationChannel channel = manager.getNotificationChannel(notification.getChannelId());
            // The detected-code channel has no group. A normal return from notify() also occurs when blocked.
            return channel != null && channel.getImportance() == NotificationManager.IMPORTANCE_NONE;
        } catch (RuntimeException policyUnavailable) {
            // The framework enforces the user's policy on notify() when the query is unavailable.
            return false;
        }
    }

    public static synchronized void post(p3.r manager, String tag, int id, Notification notification) {
        if (blocked(manager.b, notification)) return;
        Bundle extras = notification.extras;
        boolean legacy = extras.getBoolean(LEGACY);
        if ((!legacy && !extras.getBoolean(REFRESH)) ||
                matching(manager.b, legacy ? null : extras.getString(GENERATION)).length != 0) {
            manager.b(tag, id, notification);
            CopyOrder.notificationSubmitted();
            latestPosted = extras.getString(GENERATION);
        }
    }

    public static synchronized void cancel(NotificationManager manager, String tag, int id, String encodedAction) {
        if (id == DETECTED_ID && tag == null && encodedAction != null &&
                matching(manager, token(encodedAction)).length != 0) manager.cancel(tag, id);
    }

    public static synchronized boolean copy(Context context, String code, boolean sensitive,
                                           boolean confirm, Notification expected) {
        if (expected == null || expected.extras == null) return false;
        String generation = expected.extras.getString(GENERATION);
        if (matching(context.getSystemService(NotificationManager.class), generation).length == 0) return false;
        return ClipboardWrite.write(context, code, sensitive, confirm);
    }
}

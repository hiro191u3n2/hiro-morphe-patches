package app.hiro.copysms;

import android.content.Context;
import android.provider.Telephony;
import android.os.Process;
import android.service.notification.StatusBarNotification;
import java.util.Locale;

/** Only associate an SMS-mode post-detection action with the actual SMS app. */
public final class SmsNotificationActions {
    private SmsNotificationActions() {}

    public static boolean fromDefaultSmsApp(Context context, StatusBarNotification notification) {
        if (context == null || notification == null || !Process.myUserHandle().equals(notification.getUser())) return false;
        try {
            String smsPackage = Telephony.Sms.getDefaultSmsPackage(context);
            return smsPackage != null && smsPackage.equals(notification.getPackageName());
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    public static String readActionTitle(CharSequence raw) {
        if (raw == null) return "";
        String title = raw.toString().trim();
        switch (title.toLowerCase(Locale.ROOT)) {
            case "mark as read":
            case "mark read":
            case "mark message as read":
            case "mark conversation as read":
            case "既読":
            case "既読にする":
            case "既読にマーク":
            case "メッセージを既読にする":
            case "既読としてマーク":
            case "既読に設定":
                return "mark as read";
            default:
                return "";
        }
    }

    public static String lineText(Object line) {
        return line == null ? "" : line.toString();
    }
}

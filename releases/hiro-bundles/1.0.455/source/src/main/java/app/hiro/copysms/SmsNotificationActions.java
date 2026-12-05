package app.hiro.copysms;

import android.content.Context;
import android.provider.Telephony;
import android.os.Process;
import android.service.notification.StatusBarNotification;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Only associate an SMS-mode post-detection action with the actual SMS app. */
public final class SmsNotificationActions {
    private static final Pattern EDGE_MARKS = Pattern.compile(
            "^[\\s\\p{Zs}\\u061c\\u200e\\u200f\\u2066-\\u2069]+|[\\s\\p{Zs}\\u061c\\u200e\\u200f\\u2066-\\u2069]+$");
    private static final Pattern SPACES = Pattern.compile("[\\s\\p{Zs}]+");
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

    static String normalizedTitle(CharSequence raw) {
        if (raw == null) return "";
        String text = Normalizer.normalize(raw, Normalizer.Form.NFKC);
        return SPACES.matcher(EDGE_MARKS.matcher(text).replaceAll("")).replaceAll(" ").toLowerCase(Locale.ROOT);
    }

    public static String readActionTitle(CharSequence raw) {
        switch (normalizedTitle(raw)) {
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
            case "既読に設定する":
            case "既読にマークする":
            case "既読として設定":
            case "既読として設定する":
                return "mark as read";
            default:
                return "";
        }
    }

    public static String lineText(Object line) {
        return line == null ? "" : line.toString();
    }
}

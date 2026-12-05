package app.hiro.copysms;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.os.Build;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

public final class ReadAction {
    private static final Pattern NONLOCAL = Pattern.compile("\\b(?:all|every|everything|unread)\\b");
    private ReadAction() {}

    private static boolean unsafeScope(CharSequence raw) {
        if (raw == null) return false;
        String text = Normalizer.normalize(raw, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        return text.contains("未読") || text.contains("一括") || text.contains("すべて")
                || text.contains("全て") || text.contains("全部")
                || text.contains("全件") || text.contains("全メッセージ") || text.contains("全通知")
                || NONLOCAL.matcher(text).find();
    }

    private static boolean lockedAction(Context context, Notification.Action[] actions, PendingIntent target) {
        if (Build.VERSION.SDK_INT < 31) return false;
        for (Notification.Action other : actions) {
            if (other != null && target.equals(other.actionIntent) && other.isAuthenticationRequired()) {
                KeyguardManager lock = context.getSystemService(KeyguardManager.class);
                return lock == null || lock.isDeviceLocked();
            }
        }
        return false;
    }

    public static boolean sendRead(Context context, Notification notification) {
        if (notification == null || notification.actions == null) return false;
        // Prefer a semantic action. Inspect labels only if the publisher gave no semantics.
        for (int pass = 0; pass < 2; pass++) {
            for (Notification.Action action : notification.actions) {
                if (action == null || action.actionIntent == null || unsafeScope(action.title) || action.getRemoteInputs() != null &&
                        action.getRemoteInputs().length != 0) continue;
                int semantic = Build.VERSION.SDK_INT >= 28 ? action.getSemanticAction() : 0;
                if (pass == 0) {
                    if (semantic != Notification.Action.SEMANTIC_ACTION_MARK_AS_READ) continue;
                } else if (semantic != 0 || SmsNotificationActions.readActionTitle(action.title).isEmpty()) {
                    continue;
                }
                if (lockedAction(context, notification.actions, action.actionIntent)) continue;
                try {
                    action.actionIntent.send();
                    return true;
                } catch (PendingIntent.CanceledException | SecurityException unavailable) {
                    // A cancelled/denied action was not dispatched. A publisher may supply a replacement.
                }
            }
        }
        return false;
    }
}

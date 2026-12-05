package app.hiro.copysms;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.os.Build;
import android.service.notification.NotificationListenerService;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.function.Supplier;

public final class ReadAction {
    private static final Pattern NONLOCAL = Pattern.compile("\\b(?:all|every|everything|unread)\\b");
    private ReadAction() {}

    private static boolean unsafeScope(CharSequence raw) {
        String text = SmsNotificationActions.normalizedTitle(raw);
        return text.contains("未読") || text.contains("一括") || text.contains("すべて")
                || text.contains("全て") || text.contains("全部")
                || text.contains("全件") || text.contains("全メッセージ") || text.contains("全通知")
                || NONLOCAL.matcher(text).find();
    }

    private static int semantics(Notification.Action action) {
        return Build.VERSION.SDK_INT >= 28 ? action.getSemanticAction() : 0;
    }

    private static boolean hasInput(Notification.Action action) {
        if (action.getRemoteInputs() != null && action.getRemoteInputs().length != 0) return true;
        return Build.VERSION.SDK_INT >= 26 && action.getDataOnlyRemoteInputs() != null
                && action.getDataOnlyRemoteInputs().length != 0;
    }

    // One PendingIntent can appear under more than one label. Sending it does not tell the
    // publisher which alias we picked, so require all aliases to be safe for this operation.
    private enum Eligibility { REJECT, READY, NEEDS_UNLOCK }

    private static Eligibility eligibleTarget(Notification.Action[] actions, Notification.Action selected) {
        boolean requiresUnlock = false;
        for (Notification.Action alias : actions) {
            if (alias == null || !selected.actionIntent.equals(alias.actionIntent)) continue;
            int semantic = semantics(alias);
            if (unsafeScope(alias.title) || hasInput(alias)
                    || (semantic != 0 && semantic != Notification.Action.SEMANTIC_ACTION_MARK_AS_READ)) return Eligibility.REJECT;
            if (semantic == 0 && alias != selected &&
                    SmsNotificationActions.readActionTitle(alias.title).isEmpty() &&
                    !SmsNotificationActions.normalizedTitle(selected.title).equals(SmsNotificationActions.normalizedTitle(alias.title))) {
                // Some publishers reuse one operation under Read and another untyped button.
                // Android dispatches the token, with no way to specify the intended button.
                return Eligibility.REJECT;
            }
            if (Build.VERSION.SDK_INT >= 31 && alias.isAuthenticationRequired()) requiresUnlock = true;
        }
        return requiresUnlock ? Eligibility.NEEDS_UNLOCK : Eligibility.READY;
    }

    private static boolean isReadAction(Notification.Action action) {
        if (action == null || action.actionIntent == null) return false;
        int semantic = semantics(action);
        return semantic == Notification.Action.SEMANTIC_ACTION_MARK_AS_READ
                || (semantic == 0 && !SmsNotificationActions.readActionTitle(action.title).isEmpty());
    }

    private static boolean stillOffered(Notification current, PendingIntent token, boolean unlockedForAction) {
        if (current == null || current.actions == null) return false;
        for (Notification.Action action : current.actions) {
            if (!isReadAction(action) || !token.equals(action.actionIntent)) continue;
            Eligibility status = eligibleTarget(current.actions, action);
            if (status == Eligibility.READY || (status == Eligibility.NEEDS_UNLOCK && unlockedForAction)) return true;
        }
        return false;
    }

    private static int rank(Notification.Action action) {
        // If both are offered, use the in-place read action. An Activity action can merely
        // open the app or be blocked by the platform when our listener runs in the background.
        int activity = Build.VERSION.SDK_INT >= 31 && action.actionIntent.isActivity() ? 2 : 0;
        return activity + (semantics(action) == Notification.Action.SEMANTIC_ACTION_MARK_AS_READ ? 0 : 1);
    }

    public static boolean sendRead(Context context, Notification notification) {
        return send(context, notification, null, null);
    }

    static boolean sendSmsRead(NotificationListenerService listener, Notification notification, Supplier<Notification> liveCard) {
        return send(listener, notification, listener, liveCard);
    }

    private static boolean send(Context context, Notification notification, NotificationListenerService smsListener,
                                Supplier<Notification> liveCard) {
        if (notification == null || notification.actions == null) return false;
        List<Notification.Action> choices = new ArrayList<>();
        for (Notification.Action action : notification.actions) {
            if (isReadAction(action)) choices.add(action);
        }
        choices.sort((first, second) -> Integer.compare(rank(first), rank(second)));
        boolean consultedKeyguard = false;
        for (Notification.Action action : choices) {
            try {
                Eligibility status = eligibleTarget(notification.actions, action);
                if (status == Eligibility.REJECT) continue;
                if (status == Eligibility.NEEDS_UNLOCK) {
                    consultedKeyguard = true;
                    KeyguardManager lock = context.getSystemService(KeyguardManager.class);
                    if (lock == null || lock.isDeviceLocked()) continue;
                }
                // After a platform lock lookup the original button, and any fallback,
                // must still be offered for this message with compatible requirements.
                if (consultedKeyguard && liveCard != null
                        && !stillOffered(liveCard.get(), action.actionIntent, status == Eligibility.NEEDS_UNLOCK)) continue;
                // An authentication-required action consults the platform keyguard.
                // Re-read the SMS-mode permission and switch after that call returns.
                if (smsListener != null && (SmsEvents.currentSettings(smsListener) & SmsActionSettings.READ) == 0)
                    return false;
                action.actionIntent.send();
                return true;
            } catch (PendingIntent.CanceledException | SecurityException unavailable) {
                // No dispatch. Try the next single-message action while the notification is active.
            }
        }
        return false;
    }
}

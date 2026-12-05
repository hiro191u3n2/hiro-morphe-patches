package app.hiro.copysms;

import android.app.Notification;
import android.content.res.Resources;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.StatusBarNotification;
import android.telephony.PhoneNumberUtils;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Decide whether a delivered SMS corresponds to the latest visible item in a notification. */
public final class SmsMatch {
    private SmsMatch() {}

    public static boolean matches(StatusBarNotification posted, String sender, String text, String code) {
        if (posted == null || posted.getNotification() == null || code == null || text == null) return false;
        try {
            Bundle extras = posted.getNotification().extras;
            if (extras == null) return false;
            String compact = norm(extras.getCharSequence(Notification.EXTRA_TEXT));
            if (hidden(compact)) return false;
            String title = norm(extras.getCharSequence(Notification.EXTRA_TITLE));
            String visible;
            if (extras.containsKey(Notification.EXTRA_MESSAGES)) {
                // Parse the final entry alone: a corrupt or outgoing entry must never
                // make an earlier incoming entry appear to be the latest one.
                Parcelable[] items = extras.getParcelableArray(Notification.EXTRA_MESSAGES);
                if (items == null || items.length == 0 || Build.VERSION.SDK_INT < 30) return false;
                List<Notification.MessagingStyle.Message> latest = Notification.MessagingStyle.Message
                        .getMessagesFromBundleArray(new Parcelable[]{items[items.length - 1]});
                if (latest.size() != 1 || latest.get(0).getSenderPerson() == null) return false;
                title = norm(latest.get(0).getSenderPerson().getName());
                visible = norm(latest.get(0).getText());
            } else if (extras.containsKey(Notification.EXTRA_TEXT_LINES)) {
                CharSequence[] lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
                if (lines == null || lines.length == 0) return false;
                visible = norm(lines[lines.length - 1]);
            } else {
                String big = norm(extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
                if (hidden(big)) return false;
                // Expanded BigText is a continuation of the collapsed preview. A
                // conflicting preview may represent a different message after an update.
                String preview = compact.replaceFirst("[. …]+$", "");
                visible = !big.isEmpty() && (compact.isEmpty() || big.startsWith(preview)) ? big : compact;
            }
            if (visible.isEmpty() || hidden(visible)) return false;
            String source = norm(sender);
            String expected = norm(text);
            String token = norm(code);
            if (token.length() < 4 || token.length() > 128 || expected.isEmpty()) return false;
            if (!token.matches("[A-Za-z0-9]+")) return false;
            StringBuilder pattern = new StringBuilder("(?<![A-Za-z0-9])(?<![0-9]-)");
            for (int i = 0; i < token.length(); i++) {
                if (i != 0) pattern.append("[ -]?");
                pattern.append(token.charAt(i));
            }
            Pattern codePattern = Pattern.compile(pattern.append("(?![A-Za-z0-9]|-[0-9])").toString());
            Matcher onScreen = codePattern.matcher(visible);
            if (!onScreen.find()) return false;
            boolean phoneComparison = phone(source) && phone(title);
            if (phoneComparison && !samePhone(source, title)) return false;
            if (phoneComparison || (senderLabel(source) && source.equalsIgnoreCase(title))) return true;

            // No reliable sender in the public preview: require matching surrounding
            // message text on the same side of the displayed code. An isolated number
            // or a match on time, a notification title or a prior item is insufficient.
            Matcher inSms = codePattern.matcher(expected);
            if (!inSms.find()) return false;
            return adjacent(expected, inSms.start(), visible, onScreen.start(), -1)
                    || adjacent(expected, inSms.end(), visible, onScreen.end(), 1);
        } catch (RuntimeException malformedOrUnavailable) {
            return false;
        }
    }

    private static boolean adjacent(String a, int x, String b, int y, int direction) {
        int letters = 0;
        if (direction < 0) { x--; y--; }
        while (x >= 0 && x < a.length() && y >= 0 && y < b.length()) {
            char c = a.charAt(x);
            if (Character.toLowerCase(c) != Character.toLowerCase(b.charAt(y))) break;
            if (Character.isLetterOrDigit(c) && ++letters >= 3) return true;
            x += direction;
            y += direction;
        }
        return false;
    }

    private static boolean senderLabel(String value) {
        return !value.isEmpty() && !value.equalsIgnoreCase("unknown sender")
                && !value.equalsIgnoreCase("unknown") && !value.equals("不明な送信者")
                && !value.equals("不明");
    }

    private static boolean phone(String value) {
        return value.matches("\\+?[0-9() .-]*[0-9][0-9() .-]*") && value.replaceAll("[^0-9]", "").length() >= 3;
    }

    private static boolean samePhone(String a, String b) {
        String x = a.replaceAll("[() .-]", "");
        String y = b.replaceAll("[() .-]", "");
        if (x.equals(y)) return true;
        String region = x.startsWith("+81") || y.startsWith("+81") ? "JP" : Locale.getDefault().getCountry();
        if (region.isEmpty()) return false;
        String canonical = PhoneNumberUtils.formatNumberToE164(x, region);
        return canonical != null && canonical.equals(PhoneNumberUtils.formatNumberToE164(y, region));
    }

    private static String norm(CharSequence raw) {
        if (raw == null) return "";
        String normalized = Normalizer.normalize(raw, Normalizer.Form.NFKC);
        StringBuilder out = new StringBuilder(normalized.length());
        boolean space = false;
        for (int i = 0; i < normalized.length(); ) {
            int c = normalized.codePointAt(i);
            i += Character.charCount(c);
            if (Character.getType(c) == Character.FORMAT) continue;
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) { space = true; continue; }
            if (space && out.length() > 0) out.append(' ');
            space = false;
            int digit = Character.digit(c, 10);
            out.appendCodePoint(digit < 0 ? c : '0' + digit);
        }
        return out.toString();
    }

    private static boolean hidden(String value) {
        if (value.isEmpty()) return false;
        if (value.equalsIgnoreCase("Sensitive notification content hidden")
                || value.equals("プライベートな通知内容は表示されません")) return true;
        // This is only the localized placeholder string, never message content.
        Resources sys = Resources.getSystem();
        int res = sys.getIdentifier("redacted_notification_message", "string", "android");
        return res != 0 && value.equals(norm(sys.getString(res)));
    }
}

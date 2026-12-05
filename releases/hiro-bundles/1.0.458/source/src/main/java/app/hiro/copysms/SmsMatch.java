package app.hiro.copysms;

import android.app.Notification;
import android.app.Person;
import android.net.Uri;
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
        return strength(posted, sender, text, code) > 0;
    }

    static final class Visible {
        final String title, telephone, text;
        Visible(String title, String telephone, String text) {
            this.title = title;
            this.telephone = telephone;
            this.text = text;
        }
    }

    static Visible current(StatusBarNotification posted) {
        if (posted == null || posted.getNotification() == null) return null;
        try {
            Bundle extras = posted.getNotification().extras;
            if (extras == null) return null;
            // An SMS-RECEIVED event identifies a single origin, never a group conversation.
            if (extras.containsKey(Notification.EXTRA_IS_GROUP_CONVERSATION)) {
                if (!Boolean.FALSE.equals(extras.get(Notification.EXTRA_IS_GROUP_CONVERSATION))) return null;
            } else if (extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) != null) {
                // Legacy MessagingStyle uses a conversation title to indicate a group.
                return null;
            }
            String compact = norm(extras.getCharSequence(Notification.EXTRA_TEXT));
            if (hidden(compact)) return null;
            String title = norm(extras.getCharSequence(Notification.EXTRA_TITLE));
            String visible;
            String telephone = "";
            if (extras.containsKey(Notification.EXTRA_MESSAGES)
                    || extras.containsKey(Notification.EXTRA_HISTORIC_MESSAGES)
                    || Notification.MessagingStyle.class.getName().equals(extras.getString(Notification.EXTRA_TEMPLATE))) {
                // Parse the final entry alone: a corrupt or outgoing entry must never
                // make an earlier incoming entry appear to be the latest one.
                Parcelable[] items = extras.getParcelableArray(Notification.EXTRA_MESSAGES);
                if (items == null || items.length == 0 || Build.VERSION.SDK_INT < 30) return null;
                List<Notification.MessagingStyle.Message> latest = Notification.MessagingStyle.Message
                        .getMessagesFromBundleArray(new Parcelable[]{items[items.length - 1]});
                if (latest.size() != 1 || latest.get(0).getSenderPerson() == null) return null;
                Person author = latest.get(0).getSenderPerson();
                Person self = extras.getParcelable(Notification.EXTRA_MESSAGING_PERSON);
                if (self != null && samePerson(author,self)) return null;
                if (!directThread(items, author, self, latest.get(0).getTimestamp())) return null;
                telephone = telUri(author);
                title = norm(author.getName());
                visible = norm(latest.get(0).getText());
            } else if (extras.containsKey(Notification.EXTRA_TEXT_LINES)) {
                CharSequence[] lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
                if (lines == null || lines.length == 0) return null;
                visible = norm(lines[lines.length - 1]);
            } else {
                String big = norm(extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
                if (hidden(big)) return null;
                // Expanded BigText is a continuation of the collapsed preview. A
                // conflicting preview may represent a different message after an update.
                String preview = compact.replaceFirst("[. …]+$", "");
                visible = !big.isEmpty() && (compact.isEmpty() || big.startsWith(preview)) ? big : compact;
            }
            if (visible.isEmpty() || hidden(visible)) return null;
            return new Visible(title, telephone, visible);
        } catch (RuntimeException malformedOrUnavailable) {
            return null;
        }
    }

    // Exact wording outranks a truncated preview, which outranks a code-only card.
    // The numbers are compared only among locally accepted messages.
    static int strength(StatusBarNotification posted, String sender, String text, String code) {
        return strength(current(posted), sender, text, code);
    }

    static int strength(Visible card, String sender, String text, String code) {
        if (card == null || code == null || text == null) return 0;
        try {
            String visible = comparableBody(card.text);
            String title = card.title;
            String telephone = card.telephone;
            String source = norm(sender);
            String expected = comparableBody(norm(text));
            String token = norm(code);
            if (token.length() < 4 || token.length() > 128 || expected.isEmpty()) return 0;
            if (!token.matches("[A-Za-z0-9]+")) return 0;
            StringBuilder pattern = new StringBuilder("(?<![A-Za-z0-9])(?<![0-9][ -])(?<![0-9][ -]{2})(?<![0-9][ -]{3})");
            for (int i = 0; i < token.length(); i++) {
                if (i != 0) pattern.append("[ -]{0,3}");
                pattern.append(token.charAt(i));
            }
            Pattern codePattern = Pattern.compile(pattern.append("(?![A-Za-z0-9]|[ -]{1,3}[0-9])").toString());
            boolean verifiedSender;
            if (!telephone.isEmpty() && phone(source)) {
                if (!samePhone(source,telephone)) return 0;
                verifiedSender = true;
            } else if (phone(source) && phone(title)) {
                if (!samePhone(source,title)) return 0;
                verifiedSender = true;
            } else {
                verifiedSender = senderLabel(source) && source.equalsIgnoreCase(title);
            }
            Matcher shown = codePattern.matcher(visible);
            if (!shown.find()) return 0;
            Matcher sms = codePattern.matcher(expected);
            if (!sms.find()) return 0;
            if (shown.start() == 0 && shown.end() == visible.length()) return verifiedSender ? 1 : 0;
            return previewStrength(expected, sms, visible, shown, verifiedSender);
        } catch (RuntimeException malformedOrUnavailable) {
            return 0;
        }
    }

    private static final Pattern LONG_DIGIT_JOIN = Pattern.compile("(?<=[0-9])-{4,}(?=[0-9])");

    private static String comparableBody(String text) {
        // The stock extractor removes all ASCII hyphens inside a numeric token.
        // Keep one separator here so the existing partial-number guards also see it.
        if (text.contains("----")) text = LONG_DIGIT_JOIN.matcher(text).replaceAll("-");
        return SmsFormats.separateVisibleTimeFields(text);
    }

    private static String telUri(Person person) {
        String value = person.getUri();
        if (value == null) return "";
        Uri uri = Uri.parse(value);
        if (!"tel".equalsIgnoreCase(uri.getScheme())) return "";
        String number = norm(uri.getSchemeSpecificPart());
        return phone(number) ? number : "";
    }

    private static boolean directThread(Parcelable[] current, Person author, Person self, long latestTime) {
        // Inspect only the public sender and timestamp metadata of current MessagingStyle
        // entries. Their message bodies and the separate historic array are never consulted.
        for (int i = 0; i < current.length - 1; i++) {
            if (!(current[i] instanceof Bundle)) return false;
            Bundle entry = (Bundle)current[i];
            Object stamp = entry.get("time");
            if (!(stamp instanceof Long) || (long)stamp > latestTime) return false;
            Object sender = entry.get("sender_person");
            if (sender != null && !(sender instanceof Person)) return false;
            Person prior = (Person)sender;
            if (prior == null) {
                Object legacy = entry.get("sender");
                if (legacy == null) continue; // The platform's own outgoing message.
                if (!(legacy instanceof CharSequence)) return false;
                prior = new Person.Builder().setName((CharSequence)legacy).build();
            }
            if (self != null && samePerson(prior, self)) continue;
            if (!samePeer(prior, author)) return false;
        }
        return true;
    }

    private static String phoneIdentity(Person person) {
        String uriPhone = telUri(person);
        if (!uriPhone.isEmpty()) return uriPhone;
        String label = norm(person.getName());
        return phone(label) ? label : "";
    }

    private static boolean samePeer(Person a, Person b) {
        String x = phoneIdentity(a), y = phoneIdentity(b);
        if (!x.isEmpty() && !y.isEmpty()) return samePhone(x, y);
        boolean uris = a.getUri() != null && !a.getUri().isEmpty()
                && b.getUri() != null && !b.getUri().isEmpty();
        if (uris && !a.getUri().equals(b.getUri())) return false;
        if (a.getKey() != null && !a.getKey().isEmpty() && b.getKey() != null && !b.getKey().isEmpty())
            return a.getKey().equals(b.getKey());
        if (uris) return true;
        String name = norm(a.getName());
        return !name.isEmpty() && name.equalsIgnoreCase(norm(b.getName()));
    }

    private static boolean samePerson(Person author, Person self) {
        // An app-assigned identity can remain stable when the account's telephone alias changes.
        if (author.getKey() != null && !author.getKey().isEmpty()
                && author.getKey().equals(self.getKey())) return true;
        return samePeer(author,self);
    }

    private static int previewStrength(String expected, Matcher sms, String visible, Matcher shown, boolean verifiedSender) {
        String before = expected.substring(0,sms.start()).trim().toLowerCase(Locale.ROOT);
        String after = expected.substring(sms.end()).trim().toLowerCase(Locale.ROOT);
        String left = visible.substring(0,shown.start()).replaceFirst("^\\.{2,}", "").trim().toLowerCase(Locale.ROOT);
        String right = visible.substring(shown.end()).replaceFirst("\\.{2,}$", "").trim().toLowerCase(Locale.ROOT);
        // The code anchors both sides. Ignore a cropped preview or an app-added prefix/suffix
        // only when one complete interval contains the other; reject conflicting sender names
        // or transaction descriptions even when the generic words nearest the digits match.
        if (!(before.endsWith(left) || left.endsWith(before))) return 0;
        if (!(after.startsWith(right) || right.startsWith(after))) return 0;
        String common = (left.length() < before.length() ? left : before) +
                (right.length() < after.length() ? right : after);
        if (!verifiedSender && common.codePoints().filter(Character::isLetterOrDigit).limit(3).count() < 3) return 0;
        if (common.isEmpty()) return 0;
        boolean exact = left.equals(before) && right.equals(after);
        return (exact ? 4 : 2) + (verifiedSender ? 1 : 0);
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
            if (c == 0x2010 || c == 0x2011) c = '-';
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

package app.hiro.copysms;

import android.os.Build;
import java.text.Normalizer;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** An additional bounded, label-based match for Japanese verification messages. */
public final class SmsFormats {
    private SmsFormats() {}

    private static final String DIGIT = "[0-9０-９]";
    private static final String ASCII = "[0-9０-９A-Za-zＡ-Ｚａ-ｚ]";
    private static final String SPACE = "[\\s\\p{Zs}]";
    private static final String DIVIDER = "[\\s\\p{Zs}\\-－‐‑]";
    private static final String GROUP = DIVIDER + "{1,3}";
    private static final String CODE = "(?:コード|ｺｰﾄﾞ)";
    private static final String PASSWORD = "(?:パスワード|ﾊﾟｽﾜｰﾄﾞ)";
    private static final String ONE_TIME = "(?:ワンタイム|ﾜﾝﾀｲﾑ)";
    private static final String LOGIN = "(?:ログイン|ﾛｸﾞｲﾝ)";
    private static final String LABEL = "((?:認証|確認|" + LOGIN + "|セキュリティ|ｾｷｭﾘﾃｨ|"
            + ONE_TIME + "|本人確認|SMS認証)(?:用の?|の)?" + CODE
            + "|(?<![\\p{L}\\p{N}])" + CODE + "|" + ONE_TIME + "(?:" + PASSWORD + "|番号)|(?:SMS)?認証(?:用の?)?番号"
            + "|本人確認(?:用の?)?番号|(?:" + LOGIN + "|認証)(?:用の?|の)確認番号)";
    private static final String TOKEN = "(" + DIGIT + "{4}" + GROUP + DIGIT + "{4}|"
            + DIGIT + "{3}" + GROUP + DIGIT + "{3}|" + DIGIT + "{2}(?:" + GROUP + DIGIT + "{2}){1,3}|"
            + DIGIT + "(?:" + GROUP + DIGIT + "){3,7}|" + ASCII + "{4,12})";
    private static final String CLOSE = "[」』】］\\]）)]";
    private static final String AFTER_TOKEN = "(?!" + ASCII + "|[\\-－/／.,，：:]" + DIGIT + "|" + GROUP + DIGIT
            + "|" + CLOSE + "?" + SPACE + "{0,3}(?:円|ドル|USD|年|月|秒|分|％|%|ポイント))";
    private static final String OPEN = "[「『【［\\[（(]?";
    private static final Pattern FORWARD = Pattern.compile(LABEL + "(?:" + SPACE + "*" + CLOSE + ")?" + SPACE + "*(?:は|が)?" + SPACE
            + "*[：:＝=]?" + SPACE + "*" + OPEN + SPACE + "*" + TOKEN + AFTER_TOKEN);
    // An optional single service name in "123456 は Google の確認コード". A brand followed
    // only by the generic word "code" could identify a product or a booking.
    private static final String SERVICE = "[A-Za-zＡ-Ｚａ-ｚ][A-Za-zＡ-Ｚａ-ｚ0-9０-９.-]{0,22}" + ASCII
            + SPACE + "{0,3}の" + SPACE + "{0,3}(?!" + CODE + ")";
    private static final Pattern REVERSE = Pattern.compile("(?<![0-9０-９A-Za-zＡ-Ｚａ-ｚ])(?<![0-9０-９][\\-－/／. ])" + TOKEN
            + CLOSE + "?" + SPACE + "*(?:は|が)" + SPACE + "*(?:あなたの|お客様の|" + SERVICE + ")?" + LABEL);

    private static final Pattern NON_CODE = Pattern.compile(
            "(?<![0-9０-９])(?:[0-9０-９]{1,15}(?:[,，.．][0-9０-９]{1,3})*" + SPACE + "{0,3}(?:円|ドル|ポイント)"
            + "|[12１２][09０９][0-9０-９]{2}年(?:[0-9０-９]{1,2}月(?:[0-9０-９]{1,2}日)?)?)");
    private static final Pattern PHONE = Pattern.compile("(?<![0-9０-９])(?:[0０][0-9０-９]{1,4}|[+＋][8８][1１]" + DIVIDER + "{0,2}[0-9０-９]{1,3})"
            + DIVIDER + "{1,2}[0-9０-９]{1,4}" + DIVIDER + "{1,2}[0-9０-９]{3,4}(?![0-9０-９])");

    /** Mask only unambiguous non-code spans in the temporary fallback search text.
     * Keep its length intact so UI selections index the original message. */
    public static String legacyText(String text, Object configured, Object defaults) {
        if (Build.VERSION.SDK_INT < 37 || text == null || !configured.equals(defaults)) return text;
        List<?> phrases = (List<?>) configured;
        if (!(phrases.contains("認証番号") || phrases.contains("コード") || phrases.contains("ワンタイム"))
                || !(text.contains("認証") || text.contains("ワンタイム") || text.contains("本人確認")
                || text.contains("セキュリティ") || text.contains("ログイン"))) return text;
        StringBuilder safe = null;
        for (int kind = 0; kind < 2; kind++) {
            Matcher m = (kind == 0 ? NON_CODE : PHONE).matcher(text);
            while (m.find()) {
                if (kind == 1) {
                    String nearby = text.substring(Math.max(0,m.start()-30), Math.min(text.length(),m.end()+24));
                    if (!(nearby.contains("電話") || nearby.contains("問い合わせ") || nearby.contains("連絡先")
                            || nearby.contains("フリーダイヤル") || nearby.contains("TEL"))) continue;
                }
                if (safe == null) safe = new StringBuilder(text);
                for (int i=m.start(); i<m.end(); i++) if (Character.isDigit(text.charAt(i))) safe.setCharAt(i,'・');
            }
        }
        return safe == null ? text : safe.toString();
    }

    public static final class Match {
        public final Matcher matcher;
        public final int phraseGroup;
        public final int codeGroup;

        Match(Matcher matcher, int phraseGroup, int codeGroup) {
            this.matcher = matcher;
            this.phraseGroup = phraseGroup;
            this.codeGroup = codeGroup;
        }

        public String code() { return canonical(matcher.group(codeGroup)); }
    }

    public static Match match(String message, Object configured, Object defaults) {
        if (Build.VERSION.SDK_INT < 37 || message == null || !(configured instanceof List)) return null;
        List<?> phrases = (List<?>) configured;
        if (phrases.isEmpty() || !(message.contains("コード") || message.contains("ｺｰﾄﾞ") || message.contains("番号")
                || message.contains("パスワード") || message.contains("ﾊﾟｽﾜｰﾄﾞ"))) return null;
        boolean usingDefaults = phrases.equals(defaults);
        Match forward = first(FORWARD.matcher(message), 1, 2, phrases, usingDefaults);
        if (forward != null) return forward;
        return first(REVERSE.matcher(message), 2, 1, phrases, usingDefaults);
    }

    private static Match first(Matcher matcher, int phraseGroup, int codeGroup, List<?> phrases, boolean usingDefaults) {
        while (matcher.find()) {
            // Match against the original SMS so Japanese halfwidth dakuten retain their UI offsets.
            String rawLabel = matcher.group(phraseGroup);
            String label = Normalizer.normalize(rawLabel, Normalizer.Form.NFKC);
            String family = label.endsWith("コード") ? "コード"
                    : label.endsWith("パスワード") ? "パスワード" : "認証番号";
            if (!phrases.contains(rawLabel) && !phrases.contains(label) && !(label.contains(family) && phrases.contains(family))
                    && !(label.startsWith("ワンタイム") && phrases.contains("ワンタイム"))
                    && !(usingDefaults && label.endsWith("番号") && phrases.contains("認証番号"))) continue;
            String code = canonical(matcher.group(codeGroup));
            // Don't reinterpret a plain English word after a Japanese label as a new token.
            for (int i = 0; i < code.length(); i++) {
                if (code.charAt(i) >= '0' && code.charAt(i) <= '9') return new Match(matcher, phraseGroup, codeGroup);
            }
        }
        return null;
    }

    private static String canonical(String raw) {
        StringBuilder copy = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c >= '０' && c <= '９') c = (char)(c - '０' + '0');
            else if (c >= 'Ａ' && c <= 'Ｚ') c = (char)(c - 'Ａ' + 'A');
            else if (c >= 'ａ' && c <= 'ｚ') c = (char)(c - 'ａ' + 'a');
            if (c >= '0' && c <= '9' || c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z') copy.append(c);
        }
        return copy.toString();
    }

    /** Preserve stock literal masking and also mask the original formatting of the detected code. */
    public static String mask(String text, String code, String zeros) {
        if (Build.VERSION.SDK_INT < 37 || code.length() < 4 || code.length() > 64
                || !code.matches("[0-9A-Za-z]+")) return text.replace(code, zeros);
        StringBuilder token = new StringBuilder();
        for (int i = 0; i < code.length(); i++) {
            char c = code.charAt(i);
            if (i > 0) token.append(DIVIDER).append("{0,3}");
            token.append('[').append(c).append((char)(c + 0xFEE0)).append(']');
        }
        return Pattern.compile(token.toString()).matcher(text).replaceAll(Matcher.quoteReplacement(zeros));
    }
}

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
    private static final String WIDTH = "(?:[(（]([4-9４-９]|[1１][0-2０-２])桁[）)])?";
    private static final Pattern FORWARD = Pattern.compile(LABEL + "(?:" + SPACE + "*" + CLOSE + ")?" + WIDTH + SPACE + "*(?:は|が)?" + SPACE
            + "*[：:＝=]?" + SPACE + "*" + OPEN + SPACE + "*" + TOKEN + AFTER_TOKEN);
    // An optional single service name in "123456 は Google の確認コード". A brand followed
    // only by the generic word "code" could identify a product or a booking.
    private static final String SERVICE = "[A-Za-zＡ-Ｚａ-ｚ][A-Za-zＡ-Ｚａ-ｚ0-9０-９.-]{0,22}" + ASCII
            + SPACE + "{0,3}の" + SPACE + "{0,3}(?!" + CODE + ")";
    private static final Pattern REVERSE = Pattern.compile("(?<![0-9０-９A-Za-zＡ-Ｚａ-ｚ])(?<![0-9０-９][\\-－/／. ])" + TOKEN
            + CLOSE + "?" + SPACE + "*(?:は|が)" + SPACE + "*(?:あなたの|お客様の|" + SERVICE + ")?" + LABEL);

    private static final String HORIZONTAL = "[\\t\\p{Zs}]";
    private static final String YEAR = "(?:[1１][9９]|[2２][0０])" + DIGIT + "{2}";
    private static final String DATE_DIVIDER = "[./／．－-]";
    private static final String DATE = YEAR + "(?:年" + DIGIT + "{1,2}月(?:" + DIGIT + "{1,2}日)?|"
            + DATE_DIVIDER + DIGIT + "{1,2}" + DATE_DIVIDER + DIGIT + "{1,2})(?!" + DIGIT + ")";
    private static final String HOUR = "(?:[01０１]?" + DIGIT + "|[2２][0-3０-３])";
    private static final String MINUTE = "[0-5０-５]" + DIGIT;
    private static final String CLOCK = HOUR + "(?:[:：]" + MINUTE + "(?:[:：]" + MINUTE + ")?|時(?:" + MINUTE + "分)?)(?!" + DIGIT + ")";
    private static final String DURATION = DIGIT + "{1,4}" + HORIZONTAL + "{0,3}(?:秒|分|時間|日)";
    // A wrapped code can span lines. Split only when the next line begins with a time, date or duration.
    private static final Pattern TIME_LINE = Pattern.compile("(\\r\\n|[\\r\\n\\u2028\\u2029])"
            + HORIZONTAL + "*+(?:" + DATE + "|" + CLOCK + "|" + DURATION + ")");

    // SMS applications may collapse line breaks to spaces in a notification preview.
    // Keep an explicit validity field separate from the preceding verification digits.
    private static final Pattern SPACE_BEFORE_TIME = Pattern.compile(" (?=(?:" + DATE + "|" + CLOCK + "|" + DURATION + "))");

    static String separateVisibleTimeFields(String text) {
        return text.indexOf(' ') < 0 ? text : SPACE_BEFORE_TIME.matcher(text).replaceAll("\n");
    }

    private static final String FIELD_SEPARATOR = HORIZONTAL + "{0,3}(?:は|[：:])?" + HORIZONTAL + "{0,3}";
    private static final String SLASH_OR_DOT_DATE = YEAR + "[./／．]" + DIGIT + "{1,2}[./／．]" + DIGIT + "{1,2}(?!" + DIGIT + ")";
    private static final String DATE_TIME = DATE + "(?:" + HORIZONTAL + "{1,3}|T)" + CLOCK;
    private static final Pattern OTHER_FIELDS = Pattern.compile(
            "(?:有効期限|失効日時|失効日|有効日時)" + FIELD_SEPARATOR + "(?:" + DATE_TIME + "|" + DATE + "|" + CLOCK + ")"
            + "|" + DATE_TIME + "|" + SLASH_OR_DOT_DATE + "|(?:注文番号|受付番号|お問い合わせ番号)" + FIELD_SEPARATOR + DIGIT + "{4,18}(?!" + DIGIT + ")"
            + "|カード(?:番号)?の?下[4４]桁" + FIELD_SEPARATOR + DIGIT + "{4}(?!" + DIGIT + ")"
            + "|(?:お問い合わせ(?:先|は)?|電話(?:番号)?)" + FIELD_SEPARATOR + "[0０]" + DIGIT + "{9,10}(?!" + DIGIT + ")");
    private static final Pattern NON_CODE = Pattern.compile(
            "(?<![0-9０-９])(?:[0-9０-９]{1,15}(?:[,，.．][0-9０-９]{1,3})*" + SPACE + "{0,3}(?:円|ドル|ポイント)"
            + "|[12１２][09０９][0-9０-９]{2}年(?:[0-9０-９]{1,2}月(?:[0-9０-９]{1,2}日)?)?)");
    private static final Pattern PHONE = Pattern.compile("(?<![0-9０-９])(?:[0０][0-9０-９]{1,4}|[+＋][8８][1１]" + DIVIDER + "{0,2}[0-9０-９]{1,3})"
            + DIVIDER + "{1,2}[0-9０-９]{1,4}" + DIVIDER + "{1,2}[0-9０-９]{3,4}(?![0-9０-９])");

    private static final Pattern[] EXCLUSIONS = {NON_CODE, PHONE, OTHER_FIELDS};

    /** Mask only unambiguous non-code spans in the temporary fallback search text.
     * Keep its length intact so UI selections index the original message. */
    public static String legacyText(String text, Object configured, Object defaults) {
        if (Build.VERSION.SDK_INT < 37 || text == null || !configured.equals(defaults)) return text;
        List<?> phrases = (List<?>) configured;
        if (!(phrases.contains("認証番号") || phrases.contains("コード") || phrases.contains("ワンタイム"))
                || !(text.contains("認証") || text.contains("ワンタイム") || text.contains("本人確認")
                || text.contains("セキュリティ") || text.contains("ログイン") || text.contains("コード") || text.contains("ｺｰﾄﾞ"))) return text;
        StringBuilder safe = null;
        for (Pattern pattern : EXCLUSIONS) {
            Matcher m = pattern.matcher(text);
            while (m.find()) {
                if (pattern == PHONE) {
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
        Matcher forward = FORWARD.matcher(message);
        Matcher timeLine = TIME_LINE.matcher(message);
        int start = 0;
        while (timeLine.find()) {
            Match match = first(forward.region(start, timeLine.start()), 1, 3, phrases, usingDefaults);
            if (match != null) return match;
            start = timeLine.end(1);
        }
        Match match = first(forward.region(start, message.length()), 1, 3, phrases, usingDefaults);
        if (match != null) return match;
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
            if (matcher.pattern() == FORWARD && matcher.group(2) != null) {
                String width = Normalizer.normalize(matcher.group(2), Normalizer.Form.NFKC);
                if (code.length() != Integer.parseInt(width) || !code.matches("[0-9]+")) continue;
            }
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

    /** Forms accepted by the existing extractor and converted to its copied ASCII code. */
    static Pattern appearance(String code) {
        if (code.length() < 4 || code.length() > 64 || !code.matches("[0-9A-Za-z]+")) return null;
        StringBuilder formatted = new StringBuilder();
        StringBuilder stock = new StringBuilder();
        for (int i = 0; i < code.length(); i++) {
            char c = code.charAt(i);
            if (i > 0) {
                formatted.append(DIVIDER).append("{0,3}");
                // The stock extractor accepts ASCII hyphens throughout a token and removes all of them.
                stock.append("-*+");
            }
            StringBuilder letters = new StringBuilder().append(c);
            if (c >= '0' && c <= '9')
                letters.append((char)('٠' + c - '0')).append((char)('۰' + c - '0'));
            stock.append('[').append(letters).append(']');
            formatted.append('[').append(letters).append((char)(c + 0xFEE0)).append(']');
        }
        // An unrelated longer number can contain all digits of the detected code.
        return Pattern.compile("(?<!\\p{Nd})(?:" + formatted + "|" + stock + ")(?!\\p{Nd})");
    }

    public static String mask(String text, String code, String zeros) {
        Pattern token = Build.VERSION.SDK_INT >= 37 ? appearance(code) : null;
        return token == null ? text.replace(code, zeros)
                : token.matcher(text).replaceAll(Matcher.quoteReplacement(zeros));
    }
}

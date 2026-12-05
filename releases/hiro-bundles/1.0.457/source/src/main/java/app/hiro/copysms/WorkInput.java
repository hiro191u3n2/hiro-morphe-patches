package app.hiro.copysms;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Fit a detected message into the installed WorkManager Data v1 wire format. */
public final class WorkInput {
    private static final int MAX_BYTES = 10_240;

    private WorkInput() {}

    public static void fit(Map<String, Object> values) {
        fit(values, null);
    }

    static void fit(Map<String, Object> values, n.f3 extractor) {
        Object body = values.get("text");
        Object token = values.get("code");
        if (!(body instanceof String) || !(token instanceof String)) return;
        String text = (String) body;
        String code = (String) token;
        int available = MAX_BYTES - 8; // Two shorts plus the entry count.
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            available -= 3 + utfSize(entry.getKey()); // Type byte and writeUTF(key).
            Object value = entry.getValue();
            if (value instanceof String) {
                available -= 2;
                if (!"text".equals(entry.getKey())) available -= utfSize((String) value);
            } else if (value instanceof Boolean) {
                available--;
            } else if (value != null) {
                return; // No such types occur on either stock detection path.
            }
        }
        if (available < 1 || utfSize(text) <= available) return;

        // The independently extracted code and all identity/ignore fields stay exact.
        // Save the surrounding text when the original body cannot fit in Data.
        int[] span = locate(text, code, extractor);
        int start = span[0], end = span[1];
        // Reserve room for omission markers on each side, and never clip a surrogate pair.
        int left = available - utfSize(text.substring(start, end)) - 6;
        if (left < 0) {
            values.put("text", utfSize(code) <= available ? code : ".");
            return;
        }
        int before = left / 2;
        while (start > 0) {
            int count = Character.charCount(text.codePointBefore(start));
            int bytes = count == 2 ? 6 : utfSize(text.charAt(start - 1));
            if (bytes > before) break;
            start -= count;
            before -= bytes;
            left -= bytes;
        }
        while (end < text.length()) {
            int count = Character.charCount(text.codePointAt(end));
            int bytes = count == 2 ? 6 : utfSize(text.charAt(end));
            if (bytes > left) break;
            end += count;
            left -= bytes;
        }
        // If the code is near the end, use the unspent suffix budget on its prefix.
        while (start > 0 && left > 0) {
            int count = Character.charCount(text.codePointBefore(start));
            int bytes = count == 2 ? 6 : utfSize(text.charAt(start - 1));
            if (bytes > left) break;
            start -= count;
            left -= bytes;
        }
        values.put("text", (start == 0 ? "" : "…") + text.substring(start, end)
                + (end == text.length() ? "" : "…"));
    }

    private static int[] locate(String text, String code, n.f3 extractor) {
        Pattern token = SmsFormats.appearance(code);
        if (extractor != null) {
            // Only oversized messages take this path. Use the app's configured detector and
            // original character bounds so a reference elsewhere with the same digits loses.
            p7.e result = extractor.c(text);
            if (result != null) {
                Matcher original = result.a.a;
                String raw = original.group(result.c);
                if (raw != null && (raw.equals(code) || token != null && token.matcher(raw).matches()))
                    return new int[]{original.start(result.c), original.end(result.c)};
            }
        }
        // Older producers and notification inputs may lack the original extractor.
        if (token != null) {
            Matcher match = token.matcher(text);
            while (match.find()) {
                if (match.start() > 0 && Character.isDigit(text.charAt(match.start()-1))) continue;
                if (match.end() < text.length() && Character.isDigit(text.charAt(match.end()))) continue;
                return new int[]{match.start(), match.end()};
            }
        }
        int literal = text.indexOf(code);
        return literal < 0 ? new int[]{0,0} : new int[]{literal,literal+code.length()};
    }

    private static int utfSize(char c) {
        return c != 0 && c < 128 ? 1 : c < 2048 ? 2 : 3;
    }

    private static int utfSize(String text) {
        int size = 0;
        for (int i = 0; i < text.length() && size <= MAX_BYTES; i++) size += utfSize(text.charAt(i));
        return size;
    }
}

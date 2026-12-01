package app.hiro.berry.patches;

import com.android.tools.smali.dexlib2.iface.Method;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.regex.*;

/** A whole-method contract invariant under a one-to-one renaming of Berry's internal symbols. */
public final class LinkShape {
    private static final Pattern SHORT_TYPE = Pattern.compile("L[\\w$]+;");
    private static String alias(Map<String, String> names, String key) {
        return names.computeIfAbsent(key, ignored -> Integer.toString(names.size()));
    }

    private static String rename(String descriptor, Map<String, String> types, Map<String, String> members) {
        int arrow = descriptor.indexOf("->");
        if (arrow >= 0) {
            String owner = descriptor.substring(0, arrow);
            if (SHORT_TYPE.matcher(owner).matches() || owner.startsWith("Ljp/ejimax/berrybrowser/")) {
                int end = descriptor.indexOf('(', arrow);
                if (end < 0) end = descriptor.indexOf(':', arrow);
                String name = descriptor.substring(arrow + 2, end);
                if (name.matches("[a-zA-Z][a-zA-Z0-9]{0,2}")) {
                    String id = alias(members, descriptor);
                    descriptor = owner + "->#" + id + descriptor.substring(end);
                }
            }
        }
        Matcher matcher = SHORT_TYPE.matcher(descriptor);
        StringBuffer out = new StringBuffer();
        while (matcher.find()) matcher.appendReplacement(out, "L#" + alias(types, matcher.group()) + ";");
        matcher.appendTail(out);
        return out.toString();
    }

    public static String hash(Method method) {
        List<Object> body = MethodContract.body(method);
        Map<String, String> types = new HashMap<>(), members = new HashMap<>();
        // Only descriptor operands are anonymized. Keep string literals, registers,
        // branch targets and exception handlers exactly as the patcher sees them.
        for (Object op : (List<?>) body.get(1)) {
            @SuppressWarnings("unchecked") List<Object> row = (List<Object>) op;
            for (int n = 1; n < row.size(); n++) {
                if (!(row.get(n) instanceof String)) continue;
                String field = (String) row.get(n);
                if (!field.startsWith("ref=")) continue;
                String ref = field.substring(4);
                if (ref.startsWith("L") || ref.startsWith("[")) row.set(n, "ref=" + rename(ref, types, members));
            }
        }
        // Only the string resource passed to the error Toast can be renumbered.
        List<?> rows = (List<?>) body.get(1);
        if (method.toString().endsWith("(Landroid/content/Intent;Ljava/lang/String;Z)Z") && rows.size() > 67) {
            @SuppressWarnings("unchecked") List<Object> load = (List<Object>) rows.get(66);
            List<?> show = (List<?>) rows.get(67);
            if (load.size() == 3 && "CONST".equals(load.get(0)) && "A=10".equals(load.get(1)) &&
                    show.contains("ref=Landroid/widget/Toast;->makeText(Landroid/content/Context;II)Landroid/widget/Toast;") &&
                    load.get(2).toString().startsWith("literal=") &&
                    (Long.parseLong(load.get(2).toString().substring(8)) >>> 16) == 0x7f12) {
                load.set(2, "literal=toastStringResource");
            }
        }
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(MethodContract.json(
                    Arrays.asList(method.getAccessFlags(), body)).getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder();
            for (byte b : hash) result.append(String.format(Locale.ROOT, "%02x", b & 255));
            return result.toString();
        } catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }
}

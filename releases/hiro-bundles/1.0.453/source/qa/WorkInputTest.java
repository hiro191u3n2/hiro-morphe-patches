import app.hiro.copysms.WorkInput;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

class WorkInputTest {
    // The v1 writer in the actual APK, i5/x.X and i5/x.Y, writes a header
    // followed by typed values and modified-UTF keys in this order.
    static int wireSize(Map<String,Object> input) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeShort(0xABEF); out.writeShort(1); out.writeInt(input.size());
        for (Map.Entry<String,Object> entry : input.entrySet()) {
            Object v = entry.getValue();
            if (v == null) out.writeByte(0);
            else if (v instanceof Boolean) { out.writeByte(1); out.writeBoolean((Boolean)v); }
            else { out.writeByte(7); out.writeUTF((String)v); }
            out.writeUTF(entry.getKey());
        }
        return out.size();
    }

    static Map<String,Object> sms(String text) {
        Map<String,Object> values = new LinkedHashMap<>();
        values.put("packageName", null); values.put("smsOrigin", "+81000000000");
        values.put("is_sms", true); values.put("text", text); values.put("code", "123456");
        return values;
    }

    static void verify(Map<String,Object> input) throws Exception {
        Map<String,Object> original = new LinkedHashMap<>(input);
        boolean fits;
        try { fits = wireSize(original) <= 10_240; }
        catch (java.io.UTFDataFormatException overlong) { fits = false; }
        WorkInput.fit(input);
        if (wireSize(input)>10_240) throw new AssertionError("work input too large");
        if (fits && !original.equals(input)) throw new AssertionError("changed fitting message");
        String text = (String)input.get("text");
        if (((String)original.get("text")).contains("123456") && !text.contains("123456"))
            throw new AssertionError("lost code in history excerpt");
        for (String key : original.keySet())
            if (!key.equals("text") && !java.util.Objects.equals(original.get(key),input.get(key)))
                throw new AssertionError("changed work metadata");
        for (int i = 0; i < text.length(); i++) {
            if (Character.isSurrogate(text.charAt(i))) {
                if (i+1 >= text.length() || !Character.isSurrogatePair(text.charAt(i),text.charAt(++i)))
                    throw new AssertionError("broken surrogate pair");
            }
        }
    }

    public static void main(String[] args) throws Exception {
        String[] seeds = {"a", "認", "\u0000", "🍀", "π"};
        Random r = new Random(42);
        for (int i=0; i<300; i++) {
            String first = seeds[i%seeds.length].repeat(r.nextInt(6000));
            String second = seeds[(i+1)%seeds.length].repeat(r.nextInt(6000));
            Map<String,Object> m = sms(first + "認証コード 123456" + second);
            if ((i&1) == 1) {
                m.remove("smsOrigin"); m.remove("is_sms"); m.put("packageName", "example.app");
                m.put("notificationId", "17"); m.put("notificationTag", i%3 == 0 ? null : "tag");
            }
            verify(m);
        }
        int bodyBudget = 10_240 - wireSize(sms(""));
        verify(sms("123456" + "a".repeat(bodyBudget-6)));
        verify(sms("a".repeat(bodyBudget-5) + "123456"));
        verify(sms("認".repeat(60000) + "123456"));
        verify(sms("認".repeat(60000) + "12-34-56"));
        System.out.println("Work input: 304 cases passed, including the exact wire-size limit and long multipart SMS");
    }
}

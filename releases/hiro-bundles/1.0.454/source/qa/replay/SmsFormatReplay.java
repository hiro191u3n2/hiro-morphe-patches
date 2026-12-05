import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Replay the patched app's actual extractor, original framework PDUs and original UI match class. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=37,manifest=Config.NONE)
public class SmsFormatReplay {
    static final String[][] FORMATS = {
        {"認証コード：１２３４５６", "123456"}, {"認証コード：123 456","123456"},
        {"認証コード：1234 5678", "12345678"}, {"認証コード：１２３－４５６","123456"},
        {"認証番号は 12 34 56 です。","123456"}, {"【本人確認番号】153480","153480"},
        {"ログインの確認番号：123456", "123456"}, {"認証用番号：123456","123456"},
        {"本人確認用の番号は123456です。","123456"},{"認証コード：ＡＢＣ００１","ABC001"},
        {"コードは 005 001 です。","005001"}, {"認証コードは ８６３４ です。","8634"},
        {"１２３ ４５６ はログインコードです。","123456"}, {"セキュリティコードは １ ２ ３ ４ ５ ６ です。","123456"}
    };
    @Test public void authorizedSmsCopiesFullCodeFromActualPdu() throws Exception {
        for (String[] item:FORMATS) assertEquals(item[0],item[1],SmsReplay.replay(item[0]));
        assertEquals("001234",SmsReplay.replay("認証コード：００１", "　２３４"));
    }
    static Object extractor(List<?> words) throws Exception {
        Class<?> type=Class.forName("n.f3"),defaults=Class.forName("p7.d");
        return type.getConstructor(List.class,List.class,List.class).newInstance(words,
            defaults.getField("d").get(null),defaults.getField("e").get(null));
    }
    static String detect(Object extractor,String s) throws Exception {
        return (String)extractor.getClass().getMethod("b",String.class,boolean.class).invoke(extractor,s,true);
    }
    @Test public void originalOffsetsAndPhraseSelectionsRemainValid() throws Exception {
        Object e=extractor((List<?>)Class.forName("p7.d").getField("a").get(null));
        Method detail=e.getClass().getMethod("c",String.class);
        for (String[] item:FORMATS) {
            Object res=detail.invoke(e,item[0]); assertNotNull(item[0],res);
            Object source=res.getClass().getField("a").get(res);
            Matcher m=(Matcher)source.getClass().getField("a").get(source);
            int phrase=res.getClass().getField("b").getInt(res), code=res.getClass().getField("c").getInt(res);
            String selected=item[0].substring(m.start(code),m.end(code));
            assertEquals(item[0],item[1],java.text.Normalizer.normalize(selected,java.text.Normalizer.Form.NFKC).replaceAll("[\\s\\p{Zs}‐‑-]",""));
            assertFalse(m.group(phrase).isEmpty());
        }
    }
    @Test public void ignoredCustomAndNonVerificationCases() throws Exception {
        assertNull(SmsReplay.replay("discount code 認証コード：123 456"));
        for (String s : new String[]{"お届けの確認番号：123456", "カード下4桁：9012 ご利用金額：12,345円。",
            "本人確認番号を再発行するには電話ください 090-1234-5678", "本人確認番号:0120-123-456",
            "本人確認番号：1,234円", "本人確認番号: 090 1234 5678", "本人確認番号: 2026/12/05", "本人確認番号: 1234円",
            "本人確認番号: 1234 5678 9012 3456", "認証コードが分からない方は0120-123-456までお電話ください。",
            "有効期限 2026年12月の認証コードです。", "認証コードは 123456 円です"}) assertNull(s,SmsReplay.replay(s));
        Object empty=extractor(List.of()), custom=extractor(List.of("secretword"));
        assertNull(detect(empty,FORMATS[0][0])); assertNull(detect(custom,FORMATS[0][0]));
        assertEquals("003456",detect(custom,"secretword: 003456"));
        Object choice=extractor(List.of("認証番号")); assertNull(detect(choice,"認証コード：１２３４５６"));
        assertNull(detect(choice,"本人確認番号：０００１２３"));
        assertEquals("000123",detect(choice,"SMS認証番号：０００１２３"));
        assertEquals("000123",detect(extractor(List.of("本人確認番号")),"本人確認番号：０００１２３"));
        assertEquals("987654",SmsReplay.replay("お問い合わせ0120-123-456。認証コード：987654"));
        assertEquals("654321",SmsReplay.replay("お支払い金額は12345円。認証コードは６５４３２１です。"));
        assertEquals("009911",SmsReplay.replay("2026年12月5日、カード下4桁4567。本人確認番号：００９ ９１１"));
        assertEquals("003456",detect(custom,"認証のお手続き: 0120-123-456 にお問い合わせ。secretword: 003456"));
        assertEquals("987654",SmsReplay.replay("下4桁1234、認証コード：987654"));
        assertEquals("123456",SmsReplay.replay("G-123456 is your Google verification code."));
    }
    @Test public void maskRetainsSurroundingOriginalTextWithoutExposingFormattedCode() throws Exception {
        Method mask=Class.forName("app.hiro.copysms.SmsFormats").getMethod("mask",String.class,String.class,String.class);
        assertEquals("支払い 8,000円。コード：000000",mask.invoke(null,"支払い 8,000円。コード：００１－２３４","001234","000000"));
        assertEquals("旧 123456 新 000000",mask.invoke(null,"旧 123456 新 ＡＢＣ００１","ABC001","000000"));
    }
}

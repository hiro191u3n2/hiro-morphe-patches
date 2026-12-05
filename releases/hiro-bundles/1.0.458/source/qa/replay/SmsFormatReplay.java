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
        {"認証コード：００１２３４\n１０分間有効です。","001234"},
        {"認証コード：１２３４\n２０２６年１２月０５日まで有効","1234"},
        {"認証コード：００４２\n09:30まで有効です。","0042"},
        {"認証コード：１２３４\n２０２６/１２/０５まで有効","1234"},
        {"認証コード：６５４３２１\r\n10 分以内に入力してください。","654321"},
        {"【認証コード】００３ ４５６\n１２時３０分まで有効です。","003456"},
        {"認証コード\n００１２３４\n09:30まで有効です。","001234"},
        {"認証番号：００３４５６\n５分\n以内にご利用ください。","003456"},
        {"認証コード：１２３\n４５６です。","123456"},
        {"認証コード：１２３４\n５６７８です。","12345678"},
        {"認証コード（６桁）：００１２３４","001234"},
        {"認証ｺｰﾄﾞ(8桁)は［００７７ ００１２］です。","00770012"},
        {"認証コード：１２３４５６", "123456"}, {"認証コード：123 456","123456"},
        {"認証コード：1234 5678", "12345678"}, {"認証コード：１２３－４５６","123456"},
        {"認証番号は 12 34 56 です。","123456"}, {"【本人確認番号】153480","153480"},
        {"ログインの確認番号：123456", "123456"}, {"認証用番号：123456","123456"},
        {"本人確認用の番号は123456です。","123456"},{"認証コード：ＡＢＣ００１","ABC001"},
        {"コードは 005 001 です。","005001"}, {"認証コードは ８６３４ です。","8634"},
        {"認証ｺｰﾄﾞ：123456","123456"}, {"［認証コード］は００３ ４５６です。","003456"},
        {"【認証コード】は００３４５６です。","003456"},{"認証コード：［００３４５６］","003456"},
        {"ﾜﾝﾀｲﾑﾊﾟｽﾜｰﾄﾞ：００３４５６","003456"}, {"１２３４５６がﾛｸﾞｲﾝｺｰﾄﾞです","123456"},
        {"お支払いは12345円。ｾｷｭﾘﾃｨｺｰﾄﾞ：324 125","324125"},
        {"Ｇ-６５４３２１ は Google の確認コードです。","654321"},
        {"お会計は15,000円。００３ ４５６がＬＩＮＥの認証ｺｰﾄﾞです。","003456"},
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
    // Replace the numeric address in the sample SMS-DELIVER TPDU with packed GSM-7 "BANK".
    static android.content.Intent fromAlphanumericSender(int subId, String... parts) {
        Object[] pdus = new Object[parts.length];
        for (int i=0; i<parts.length; i++) {
            byte[] source=SmsReplay.pdu(parts[i], parts.length, i+1);
            java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream();
            b.write(source, 0, 2);
            b.writeBytes(new byte[]{7, (byte)0xd0, (byte)0xc2, (byte)0xa0, 0x73, 0x09});
            b.write(source, 6, source.length-6);
            pdus[i]=b.toByteArray();
        }
        return new android.content.Intent(android.provider.Telephony.Sms.Intents.SMS_RECEIVED_ACTION)
                .putExtra("format","3gpp").putExtra("pdus",pdus)
                .putExtra(android.telephony.SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX,subId)
                .putExtra("subscription",subId);
    }
    @Test public void incomingCarrierSmsOnTwoSubscriptionsReachesTheWorker() throws Exception {
        QueueReplay receiver=new QueueReplay();
        receiver.reset();
        assertEquals("000123",receiver.runPdus(true, fromAlphanumericSender(5, "認証ｺｰﾄ", "ﾞ：［０００ １２３］"),"BANK"));
        receiver.reset();
        assertEquals("003456",receiver.runPdus(true, fromAlphanumericSender(7, "【ﾜﾝﾀｲﾑﾊﾟｽﾜｰﾄﾞ】は００３４５６です。"),"BANK"));
    }
    @Test public void separateSendersAndDataPortCannotSupplyMissingText() throws Exception {
        var receiver=new QueueReplay();
        receiver.reset();
        var sms=fromAlphanumericSender(5,"認証コード：００１","２３４\n１０分間有効です。");
        Object[] bank=(Object[]) sms.getSerializableExtra("pdus");
        // Independent sender fragments interleaved in the input array.
        sms.putExtra("pdus",new Object[]{bank[0], SmsReplay.pdu("お知",2,1), bank[1], SmsReplay.pdu("らせ",2,2)});
        assertEquals("001234",receiver.runPdus(true,sms,"BANK"));
        receiver.reset();
        var other=fromAlphanumericSender(5,"認証コード：","が届きませんでした。");
        Object[] incomplete=(Object[]) other.getSerializableExtra("pdus");
        other.putExtra("pdus",new Object[]{incomplete[0],SmsReplay.pdu("００１２３４",1,1),incomplete[1]});
        assertNull(receiver.runPdus(true,other,"BANK"));

        // Genuine port-addressed, 8-bit binary SMS-DELIVER, not a text SMS broadcast.
        var port=new android.content.Intent(android.provider.Telephony.Sms.Intents.DATA_SMS_RECEIVED_ACTION,
                android.net.Uri.parse("sms://localhost:2948"));
        byte[] pdu={0, 64, 4, (byte)0x81, 0x21, 0x43, 0, 4, 0x62, 0x21, 0x50, 0x21, 0, 0, 0,
                11, 6, 5, 4, 0x0b, (byte)0x84, 0, 0, 0x00, (byte)0xff, 0x01, (byte)0x80};
        port.putExtra("format","3gpp").putExtra("pdus",new Object[]{pdu});
        receiver.reset();
        assertNull(receiver.runPdus(true,port,"1234"));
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
        for (String nonCode : new String[]{"認証コードの有効期限：2026/12/05 09:30","認証コードの有効期限は2026-12-05 09:30です。",
            "有効期限2026.12.05の認証コードです。","確認コードの有効期限：2026/12/05 09:30","認証コード：2026/12/05 09:30","認証コード：\n2026/12/05",
            "認証コードのお問い合わせは 0120123456 へ。","認証コードと注文番号：1234567890",
            "認証コードについて受付番号：123456","認証コードの照会（カード下4桁：1234）",
            "認証コード（６桁）：００１２","認証コード（６桁）：ＡＢ１２３４","認証コード：１２\n１０分間有効",
            "認証コード：\n09:30まで有効です。"})
            assertNull(nonCode,SmsReplay.replay(nonCode));
        assertEquals("0120123456",SmsReplay.replay("認証コード：0120123456"));
        assertEquals("009876",SmsReplay.replay("受付番号：123456。認証コード：００９８７６\n１０分で失効。"));
        assertEquals("001234",SmsReplay.replay("有効期限：2026/12/05 09:30\n認証コード：００１２３４"));
        Object empty=extractor(List.of()), custom=extractor(List.of("secretword"));
        assertNull(detect(empty,FORMATS[0][0])); assertNull(detect(custom,FORMATS[0][0]));
        assertEquals("003456",detect(custom,"secretword: 003456"));
        assertNull(detect(custom,"認証ｺｰﾄﾞ：123456")); assertNull(detect(empty,"ﾜﾝﾀｲﾑﾊﾟｽﾜｰﾄﾞ：123456"));
        assertNull(SmsReplay.replay("discount code 認証ｺｰﾄﾞ：123456"));
        assertNull(SmsReplay.replay("商品ｺｰﾄﾞ：００３４５６"));
        assertNull(SmsReplay.replay("００３４５６ は Example の商品コードです。"));
        assertNull(SmsReplay.replay("００３４５６ は Example のコードです。"));
        assertNull(SmsReplay.replay("０９０-１２３４-５６７８ は Example の確認コードです。"));
        assertNull(SmsReplay.replay("８０００円は Example の確認コードです。"));
        assertNull(detect(custom,"００３４５６ は Google の確認コードです。"));
        assertNull(SmsReplay.replay("認証ｺｰﾄﾞ：［１２３４］円"));
        assertNull(SmsReplay.replay("認証ｺｰﾄﾞの問い合わせは0120-123-456まで。"));
        assertEquals("003456",detect(extractor(List.of("認証コード")),"認証ｺｰﾄﾞ：００３４５６"));
        assertNull(detect(custom,"認証コード（６桁）：００１２３４"));
        assertNull(detect(custom,"認証コード：００１２３４\n５分間有効"));
        assertEquals("123456",detect(extractor(List.of("受付番号")),"受付番号：123456"));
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

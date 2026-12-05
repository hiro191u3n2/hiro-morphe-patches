import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=37,manifest=Config.NONE)
public class SmsInvariantReplay {
    private static boolean capture;
    private static String history;

    // Capture the actual entity already built by the app's worker at its Room insert boundary.
    public static void recordHistory(Object transaction) throws Exception {
        if (!capture) return;
        Object entity = QueueReplay.get(transaction,"e");
        assertEquals("g7.a",entity.getClass().getName());
        assertNull("one history record per delivery",history);
        history = (String)QueueReplay.get(entity,"f");
    }

    @After public void resetCapture() { capture=false; history=null; HistoryReplay.mode=0; }

    @Test public void everyFragmentBoundaryPreservesDetectionAndIgnoredPhrases() throws Exception {
        QueueReplay pipeline=new QueueReplay();
        String positive="認証コード：００１２３４\n１０分間有効です。";
        String ignored="discount code 認証コード：001234";
        for (String body : List.of(positive,ignored)) {
            String expected=body.equals(positive) ? "001234" : null;
            pipeline.reset();
            assertEquals(expected,pipeline.run(true,body));
            for (int i=1;i<body.length()-1;i++) {
                pipeline.reset();
                assertEquals("three parts around character " + i,expected,
                        pipeline.run(true,body.substring(0,i),body.substring(i,i+1),body.substring(i+1)));
            }
        }
        pipeline.reset();
        assertNull(pipeline.run(true," ", "\n", "　"));
    }

    private static String[] parts(String text) {
        List<String> parts=new ArrayList<>();
        for (int start=0;start<text.length();) {
            // 60 UTF-16 code units fit with concatenated UCS-2 headers.
            int end=Math.min(text.length(),start+60);
            if (end<text.length() && Character.isLowSurrogate(text.charAt(end))) end--;
            parts.add(text.substring(start,end));
            start=end;
        }
        return parts.toArray(new String[0]);
    }

    private String submit(boolean mask,String... parts) throws Exception {
        QueueReplay pipeline=new QueueReplay();
        pipeline.reset();
        pipeline.historyDb=QueueReplay.cl("io.github.jd1378.otphelper.data.local.db.OtpHelperDatabase_Impl")
                .getConstructor().newInstance();
        pipeline.maskHistory=mask;
        HistoryReplay.mode=4; // Simulate a committed row after inspecting the actual worker entity.
        capture=true; history=null;
        assertEquals("001234",pipeline.run(true,parts));
        assertNotNull(history);
        return history;
    }

    @Test public void oversizedHistoryKeepsDetectedOccurrenceAndMaskSetting() throws Exception {
        String prefix="受付番号：001234。注文番号：90012347。"+"あ".repeat(4090)+"。";
        for (String raw : List.of("001234","００１ ２３４","００１－２３４")) {
            String[] pdus=parts(prefix+"認証コード："+raw+"。");
            String clear=submit(false,pdus);
            assertTrue("keep the detected field at the end",clear.endsWith("認証コード："+raw+"。"));
            assertTrue(clear.startsWith("…"));
            assertFalse(clear.contains("注文番号"));
            String masked=submit(true,pdus);
            assertTrue("same selected field with original representation masked",masked.endsWith("認証コード：000000。"));
            assertFalse(masked.contains(raw));
        }
    }

    @Test public void unicodeDigitsUseSameSensitiveClipboardAndHistoryPolicy() throws Exception {
        String other="。注文番号90012347。００１件、残り２３４件。";
        for (String raw : List.of("001234","٠٠١٢٣٤","۰۰۱۲۳۴","001----234","٠٠١----٢٣٤","۰۰۱----۲۳۴")) {
            String original="verification code: "+raw+other;
            assertEquals(original,submit(false,original));
            assertEquals("verification code: 000000"+other,submit(true,original));
        }
    }
}

package app.hiro.lockfree.patches;

import java.io.StringReader;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;

/** Run against the compiled provider, with and without namespace support. */
public final class ManifestTest {
    static final String MX = "com.mxtech.videoplayer.pro";
    static final String TT = "com.zhiliaoapp.musically";
    static final String NS = "http://schemas.android.com/apk/res/android";
    static void test(boolean aware, String pkg, int target, String back, String change, int expected, String result) throws Exception {
        String xml = "<manifest xmlns:android='" + NS + "' package='" + pkg + "'><uses-sdk android:targetSdkVersion='"
                + target + "'/><application" + (back.isEmpty() ? "" : " android:enableOnBackInvokedCallback='" + back + "'")
                + "/></manifest>";
        switch (change) {
            case "package": xml = xml.replace(pkg, "other.app"); break;
            case "split": xml = xml.replace("<manifest ", "<manifest split='config.en' "); break;
            case "limit": xml = xml.replace("<uses-sdk ", "<uses-sdk android:maxSdkVersion='36' "); break;
            case "duplicate": xml = xml.replace("<uses-sdk ", "<uses-sdk/><uses-sdk "); break;
            case "absent": xml = xml.replace("android:targetSdkVersion", "android:minSdkVersion"); break;
            case "application": xml = xml.replace("<application", "<application/><application"); break;
        }
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(aware);
        Document doc = f.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
        try {
            MediaQueuePatch.apply(doc, pkg);
        } catch (IllegalStateException error) {
            if (expected < 0) return;
            throw error;
        }
        if (expected < 0) throw new AssertionError("Accepted invalid input " + change);
        MediaQueuePatch.apply(doc, pkg);
        Element sdk = (Element)doc.getElementsByTagName("uses-sdk").item(0);
        Element app = (Element)doc.getElementsByTagName("application").item(0);
        if (!sdk.getAttribute("android:targetSdkVersion").equals(Integer.toString(expected))
                || !app.getAttribute("android:enableOnBackInvokedCallback").equals(result))
            throw new AssertionError("Unexpected manifest");
    }
    public static void main(String[] args) throws Exception {
        for (boolean aware : new boolean[]{true, false}) {
            test(aware, TT, 36, "", "", 37, "");
            test(aware, TT, 37, "", "", 37, "");
            test(aware, TT, 38, "", "", 38, "");
            test(aware, TT, 35, "", "", -1, "");
            test(aware, MX, 34, "", "", -1, "");
            test(aware, MX, 35, "", "", 37, "false");
            test(aware, MX, 35, "true", "", 37, "true");
            test(aware, MX, 36, "", "", 37, "");
            for (String change : new String[]{"package", "split", "limit", "duplicate", "absent", "application"})
                test(aware, TT, 36, "", change, -1, "");
        }
        System.out.println("28 manifest tests passed");
    }
}

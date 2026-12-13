package app.hiro.lockfree.patches;

import java.io.StringReader;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;

/** Both XML parsers used by the patcher must preserve application identity. */
public final class UpdateCodeTest {
    static final String PKG = "com.zhiliaoapp.musically";
    static final String ORIG = "2024704030", MAX = "2147483647";
    static final String XML = "<manifest xmlns:android='http://schemas.android.com/apk/res/android' package='"
            + PKG + "' android:versionName='47.4.3' android:versionCode='" + ORIG + "'><application/></manifest>";

    static void check(boolean aware, String xml, boolean accepted) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(aware);
        Element root = f.newDocumentBuilder().parse(new InputSource(new StringReader(xml))).getDocumentElement();
        String before = root.getAttribute("android:versionCode");
        try {
            TikTokUpdateCodePatch.apply(root);
        } catch (IllegalStateException invalid) {
            if (!accepted && before.equals(root.getAttribute("android:versionCode"))) return;
            throw invalid;
        }
        if (!accepted) throw new AssertionError("Unexpected input accepted");
        TikTokUpdateCodePatch.apply(root);
        if (!MAX.equals(root.getAttribute("android:versionCode")) || !PKG.equals(root.getAttribute("package"))
                || !"47.4.3".equals(root.getAttribute("android:versionName")))
            throw new AssertionError("Lost update compatibility");
    }

    public static void main(String[] args) throws Exception {
        for (boolean aware : new boolean[]{false,true}) {
            check(aware, XML, true);
            check(aware, XML.replace(ORIG, MAX), true);
            check(aware, XML.replace("<manifest ", "<manifest android:versionCodeMajor='0' "), true);
            check(aware, XML.replace("<manifest ", "<manifest android:versionCodeMajor='1' "), false);
            check(aware, XML.replace(PKG, "com.ss.android.ugc.trill"), false);
            check(aware, XML.replace(PKG, PKG + ".clone"), false);
            check(aware, XML.replace("47.4.3", "47.4.4"), false);
            check(aware, XML.replace(ORIG, "2024704031"), false);
            check(aware, XML.replace(ORIG, "invalid"), false);
            check(aware, XML.replace("android:versionCode", "android:revisionCode"), false);
            check(aware, XML.replace("<manifest ", "<manifest split='config.en' "), false);
        }
        System.out.println("22 manifest tests passed");
    }
}

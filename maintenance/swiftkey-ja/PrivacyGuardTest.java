import java.io.*;
import java.util.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.xml.sax.InputSource;
import app.hiro.swiftkeyprivacy.patches.SwiftKeyPrivacyPatch;
import app.morphe.patcher.util.proxy.mutableTypes.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x;
import com.android.tools.smali.dexlib2.iface.*;

/** Fail-closed checks against the supplied APK. No Android execution is claimed. */
public final class PrivacyGuardTest {
    private static int checks;
    private static void check(boolean value, String why) {
        checks++;
        if (!value) throw new AssertionError(why);
    }
    private static void rejected(Runnable action, String why) {
        try { action.run(); }
        catch (IllegalStateException expected) { checks++; return; }
        throw new AssertionError(why);
    }
    private static Map<String, ClassDef> read(String apk) throws Exception {
        Map<String, ClassDef> classes = new HashMap<String, ClassDef>();
        MultiDexContainer<? extends DexFile> container = DexFileFactory.loadDexContainer(new File(apk), Opcodes.getDefault());
        for (String entry : container.getDexEntryNames())
            for (ClassDef clazz : container.getEntry(entry).getDexFile().getClasses())
                if (classes.put(clazz.getType(), clazz) != null) throw new AssertionError("Duplicate class " + clazz.getType());
        check(!classes.isEmpty(), "Empty APK");
        return classes;
    }
    private static SwiftKeyPrivacyPatch.Lookup lookup(final Map<String, ClassDef> classes) {
        return new SwiftKeyPrivacyPatch.Lookup() {
            public ClassDef get(String owner) { return classes.get(owner); }
        };
    }
    private static Method method(Map<String, ClassDef> classes, int index) {
        String contract = SwiftKeyPrivacyPatch.CONTRACTS[index];
        return SwiftKeyPrivacyPatch.find(classes.get(SwiftKeyPrivacyPatch.owner(contract)), contract);
    }
    private static Document xml(String contents) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newDocumentBuilder().parse(new InputSource(new StringReader(contents)));
    }
    private static String manifest(String components) {
        return "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\" package=\"com.touchtype.swiftkey.beta\">"
            + "<application>" + components + "</application></manifest>";
    }
    private static String components() {
        return "<receiver android:name=\"com.google.android.gms.analytics.AnalyticsReceiver\"/>"
            + "<service android:name=\"com.google.android.gms.analytics.AnalyticsService\"/>"
            + "<service android:name=\"com.google.android.gms.analytics.AnalyticsJobService\"/>"
            + "<provider android:name=\"com.adjust.sdk.SystemLifecycleContentProvider\"/>";
    }
    private static void resourceGuards() throws Exception {
        final Document missing = xml(manifest(components().replace(
            "<service android:name=\"com.google.android.gms.analytics.AnalyticsService\"/>", "")));
        rejected(() -> SwiftKeyPrivacyPatch.patchManifest(missing), "Missing legacy Analytics service was accepted");
        final Document duplicate = xml(manifest(components()
            + "<provider android:name=\"com.adjust.sdk.SystemLifecycleContentProvider\"/>"));
        rejected(() -> SwiftKeyPrivacyPatch.patchManifest(duplicate), "Duplicate Adjust provider was accepted");
        final Document metadata = xml(manifest(components()
            + "<meta-data android:name=\"firebase_sessions_enabled\" android:value=\"true\"/>"
            + "<meta-data android:name=\"firebase_sessions_enabled\" android:value=\"false\"/>"));
        rejected(() -> SwiftKeyPrivacyPatch.patchManifest(metadata), "Ambiguous Sessions override was accepted");
        final Document wrong = xml(manifest(components()).replace("com.touchtype.swiftkey.beta", "com.touchtype.swiftkey"));
        rejected(() -> SwiftKeyPrivacyPatch.patchManifest(wrong), "Normal SwiftKey manifest was accepted");
        final Document noBool = xml("<resources><bool name=\"other\">true</bool></resources>");
        rejected(() -> SwiftKeyPrivacyPatch.patchExceptionResource(noBool), "Missing exception flag was accepted");
        final Document duplicateBool = xml("<resources><bool name=\"exceptions_report_enabled\">true</bool>"
            + "<bool name=\"exceptions_report_enabled\">false</bool></resources>");
        rejected(() -> SwiftKeyPrivacyPatch.patchExceptionResource(duplicateBool), "Ambiguous exception flag was accepted");
        final Document unsupportedBool = xml("<resources><bool name=\"exceptions_report_enabled\">@bool/other</bool></resources>");
        rejected(() -> SwiftKeyPrivacyPatch.patchExceptionResource(unsupportedBool), "Unverified exception alias was accepted");
    }
    public static void main(String[] args) throws Exception {
        String apk = args.length == 1 ? args[0] : args.length == 2 && args[0].equals("guards") ? args[1] : null;
        if (apk == null) throw new IllegalArgumentException("PrivacyGuardTest [guards] <base.apk>");
        SwiftKeyPrivacyPatch.validatePackage("com.touchtype.swiftkey.beta", "9.13.16.4", "1236271168");
        rejected(() -> SwiftKeyPrivacyPatch.validatePackage("com.touchtype.swiftkey", "9.13.16.4", "1236271168"), "Normal SwiftKey accepted");
        rejected(() -> SwiftKeyPrivacyPatch.validatePackage("com.example.other", "9.13.16.4", "1236271168"), "Unrelated package accepted");
        rejected(() -> SwiftKeyPrivacyPatch.validatePackage("com.touchtype.swiftkey.beta", "9.13.13.5", "1236271168"), "Different version accepted");
        rejected(() -> SwiftKeyPrivacyPatch.validatePackage("com.touchtype.swiftkey.beta", "9.13.16.4", "1236271169"), "Different version code accepted");
        resourceGuards();
        Document positive=xml(manifest(components()));
        SwiftKeyPrivacyPatch.patchManifest(positive);
        Document exception=xml("<resources><bool name=\"exceptions_report_enabled\">true</bool></resources>");
        SwiftKeyPrivacyPatch.patchExceptionResource(exception);
        check("false".equals(exception.getDocumentElement().getTextContent().trim()), "exception flag");
        int off=0;
        NodeList list=positive.getElementsByTagName("*");
        for(int i=0;i<list.getLength();i++){
            Element e=(Element)list.item(i);
            if("false".equals(e.getAttribute("android:enabled"))||"false".equals(e.getAttribute("android:value")))off++;
        }
        check(off>=6,"manifest flags "+off);
        System.out.println("PASS Privacy fixtures assertions="+checks+" off="+off);
    }
}

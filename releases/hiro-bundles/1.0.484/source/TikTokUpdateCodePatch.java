package app.hiro.lockfree.patches;

import app.morphe.patcher.patch.AppTarget;
import app.morphe.patcher.patch.Compatibility;
import app.morphe.patcher.patch.FormFactor;
import app.morphe.patcher.patch.ResourcePatch;
import app.morphe.patcher.patch.ResourcePatchContext;
import app.morphe.patcher.util.Document;
import java.util.Collections;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import org.w3c.dom.Attr;
import org.w3c.dom.Element;

/** Match a previous 47.4.3 build that used the maximum version code. Opt-in only. */
public final class TikTokUpdateCodePatch implements Function1<ResourcePatchContext, Unit> {
    private static final String PKG = "com.zhiliaoapp.musically";
    private static final String VERSION = "47.4.3";
    private static final String ORIGINAL = "2024704030";
    private static final String PREVIOUS = "2147483647";
    private static final String NS = "http://schemas.android.com/apk/res/android";
    public static final ResourcePatch UPDATE = make();

    private final boolean finishing;
    private TikTokUpdateCodePatch(boolean finishing) {
        this.finishing = finishing;
    }

    private static ResourcePatch make() {
        Compatibility app = new Compatibility(PKG, "TikTok", null, null, (Integer)null, null,
                Collections.singletonList(new AppTarget(VERSION, null, false, 23, null)), FormFactor.MOBILE);
        // Let other patches read the original version code during execute. If Metra
        // has already set the same value, finalization makes no additional change.
        return new ResourcePatch("旧パッチ版の上書き用にバージョンコードを維持",
                "以前のTikTok 47.4.3で内部番号を最大値にした場合のみオンにしてください。以前と同じ署名鍵が必要です。今後も最大値（2147483647）のAPKでのみ上書きできます。",
                false, Collections.singletonList(app), Collections.emptySet(), Collections.emptySet(),
                new TikTokUpdateCodePatch(false), new TikTokUpdateCodePatch(true), null, null);
    }

    private static Attr androidAttr(Element e, String key) {
        Attr a = e.getAttributeNodeNS(NS, key);
        return a != null ? a : e.getAttributeNode("android:" + key);
    }

    static void apply(Element root) {
        Attr major = androidAttr(root, "versionCodeMajor");
        Attr code = androidAttr(root, "versionCode");
        Attr name = androidAttr(root, "versionName");
        if (!"manifest".equals(root.getNodeName()) || !PKG.equals(root.getAttribute("package"))
                || !root.getAttribute("split").isEmpty() || name == null || !VERSION.equals(name.getValue())
                || (major != null && !"0".equals(major.getValue())) || code == null
                || !(ORIGINAL.equals(code.getValue()) || PREVIOUS.equals(code.getValue())))
            throw new IllegalStateException("対応するTikTok 47.4.3の元APKを選んでください。");
        if (!PREVIOUS.equals(code.getValue())) code.setValue(PREVIOUS);
    }

    @Override public Unit invoke(ResourcePatchContext context) {
        if (!PKG.equals(context.getPackageMetadata().getPackageName())
                || !VERSION.equals(context.getPackageMetadata().getVersionName()))
            throw new IllegalStateException("TikTok 47.4.3専用です。");
        if (!finishing) return Unit.INSTANCE;
        try (Document doc = context.document("AndroidManifest.xml")) {
            apply(doc.getDocumentElement());
        }
        return Unit.INSTANCE;
    }
}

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
import org.w3c.dom.NodeList;

/** Opt in through the platform's target SDK gate. No hooks or new permissions. */
public final class MediaQueuePatch implements Function1<ResourcePatchContext, Unit> {
    private static final String NS = "http://schemas.android.com/apk/res/android";
    private static final String MX = "com.mxtech.videoplayer.pro";
    public static final ResourcePatch TIKTOK = make("TikTok", "TikTok", "com.zhiliaoapp.musically", "47.4.3", 23);
    public static final ResourcePatch AMAZON = make("Amazon ショッピング", "Amazon Shopping", "com.amazon.mShop.android.shopping", "32.19.0.100", 31);
    public static final ResourcePatch PLAYER = make("MX Player Pro", "MX Player Pro", MX, "1.93.4", 21);
    public static final ResourcePatch WEATHER = make("Yahoo!天気", "Yahoo!天気", "jp.co.yahoo.android.weather.type1", "11.39.0", 32);

    private final String pkg;
    private final String version;
    private MediaQueuePatch(String pkg, String version) {
        this.pkg = pkg;
        this.version = version;
    }

    private static ResourcePatch make(String title, String label, String pkg, String version, int minSdk) {
        AppTarget target = new AppTarget(version, null, false, minSdk, null);
        Compatibility compat = new Compatibility(pkg, label, null, null, (Integer)null, null,
                Collections.singletonList(target), FormFactor.MOBILE);
        String detail = "対象SDKを37に上げて、Android 17のロックフリーMessageQueueを使います。ほかの対象SDK依存の変更も適用されます。"
                + (MX.equals(pkg) ? "NASやキャストに接続できなくなる場合があります。" : "")
                + "問題があればこの項目をオフにして元のAPKから作り直してください。";
        return new ResourcePatch("ロックフリーMessageQueueを有効化（" + title + "）", detail, true,
                Collections.singletonList(compat), Collections.emptySet(), Collections.emptySet(),
                new MediaQueuePatch(pkg, version), null, null, null);
    }

    @Override public Unit invoke(ResourcePatchContext context) {
        if (!pkg.equals(context.getPackageMetadata().getPackageName())
                || !version.equals(context.getPackageMetadata().getVersionName()))
            throw new IllegalStateException("対象外のアプリまたはバージョンです。");
        try (Document doc = context.document("AndroidManifest.xml")) {
            apply(doc, pkg);
        }
        return Unit.INSTANCE;
    }

    private static Attr androidAttr(Element element, String key) {
        Attr a = element.getAttributeNodeNS(NS, key);
        return a != null ? a : element.getAttributeNode("android:" + key);
    }

    static void apply(org.w3c.dom.Document doc, String pkg) {
        Element root = doc.getDocumentElement();
        NodeList uses = doc.getElementsByTagName("uses-sdk");
        NodeList apps = doc.getElementsByTagName("application");
        if (!"manifest".equals(root.getNodeName()) || !pkg.equals(root.getAttribute("package"))
                || !root.getAttribute("split").isEmpty() || uses.getLength() != 1
                || uses.item(0).getParentNode() != root || apps.getLength() != 1
                || apps.item(0).getParentNode() != root)
            throw new IllegalStateException("対象の基本APKのマニフェストを確認できません。");
        Element sdk = (Element)uses.item(0);
        Attr target = androidAttr(sdk, "targetSdkVersion");
        Attr limit = androidAttr(sdk, "maxSdkVersion");
        if (target == null || (limit != null && Integer.parseInt(limit.getValue()) < 37))
            throw new IllegalStateException("対象SDKの指定を確認できません。");
        int value = Integer.parseInt(target.getValue());
        if (value < (MX.equals(pkg) ? 35 : 36))
            throw new IllegalStateException("未検証の対象SDKです。");
        // MX's player and list activities still use onBackPressed and key dispatch.
        Element app = (Element)apps.item(0);
        if (MX.equals(pkg) && value < 36 && androidAttr(app, "enableOnBackInvokedCallback") == null)
            app.setAttributeNS(NS, "android:enableOnBackInvokedCallback", "false");
        if (value < 37) target.setValue("37");
        System.out.println(pkg + " MessageQueue target SDK: " + target.getValue());
    }
}

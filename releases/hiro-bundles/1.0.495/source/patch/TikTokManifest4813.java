package app.hiro.tiktok4813.manifest;

import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.Document;
import java.util.Collections;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import org.w3c.dom.*;

/** Resource changes for the global release. Keep the upgrade code opt-in and apply it last. */
public final class TikTokManifest4813 implements Function1<ResourcePatchContext, Unit> {
    private static final String NS = "http://schemas.android.com/apk/res/android";
    private static final String PKG = "com.zhiliaoapp.musically", VER = "48.1.3";
    private static final String ORIGINAL = "2024801030", MAX = "2147483647";
    private static final Compatibility TARGET = new Compatibility(PKG, "TikTok", null, null,
            (Integer)null, null, Collections.singletonList(new AppTarget(VER,null,false,23,null)), FormFactor.MOBILE);
    public static final ResourcePatch QUEUE = new ResourcePatch(
            "ロックフリーMessageQueueを有効化（TikTok 48.1.3）",
            "対象SDKを37に上げ、Android 17のロックフリーMessageQueueを使います。ほかの対象SDK依存の動作も変わります。問題があればオフにして元のAPKから作り直してください。",
            true, Collections.singletonList(TARGET), Collections.emptySet(), Collections.emptySet(),
            new TikTokManifest4813(0),null,null,null);
    public static final ResourcePatch UPDATE = new ResourcePatch(
            "旧パッチ版の上書き用にバージョンコードを維持（TikTok 48.1.3）",
            "旧版の内部番号が最大値（2147483647）の場合にオンにします。同じ署名鍵が必要です。今後も最大値のAPKでのみ上書きできます。",
            false, Collections.singletonList(TARGET), Collections.emptySet(), Collections.emptySet(),
            new TikTokManifest4813(1),new TikTokManifest4813(2),null,null);
    private final int mode;
    private TikTokManifest4813(int mode){this.mode=mode;}
    private static Attr attr(Element e, String name) {
        Attr a=e.getAttributeNodeNS(NS,name);
        return a==null ? e.getAttributeNode("android:"+name) : a;
    }
    static void apply(org.w3c.dom.Document doc, int mode) {
        Element root=doc.getDocumentElement();
        Attr name=attr(root,"versionName"),code=attr(root,"versionCode"),major=attr(root,"versionCodeMajor");
        NodeList uses=doc.getElementsByTagName("uses-sdk"), apps=doc.getElementsByTagName("application");
        if (!"manifest".equals(root.getNodeName()) || !PKG.equals(root.getAttribute("package"))
                || !root.getAttribute("split").isEmpty() || name==null || !VER.equals(name.getValue())
                || (major!=null && !"0".equals(major.getValue())) || code==null
                || !(ORIGINAL.equals(code.getValue())||MAX.equals(code.getValue()))
                || uses.getLength()!=1 || apps.getLength()!=1 || uses.item(0).getParentNode()!=root
                || apps.item(0).getParentNode()!=root)
            throw new IllegalStateException("TikTok 48.1.3（2024801030）の元APKを選んでください。");
        if (mode==0) {
            Element sdk=(Element)uses.item(0);
            Attr target=attr(sdk,"targetSdkVersion"),limit=attr(sdk,"maxSdkVersion");
            if (target==null || !("36".equals(target.getValue())||"37".equals(target.getValue()))
                    || (limit!=null && Integer.parseInt(limit.getValue())<37))
                throw new IllegalStateException("TikTok 48.1.3の対象SDKを確認できません。");
            if ("36".equals(target.getValue())) target.setValue("37");
            System.out.println("TikTok 48.1.3 targetSdkVersion="+target.getValue());
        } else if (mode==2) {
            if (!MAX.equals(code.getValue())) code.setValue(MAX);
            System.out.println("TikTok 48.1.3 versionCode="+code.getValue());
        }
    }
    @Override public Unit invoke(ResourcePatchContext context) {
        if (!PKG.equals(context.getPackageMetadata().getPackageName())
                || !VER.equals(context.getPackageMetadata().getVersionName()))
            throw new IllegalStateException("TikTok 48.1.3専用です。");
        try (Document doc=context.document("AndroidManifest.xml")) { apply(doc,mode); }
        return Unit.INSTANCE;
    }
}

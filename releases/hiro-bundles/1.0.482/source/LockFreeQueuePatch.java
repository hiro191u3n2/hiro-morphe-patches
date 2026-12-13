package app.hiro.lockfree.patches;

import app.morphe.patcher.patch.ResourcePatch;
import app.morphe.patcher.patch.ResourcePatchContext;
import app.morphe.patcher.util.Document;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import app.morphe.patcher.patch.Compatibility;
import app.morphe.patcher.patch.AppTarget;
import app.morphe.patcher.patch.FormFactor;
import java.util.ArrayList;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import org.w3c.dom.Attr;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** Only the package's own base manifest opts in. No app code or permissions are injected. */
public final class LockFreeQueuePatch implements Function1<ResourcePatchContext, Unit> {
    private static final String NS = "http://schemas.android.com/apk/res/android";
    private static final String DESCRIPTION = "Android 17以降で画面更新時の待ちを減らすため、対象SDKを36から37に変更します。Android 17の他の動作変更も適用されます。問題が出た場合はこの項目をオフにし、元のAPKに再適用してください。";
    public static final ResourcePatch X = make("X", "com.twitter.android", "12.50.0-prod.01", "12.48.1-prod.01");
    public static final ResourcePatch SWIFTKEY = make("SwiftKey Beta", "com.touchtype.swiftkey.beta", "9.13.16.4");
    public static final ResourcePatch GALLERY = make("Fossify Gallery", "org.fossify.gallery", "1.14.0");
    private final String pkg;
    private final Set<String> versions;
    private LockFreeQueuePatch(String pkg, Set<String> versions) {
        this.pkg = pkg;
        this.versions = versions;
    }
    private static ResourcePatch make(String app, String pkg, String... versions) {
        Set<String> allowed = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(versions)));
        String label = app.equals("X") ? "NewX" : app.equals("SwiftKey Beta") ? "Microsoft SwiftKey Beta" : app;
        ArrayList<AppTarget> targets = new ArrayList<>();
        for (String version : versions) targets.add(new AppTarget(version, null, false, pkg.equals("com.twitter.android") ? (version.startsWith("12.50.") ? 28 : 32) : 26, null));
        Compatibility compat = new Compatibility(pkg, label, null, null, (Integer)null, null, targets, FormFactor.MOBILE);
        return new ResourcePatch("ロックフリーMessageQueueを有効化（" + app + "）", DESCRIPTION, true,
                Collections.singletonList(compat), Collections.emptySet(), Collections.emptySet(),
                new LockFreeQueuePatch(pkg, allowed), null, null, null);
    }
    @Override public Unit invoke(ResourcePatchContext context) {
        if (!pkg.equals(context.getPackageMetadata().getPackageName())
                || !versions.contains(context.getPackageMetadata().getVersionName()))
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
    // Piko can rename X before the other resource patches execute. The original
    // package and release are checked in invoke. Also verify the X application.
    private static boolean matches(Element root, String pkg) {
        String current = root.getAttribute("package");
        if (pkg.equals(current)) return true;
        if (!"com.twitter.android".equals(pkg) || current.isEmpty()) return false;
        NodeList apps = root.getElementsByTagName("application");
        if (apps.getLength()!=1 || apps.item(0).getParentNode()!=root) return false;
        Attr name = androidAttr((Element)apps.item(0), "name");
        return name != null && "com.x.android.XApplication".equals(name.getValue());
    }
    static void apply(org.w3c.dom.Document doc, String pkg) {
        Element root = doc.getDocumentElement();
        NodeList uses = doc.getElementsByTagName("uses-sdk");
        if (!"manifest".equals(root.getNodeName()) || !matches(root, pkg)
                || !root.getAttribute("split").isEmpty() || uses.getLength()!=1
                || uses.item(0).getParentNode()!=root)
            throw new IllegalStateException("対象の基本APKのマニフェストを確認できません。");
        Element sdk = (Element)uses.item(0);
        Attr target = androidAttr(sdk, "targetSdkVersion");
        Attr limit = androidAttr(sdk, "maxSdkVersion");
        if (target == null || (limit != null && Integer.parseInt(limit.getValue()) < 37))
            throw new IllegalStateException("対象SDKの指定を確認できません。");
        int value = Integer.parseInt(target.getValue());
        if (value < 36) throw new IllegalStateException("対象SDKが36未満のAPKは未対応です。");
        if (value == 36) target.setValue("37");
        System.out.println(pkg + " MessageQueue target SDK: " + target.getValue());
    }
}

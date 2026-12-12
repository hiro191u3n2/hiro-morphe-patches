package app.hiro.berryqueue.patches;

import app.morphe.patcher.patch.ResourcePatchContext;
import app.morphe.patcher.util.Document;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import org.w3c.dom.Attr;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** In 3.84.37 change only the target SDK. Retain the existing startup path. */
final class BerryMessageQueuePatch$3 implements Function1<ResourcePatchContext,Unit> {
    @Override public Unit invoke(ResourcePatchContext context) {
        if (!BerryMessageQueuePatch.PACKAGE.equals(context.getPackageMetadata().getPackageName()))
            throw new IllegalStateException("Berry Browser package required");
        try (Document manifest = context.document("AndroidManifest.xml")) {
            if (!"3.84.37".equals(context.getPackageMetadata().getVersionName())) {
                BerryMessageQueuePatch.applyManifest(manifest);
                return Unit.INSTANCE;
            }
            Element root = manifest.getDocumentElement();
            NodeList tags = manifest.getElementsByTagName("uses-sdk");
            if (!"manifest".equals(root.getNodeName())
                    || !BerryMessageQueuePatch.PACKAGE.equals(root.getAttribute("package"))
                    || !root.getAttribute("split").isEmpty() || tags.getLength() != 1
                    || tags.item(0).getParentNode() != root)
                throw new IllegalStateException("Berry 3.84.37 の基本マニフェストを確認できません。");
            Element sdk = (Element) tags.item(0);
            Attr target = sdk.getAttributeNodeNS(BerryMessageQueuePatch.NS, "targetSdkVersion");
            if (target == null) target = sdk.getAttributeNode("android:targetSdkVersion");
            String limit = sdk.getAttributeNS(BerryMessageQueuePatch.NS, "maxSdkVersion");
            if (limit.isEmpty()) limit = sdk.getAttribute("android:maxSdkVersion");
            if (target == null || (!limit.isEmpty() && Integer.parseInt(limit) < 37))
                throw new IllegalStateException("Berry 3.84.37 の対象 SDK を確認できません。");
            int original = Integer.parseInt(target.getValue());
            if (original < 36) throw new IllegalStateException("Unexpected Berry target SDK");
            if (original == 36) target.setValue("37");
            System.out.println("Berry 3.84.37 MessageQueue target SDK: " + target.getValue());
        }
        return Unit.INSTANCE;
    }
}

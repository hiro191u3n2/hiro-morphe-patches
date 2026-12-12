package app.hiro.berryqueue.patches;

import app.morphe.patcher.patch.ResourcePatchContext;
import app.morphe.patcher.util.Document;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;

/** Keep Berry 3.84.37's manifest unchanged during the Android 17 startup compatibility investigation. */
final class BerryMessageQueuePatch$3 implements Function1<ResourcePatchContext,Unit> {
    @Override public Unit invoke(ResourcePatchContext context) {
        if (!BerryMessageQueuePatch.PACKAGE.equals(context.getPackageMetadata().getPackageName()))
            throw new IllegalStateException("Berry Browser package required");
        if ("3.84.37".equals(context.getPackageMetadata().getVersionName())) {
            System.out.println("Berry 3.84.37 の起動時の互換性を保つため、対象 SDK と LAN 権限を元の設定に維持します。");
            return Unit.INSTANCE;
        }
        try (Document manifest = context.document("AndroidManifest.xml")) {
            BerryMessageQueuePatch.applyManifest(manifest);
        }
        return Unit.INSTANCE;
    }
}

package app.hiro.berryqueue.patches;

import app.morphe.patcher.patch.BytecodePatchContext;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;

final class BerryMessageQueuePatch$2 implements Function1<BytecodePatchContext,Unit> {
    @Override public Unit invoke(final BytecodePatchContext context) {
        if (!BerryMessageQueuePatch.PACKAGE.equals(context.getPackageMetadata().getPackageName()))
            throw new IllegalStateException("Berry Browser package required");
        if ("3.84.37".equals(context.getPackageMetadata().getVersionName())) return Unit.INSTANCE;
        context.classDefForEach(new Function1<ClassDef,Unit>(){
            @Override public Unit invoke(ClassDef clazz) {
                context.mutableClassDefBy(clazz);
                return Unit.INSTANCE;
            }
        });
        return Unit.INSTANCE;
    }
}

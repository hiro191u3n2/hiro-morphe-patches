package app.hiro.knot.patches;

import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.*;
import kotlin.Unit;

public final class FcmDispatchPatch {
    public static final String NAME = "LINE 26.19.2のプッシュ通知の受信処理に対応";
    private static final String KNOT = "Lapp/zipper/knot/";
    private static final String HELPER = KNOT + "FcmDispatchCompat;";
    private static final String CONFIG = KNOT + "LineVersion$Config;";
    private static final String FIX = KNOT + "LineVersion$Config$NotificationFix;";
    private static final List<String> LOAD = List.of("Landroid/content/Context;", "Ljava/lang/ClassLoader;");
    public static final BytecodePatch PATCH = PatchKt.bytecodePatch(NAME,
            "通知改善でLINEの受信コールバックを識別し、26.19.2の通知はLINE標準の検証を通して処理します。", true, builder -> {
        builder.compatibleWith(new Compatibility("app.zipper.knot", "Knot", null, ApkFileType.APK,
                "#232323", null, List.of(new AppTarget("3.2.0", Collections.emptyMap(), false, null, null)), FormFactor.MOBILE));
        builder.extendWith(() -> FcmDispatchPatch.class.getResourceAsStream("/extensions/knot_fcm_dispatch.mpe"));
        builder.execute(ctx -> {
            if (!"app.zipper.knot".equals(ctx.getPackageMetadata().getPackageName())
                    || !"3.2.0".equals(ctx.getPackageMetadata().getVersionName()))
                throw new IllegalStateException("Knot 3.2.0 が必要です");
            var load = method(ctx, "LineVersion", "load", LOAD);
            int call = index(load, KNOT + "mapping/Mappings;->load(" + String.join("", LOAD) + ")" + CONFIG);
            var original = (FiveRegisterInstruction)load.getInstructions().get(call);
            load.replaceInstruction(call, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 2, original.getRegisterC(),
                    original.getRegisterD(), 0, 0, 0, new ImmutableMethodReference(HELPER,"load",LOAD,CONFIG)));

            // On the supported host, leave delivery validation to LINE and skip the token logger.
            var hook = method(ctx, "hooks/FcmFixHook", "hook", List.of(KNOT + "KnotConfig;", KNOT + "LoadParam;"));
            int start = index(hook, FIX + "->lineFcmOwnershipMethod:Ljava/lang/String;");
            int next = index(hook, FIX + "->firebaseReceiverEnvelopeClass:Ljava/lang/String;");
            var input = hook.getInstructions().get(start);
            if (input.getOpcode() != Opcode.IGET_OBJECT || next <= start) throw new IllegalStateException("Knot notification hook changed");
            var after = hook.newLabelForIndex(next);
            int scratch = ((TwoRegisterInstruction)input).getRegisterA();
            hook.addInstruction(start, new BuilderInstruction21c(Opcode.SGET_BOOLEAN, scratch,
                    new ImmutableFieldReference(HELPER, "nativeDelivery", "Z")));
            hook.addInstruction(start+1, new BuilderInstruction21t(Opcode.IF_NEZ, scratch, after));
            return Unit.INSTANCE;
        });
        return Unit.INSTANCE;
    });
    private static MutableMethodImplementation method(BytecodePatchContext ctx, String cls, String name, List<String> params) {
        for (var m : ctx.mutableClassDefBy(KNOT + cls + ";").getMethods())
            if (name.equals(m.getName()) && params.equals(m.getParameterTypes()))
                return ((MutableMethod)m).getImplementation();
        throw new IllegalStateException("Missing Knot method " + cls + "." + name);
    }
    private static int index(MutableMethodImplementation m, String ref) {
        int found=-1, i=0;
        for (var insn : m.getInstructions()) {
            if (insn instanceof ReferenceInstruction && ((ReferenceInstruction)insn).getReference().toString().equals(ref)) {
                if (found>=0) throw new IllegalStateException("Ambiguous Kotlin host reference " + ref);
                found=i;
            }
            i++;
        }
        if (found<0) throw new IllegalStateException("Missing Knot reference " + ref);
        return found;
    }
}

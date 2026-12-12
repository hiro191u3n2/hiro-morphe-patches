package app.hiro.knot.patches;

import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.*;
import kotlin.Unit;

public final class TalkSearchPatch {
    public static final String NAME = "トークリストの検索バーを非表示";
    private static final String KNOT = "Lapp/zipper/knot/";
    private static final String RUNTIME = KNOT + "TalkSearchOption;";
    private static final String STR = "Ljava/lang/String;";

    public static final BytecodePatch PATCH = PatchKt.bytecodePatch(NAME,
            "Knotの「画面表示」に切り替えを追加します。オンにするとLINEのトーク一覧の検索欄とQRアイコンが行ごと隠れます。初期設定はオフです。", true, builder -> {
        builder.compatibleWith(new Compatibility("app.zipper.knot", "Knot", null, ApkFileType.APK,
                "#232323", null, List.of(new AppTarget("3.3.0", Collections.emptyMap(), false, null, null),
                        new AppTarget("3.2.0", Collections.emptyMap(), false, null, null)), FormFactor.MOBILE));
        builder.dependsOn(BadgeSupport.SHARED);
        builder.extendWith(() -> TalkSearchPatch.class.getResourceAsStream("/extensions/knot_talk_search.mpe"));
        builder.execute(ctx -> {
            if (!"app.zipper.knot".equals(ctx.getPackageMetadata().getPackageName())
                    || !("3.3.0".equals(ctx.getPackageMetadata().getVersionName()) || "3.2.0".equals(ctx.getPackageMetadata().getVersionName()))) throw new IllegalStateException("Knot 3.3.0 / 3.2.0 が必要です");
            MutableMethodImplementation init = body(ctx, "KnotConfig", "<init>", Collections.emptyList());
            int snapshot = find(init, "Ljava/util/List;->toArray([Ljava/lang/Object;)[Ljava/lang/Object;");
            int registry = ((FiveRegisterInstruction)init.getInstructions().get(snapshot)).getRegisterC();
            init.addInstruction(snapshot, call("register", "Ljava/util/List;", "V", registry));

            for (String name : Arrays.asList("label", "description")) {
                MutableMethodImplementation text = body(ctx, "KnotConfig$Item", name, Collections.emptyList());
                int index = find(text, KNOT + "utils/ModuleResources;->get(I)" + STR);
                int res = ((FiveRegisterInstruction)text.getInstructions().get(index)).getRegisterC();
                text.replaceInstruction(index, call("text", "I", STR, res));
            }
            MutableMethodImplementation boot = body(ctx, "Main", "initializeModule",
                    Arrays.asList("Landroid/content/Context;", KNOT + "LoadParam;"));
            int afterLoad = find(boot, KNOT + "utils/ModuleResources;->invalidate()V") + 1;
            boot.addInstruction(afterLoad, call("install", KNOT + "LoadParam;", "V", boot.getRegisterCount() - 1));
            return Unit.INSTANCE;
        });
        return Unit.INSTANCE;
    });

    private static MutableMethodImplementation body(BytecodePatchContext ctx, String cls, String name, List<String> params) {
        for (Method method : ctx.mutableClassDefBy(KNOT + cls + ";").getMethods()) {
            if (name.equals(method.getName()) && params.equals(method.getParameterTypes())) {
                return ((MutableMethod) method).getImplementation();
            }
        }
        throw new IllegalStateException("Knot: missing " + cls + "." + name);
    }

    private static int find(MutableMethodImplementation method, String marker) {
        int index = 0, result = -1;
        for (Instruction insn : method.getInstructions()) {
            if (insn instanceof ReferenceInstruction) {
                String ref = ((ReferenceInstruction) insn).getReference().toString();
                if (ref.startsWith(RUNTIME)) throw new IllegalStateException("Knot: このパッチは適用済みです");
                if (marker.equals(ref)) {
                    if (result >= 0) throw new IllegalStateException("Knot: duplicate " + marker);
                    result = index;
                }
            }
            index++;
        }
        if (result < 0) throw new IllegalStateException("Knot: missing " + marker);
        return result;
    }

    private static BuilderInstruction35c call(String name, String param, String result, int register) {
        return new BuilderInstruction35c(Opcode.INVOKE_STATIC, 1, register, 0, 0, 0, 0,
                new ImmutableMethodReference(RUNTIME, name, Collections.singletonList(param), result));
    }
}

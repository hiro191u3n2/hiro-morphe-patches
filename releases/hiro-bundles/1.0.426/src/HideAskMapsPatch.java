package app.hiro.maps.patches;

import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11n;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import java.util.List;
import java.util.Map;
import java.util.Set;
import kotlin.Unit;

public final class HideAskMapsPatch {
    public static final String NAME = "検索バーの「相談」ボタンを非表示";
    private static final String VERSION = "26.44.06.1006895251";
    private static final Set<String> PACKAGES = Set.of("com.google.android.apps.maps", "org.ungoogled.android.apps.maps.microg");

    public static final BytecodePatch PATCH = PatchKt.bytecodePatch(NAME,
            "地図上部の検索バーから「相談」のアイコン・文字・タップ領域をまとめて隠します。", true, builder -> {
        for (String pkg : PACKAGES) {
            builder.compatibleWith(new Compatibility(pkg, pkg.startsWith("com.google") ? "Google Maps" : "microG Maps",
                    null, ApkFileType.APK, "#4285F4", null, List.of(new AppTarget(VERSION, Map.of(), false, 29, null)), FormFactor.MOBILE));
        }
        builder.execute(ctx -> {
            var app = ctx.getPackageMetadata();
            if (!PACKAGES.contains(app.getPackageName()) || !VERSION.equals(app.getVersionName()) || !"1068856906".equals(app.getVersionCode()))
                throw new IllegalStateException("Google マップ 26.44.06.1006895251 用です");
            var method = ctx.mutableClassDefBy("Logs;").getMethods().stream()
                    .filter(m -> m.toString().equals("Logs;->a(Lbhhr;)Ljava/lang/Object;")).findFirst()
                    .orElseThrow(() -> new IllegalStateException("検索バーの表示処理を特定できません"));
            var code = ((MutableMethod) method).getImplementation();
            var insns = code.getInstructions();
            int resultIndex = -1;
            for (int i = 1; i + 2 < insns.size(); i++) {
                if (insns.get(i).getOpcode() != Opcode.INVOKE_INTERFACE ||
                        !((ReferenceInstruction) insns.get(i)).getReference().toString().equals("Lpae;->i()Lozz;")) continue;
                if (resultIndex >= 0 || insns.get(i - 1).getOpcode() != Opcode.CHECK_CAST ||
                        !((ReferenceInstruction) insns.get(i - 1)).getReference().toString().equals("Lpae;") ||
                        insns.get(i + 1).getOpcode() != Opcode.MOVE_RESULT_OBJECT || insns.get(i + 2).getOpcode() != Opcode.GOTO)
                    throw new IllegalStateException("「相談」ボタンの表示条件が一致しません");
                resultIndex = i + 1;
            }
            if (resultIndex < 0) throw new IllegalStateException("「相談」ボタンが見つかりません");
            int model = ((OneRegisterInstruction) insns.get(resultIndex)).getRegisterA();
            // The optional child and its container use the same model. Null selects
            // Maps' own absent state on the initial bind and every subsequent bind.
            code.replaceInstruction(resultIndex, new BuilderInstruction11n(Opcode.CONST_4, model, 0));
            return Unit.INSTANCE;
        });
        return Unit.INSTANCE;
    });
}

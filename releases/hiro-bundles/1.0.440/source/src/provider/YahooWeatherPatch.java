package app.hiro.yahooweather.patches;

import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MethodImplementationBuilder;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.*;
import kotlin.Unit;

public final class YahooWeatherPatch {
    public static final String NAME = "現在の天気ウィジェットの文字崩れを補正";
    private static final String CTX = "Landroid/content/Context;";
    private static final String BUNDLE = "Landroid/os/Bundle;";
    private static final String NORMALIZER = "Lji1;";
    private static final String ORIGINAL = NORMALIZER + "->T(" + CTX + BUNDLE + ")V";
    private static final String BRIDGE = "hiroLiveWidgetSizes";
    private static final String EXTENSION = "Lapp/hiro/yahooweather/runtime/LiveWidgetSizes;";
    private static final String MANAGER = "Landroid/appwidget/AppWidgetManager;";
    private static final List<String> ID_ARGS = List.of(CTX, BUNDLE, "I");

    public static final BytecodePatch PATCH = PatchKt.bytecodePatch(NAME,
        "「現在の天気」で、横画面で更新してもホームの枠に合う文字配置を選べるよう、ホームが通知した表示サイズを保持します。",
        true, builder -> {
            builder.compatibleWith(new Compatibility("jp.co.yahoo.android.weather.type1", "Yahoo!天気", null,
                ApkFileType.APKS, "#2879ED", null, List.of(new AppTarget("11.39.0", 11390001,
                false, 32, null)), FormFactor.MOBILE));
            builder.extendWith(() -> YahooWeatherPatch.class.getResourceAsStream("/extensions/yahoo_weather.mpe"));
            builder.execute(ctx -> {
                var helper = ctx.mutableClassDefBy(NORMALIZER);
                MutableMethodImplementation original = body(ctx, NORMALIZER, "T", List.of(CTX, BUNDLE));
                match(original, BUNDLE + "->putParcelableArrayList(Ljava/lang/String;Ljava/util/ArrayList;)V");
                match(original, "Landroid/content/res/Configuration;->orientation:I");
                match(original, NORMALIZER + "->J(" + CTX + ")Z");
                if (helper.getMethods().stream().anyMatch(m -> m.getName().equals(BRIDGE))) {
                    throw new IllegalStateException("既存のサイズ補正が見つかりました");
                }
                helper.getMethods().add(createBridge());
                redirect(ctx, "Lhu1;", "n", List.of("Lz75;", CTX, "Lny;", "Lau1;"), false);
                redirect(ctx, "Lhu1;", "o", List.of("Lz75;", CTX, "Lcu1;"), false);
                redirect(ctx, "Ld6;", "invokeSuspend", List.of("Ljava/lang/Object;"), false);
                redirect(ctx, "Lsf4;", "c", List.of(CTX, "I"), false);
                redirect(ctx, "Ls12;", "onAppWidgetOptionsChanged", List.of(CTX, MANAGER, "I", BUNDLE), true);
                return Unit.INSTANCE;
            });
            return Unit.INSTANCE;
        });

    private static MutableMethod createBridge() {
        // One local plus the original context, options, and the widget ID (v1..v3).
        MethodImplementationBuilder code = new MethodImplementationBuilder(4);
        code.addInstruction(call(NORMALIZER, "J", List.of(CTX), "Z", 1));
        code.addInstruction(new BuilderInstruction11x(Opcode.MOVE_RESULT, 0));
        code.addInstruction(new BuilderInstruction21t(Opcode.IF_NEZ, 0, code.getLabel("done")));
        code.addInstruction(call(EXTENSION, "prepare", ID_ARGS, "Z", 1, 2, 3));
        code.addInstruction(new BuilderInstruction11x(Opcode.MOVE_RESULT, 0));
        code.addInstruction(new BuilderInstruction21t(Opcode.IF_NEZ, 0, code.getLabel("done")));
        code.addInstruction(call(NORMALIZER, "T", List.of(CTX, BUNDLE), "V", 1, 2));
        code.addLabel("done");
        code.addInstruction(new BuilderInstruction10x(Opcode.RETURN_VOID));
        List<ImmutableMethodParameter> parameters = new ArrayList<>();
        for (String type : ID_ARGS) parameters.add(new ImmutableMethodParameter(type, Set.of(), null));
        return new MutableMethod(new ImmutableMethod(NORMALIZER, BRIDGE, parameters, "V",
                AccessFlags.PUBLIC.getValue() | AccessFlags.STATIC.getValue(), Set.of(), Set.of(),
                code.getMethodImplementation()));
    }

    private static void redirect(BytecodePatchContext ctx, String owner, String name,
                                 List<String> parameters, boolean optionsCallback) {
        MutableMethodImplementation body = body(ctx, owner, name, parameters);
        int index = match(body, ORIGINAL);
        var instructions = body.getInstructions();
        var old = (FiveRegisterInstruction) instructions.get(index);
        if (instructions.get(index).getOpcode() != Opcode.INVOKE_STATIC || old.getRegisterCount() != 2) {
            throw new IllegalStateException("サイズ更新の命令が一致しません " + name);
        }
        int id;
        if (optionsCallback) {
            id = body.getRegisterCount() - 2; // last arguments are int widgetId and Bundle options
            if (old.getRegisterC() != id - 2 || old.getRegisterD() != id + 1) {
                throw new IllegalStateException("サイズ変更の引数が一致しません");
            }
        } else {
            // Same ID supplied to getAppWidgetOptions; no move/reassignment is allowed in between.
            if (index < 3 || !ref(body, index - 3).equals(MANAGER + "->getAppWidgetOptions(I)" + BUNDLE)
                || instructions.get(index - 2).getOpcode() != Opcode.MOVE_RESULT_OBJECT
                || !ref(body, index - 1).equals("Ljava/lang/Object;->getClass()Ljava/lang/Class;")) {
                throw new IllegalStateException("サイズとウィジェットIDの対応が一致しません " + name);
            }
            int optionsRegister = ((OneRegisterInstruction) instructions.get(index - 2)).getRegisterA();
            if (optionsRegister != old.getRegisterD()) throw new IllegalStateException("サイズ引数が一致しません");
            id = ((FiveRegisterInstruction) instructions.get(index - 3)).getRegisterD();
            if (id == optionsRegister) throw new IllegalStateException("IDが上書きされています");
        }
        body.replaceInstruction(index, call(NORMALIZER, BRIDGE, ID_ARGS, "V", old.getRegisterC(), old.getRegisterD(), id));
    }

    private static MutableMethodImplementation body(BytecodePatchContext ctx, String type, String name,
                                                     List<String> parameters) {
        for (MutableMethod method : ctx.mutableClassDefBy(type).getMethods()) {
            if (method.getName().equals(name) && method.getParameterTypes().equals(parameters)
                && method.getImplementation() != null) return method.getImplementation();
        }
        throw new IllegalStateException("サイズ処理が見つかりません " + type + name);
    }

    private static int match(MutableMethodImplementation body, String reference) {
        int found = -1;
        for (int i = 0; i < body.getInstructions().size(); i++) {
            if (!ref(body, i).equals(reference)) continue;
            if (found >= 0) throw new IllegalStateException("サイズ処理の候補が複数あります " + reference);
            found = i;
        }
        if (found < 0) throw new IllegalStateException("対象のサイズ処理がありません " + reference);
        return found;
    }

    private static String ref(MutableMethodImplementation body, int index) {
        var instruction = body.getInstructions().get(index);
        return instruction instanceof ReferenceInstruction ? ((ReferenceInstruction) instruction).getReference().toString() : "";
    }

    private static BuilderInstruction35c call(String type, String name, List<String> args, String result, int... registers) {
        int[] words = Arrays.copyOf(registers, 5);
        return new BuilderInstruction35c(Opcode.INVOKE_STATIC, registers.length, words[0], words[1], words[2], words[3],
                words[4], new ImmutableMethodReference(type, name, args, result));
    }
}

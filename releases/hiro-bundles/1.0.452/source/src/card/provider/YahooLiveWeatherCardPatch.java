package app.hiro.yahooweathercard.patches;

import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import kotlin.Unit;
import java.util.List;

public final class YahooLiveWeatherCardPatch {
    public static final String NAME = "現在の天気ウィジェットの気温を大きく表示";
    private static final List<String> INPUTS = List.of("Lja7;", "Lu66;", "Lsya;", "Le34;");
    public static final BytecodePatch PATCH = PatchKt.bytecodePatch(NAME,
        "Yahoo!天気の「現在の天気」で気温を大きく表示し、その下の湿度・風速・雨量・日の入り時刻も大きく表示します。ホームの枠の大きさと背景設定に合わせて表示します。",
        true, b -> {
            b.compatibleWith(new Compatibility("jp.co.yahoo.android.weather.type1", "Yahoo!天気", null,
                ApkFileType.APKS, "#2879ED", null, List.of(new AppTarget("11.39.0", 11390001, false, 32, null)), FormFactor.MOBILE));
            b.extendWith(() -> YahooLiveWeatherCardPatch.class.getResourceAsStream("/extensions/yahoo_live_weather_card.mpe"));
            b.execute(ctx -> {
                install(ctx);
                SunsetCaptureHook.install(ctx);
                LiveGlanceClockHook.install(ctx);
                return Unit.INSTANCE;
            });
            return Unit.INSTANCE;
        });

    private static void install(BytecodePatchContext context) {
        var signature = List.of("Lja7;", "Lu66;", "Lsya;", "Le34;", "I");
        MutableMethod method = context.mutableClassDefBy("Lwi1;").getMethods().stream()
            .filter(m -> m.getName().equals("e") && m.getReturnType().equals("V") && m.getParameterTypes().equals(signature))
            .findFirst().orElseThrow(() -> new IllegalStateException("現在の天気の描画処理が見つかりません"));
        MutableMethodImplementation code = method.getImplementation();
        if (code == null || code.getRegisterCount() != 12) throw unexpected();
        var slot = code.getInstructions();
        int start = unique(code, "Llf4;->a:Llf4;");
        int close = unique(code, "Le34;->s()Lel9;");
        int skip = unique(code, "Le34;->V()V");
        int click = unique(code, "Lju6;->x(Lnf4;Lo7;)Lnf4;");
        if (start < 3 || slot.get(start - 1).getOpcode() != Opcode.IF_EQZ ||
            slot.get(start - 2).getOpcode() != Opcode.MOVE_RESULT ||
            !reference(code, start - 3).equals("Le34;->S(IZ)Z") ||
            !reference(code, start + 1).equals("Lli6;->z(Lnf4;)Lnf4;") ||
            !(start < click && click < skip && skip + 1 == close)) throw unexpected();
        var oldStart = code.newLabelForIndex(start);
        var finish = code.newLabelForIndex(close);
        // Stock e() has five arguments at v7..v11, v0 is dead here. Its epilogue calls
        // endRestartGroup on v4, which the stock rendering and skip branches set from v10.
        code.addInstruction(start++, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 4, 7, 8, 9, 10, 0,
                new ImmutableMethodReference("LHiroLiveWeatherCard;", "show", INPUTS, "Z")));
        code.addInstruction(start++, new BuilderInstruction11x(Opcode.MOVE_RESULT, 0));
        code.addInstruction(start++, new BuilderInstruction21t(Opcode.IF_EQZ, 0, oldStart));
        code.addInstruction(start++, new BuilderInstruction12x(Opcode.MOVE_OBJECT, 4, 10));
        code.addInstruction(start, new BuilderInstruction20t(Opcode.GOTO_16, finish));
    }

    private static String reference(MutableMethodImplementation code, int index) {
        var instruction = code.getInstructions().get(index);
        return instruction instanceof ReferenceInstruction ? ((ReferenceInstruction) instruction).getReference().toString() : "";
    }

    private static int unique(MutableMethodImplementation code, String target) {
        int match = -1;
        for (int i = 0; i < code.getInstructions().size(); i++) {
            if (!reference(code, i).equals(target)) continue;
            if (match >= 0) throw unexpected();
            match = i;
        }
        if (match < 0) throw unexpected();
        return match;
    }

    private static IllegalStateException unexpected() {
        return new IllegalStateException("現在の天気の描画・再描画・タップ処理が対応版と一致しません");
    }
}

package app.hiro.yahoorefresh.patches;

import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.immutable.reference.*;
import java.util.Arrays;
import java.util.List;
import kotlin.Unit;

public final class YahooScreenRefreshPatch {
    public static final String NAME = "画面点灯中に現在の天気を10分ごとに更新";
    private static final String CONTEXT = "Landroid/content/Context;";
    private static final String INTENT = "Landroid/content/Intent;";
    private static final String SCHEDULE = "LHiroLiveSchedule;";
    private static final String LIVE = "Ljp/co/yahoo/android/weather/feature/widget/LiveWidgetReceiver;";
    private static final String APP = "Ljp/co/yahoo/android/weather/app/ReleaseApplication;";
    private static final String SHARED_WORKER = "Ljp/co/yahoo/android/weather/feature/widget/manage/WidgetUpdateWorker;";
    private static final String NY = "Lny;", CONTINUATION = "Lcu1;";
    public static final BytecodePatch PATCH = PatchKt.bytecodePatch(NAME,
        "「現在の天気」を画面点灯中に約10分間隔で取得し、消灯中は停止します。画面が点灯したときにも最新データを確認します。",
        true, b -> {
            b.compatibleWith(new Compatibility("jp.co.yahoo.android.weather.type1", "Yahoo!天気", null,
                ApkFileType.APKS, "#2879ED", null, List.of(new AppTarget("11.39.0", 11390001, false, 32, null)), FormFactor.MOBILE));
            b.extendWith(() -> YahooScreenRefreshPatch.class.getResourceAsStream("/extensions/yahoo_screen_refresh.mpe"));
            b.execute(ctx -> {
                hookLifecycle(ctx);
                hookLiveUpdates(ctx);
                protectSharedLocation(ctx);
                return Unit.INSTANCE;
            });
            return Unit.INSTANCE;
        });

    private static void hookLifecycle(BytecodePatchContext ctx) {
        var startup = body(ctx, APP, "onCreate", 14);
        int initialized = point(startup, "Landroid/app/Application;->getProcessName()Ljava/lang/String;");
        if (!ref(startup, 0).equals(APP + "->a()V") || initialized == 0) throw changed();
        startup.addInstruction(initialized, call(SCHEDULE, "initialize", List.of(CONTEXT), "V", 13));

        // The stock Glance base marks onReceive final. Preserve all sibling receivers,
        // plus every original live action, passing only our authenticated timer to the extension.
        var receive = body(ctx, "Ls12;", "onReceive", 11, CONTEXT, INTENT);
        point(receive, "Landroid/content/Intent;->getAction()Ljava/lang/String;");
        if (ctx.mutableClassDefBy(LIVE).getMethods().stream().anyMatch(m -> m.getName().equals("onReceive"))) throw changed();
        var pass = receive.newLabelForIndex(0);
        receive.addInstruction(0, new BuilderInstruction22c(Opcode.INSTANCE_OF, 0, 8, new ImmutableTypeReference(LIVE)));
        receive.addInstruction(1, new BuilderInstruction21t(Opcode.IF_EQZ, 0, pass));
        receive.addInstruction(2, call(SCHEDULE, "receive", List.of(CONTEXT, INTENT), "Z", 9, 10));
        receive.addInstruction(3, new BuilderInstruction11x(Opcode.MOVE_RESULT, 0));
        receive.addInstruction(4, new BuilderInstruction21t(Opcode.IF_EQZ, 0, pass));
        receive.addInstruction(5, new BuilderInstruction10x(Opcode.RETURN_VOID));
    }

    private static void hookLiveUpdates(BytecodePatchContext ctx) {
        var update = body(ctx, "Lq66;", "d", 24, NY, CONTINUATION);
        point(update, "Lq66;->a:" + CONTEXT); // stock v5 = per-repo application context
        // v20 is a temporary for completed coroutine-result swaps; it is dead at each
        // boundary, including continuations that have resumed after the display went dark.
        for (String boundary : List.of(
                "Ll66;->b(" + CONTEXT + "Lny;Lau1;)Ljava/lang/Object;",
                "Lr99;->k(Ld2d;Lcu1;)Ljava/lang/Object;",
                "Lys3;->a(Ljava/lang/String;Lau1;)Ljava/lang/Object;",
                "Lj0c;->a(Ljava/lang/String;Lcu1;)Ljava/lang/Object;",
                "Ll66;->f(" + CONTEXT + "Lny;Ls14;Lcu1;)Ljava/lang/Object;")) {
            guard(update, point(update, boundary), 5, 20);
        }
        var redraw = body(ctx, "Lq66;", "a", 9, NY, CONTINUATION);
        int draw = point(redraw, "Lhu1;->n(Lz75;" + CONTEXT + "Lny;Lau1;)Ljava/lang/Object;");
        if (!ref(redraw, draw - 1).equals("Lq66;->a:" + CONTEXT)) throw changed();
        guard(redraw, draw, 6, 4);
    }

    private static void guard(MutableMethodImplementation code, int index, int ctx, int tmp) {
        var allowed = code.newLabelForIndex(index);
        code.addInstruction(index++, call(SCHEDULE, "interactive", List.of(CONTEXT), "Z", ctx));
        code.addInstruction(index++, new BuilderInstruction11x(Opcode.MOVE_RESULT, tmp));
        code.addInstruction(index++, new BuilderInstruction21t(Opcode.IF_NEZ, tmp, allowed));
        code.addInstruction(index++, new BuilderInstruction21c(Opcode.SGET_OBJECT, tmp,
                new ImmutableFieldReference("Ljava/lang/Boolean;", "TRUE", "Ljava/lang/Boolean;")));
        code.addInstruction(index, new BuilderInstruction11x(Opcode.RETURN_OBJECT, tmp));
    }

    private static void protectSharedLocation(BytecodePatchContext ctx) {
        // The standard periodic worker services five widget types. Substitute just its live
        // request with our common deadline, leaving the other type results and iteration intact.
        var batch = body(ctx, SHARED_WORKER, "c", 9, "Lau1;");
        int live = point(batch, "Lq66;->b(Lcu1;)Ljava/lang/Object;");
        if (!ref(batch, live - 1).equals(SHARED_WORKER + "->l:Lq66;") ||
            batch.getInstructions().get(live + 1).getOpcode() != Opcode.MOVE_RESULT_OBJECT) throw changed();
        batch.replaceInstruction(live - 1, new BuilderInstruction22c(Opcode.IGET_OBJECT, 8, 7,
                new ImmutableFieldReference(SHARED_WORKER, "g", CONTEXT)));
        batch.replaceInstruction(live, call("LHiroSharedWidgetLocation;", "periodicLive", List.of(CONTEXT), "Ljava/lang/Object;", 8));
        var locate = body(ctx, SHARED_WORKER, "e", 6, CONTINUATION);
        point(locate, "Liv9;->a(Lcu1;)Ljava/lang/Object;");
        int index = point(locate, "Lyb6;->a(" + CONTEXT + ")Z");
        if (!ref(locate, index - 1).equals(SHARED_WORKER + "->g:" + CONTEXT)) throw changed();
        var allowed = locate.newLabelForIndex(index);
        locate.addInstruction(index++, call("LHiroSharedWidgetLocation;", "needed", List.of(CONTEXT), "Z", 5));
        locate.addInstruction(index++, new BuilderInstruction11x(Opcode.MOVE_RESULT, 1));
        locate.addInstruction(index++, new BuilderInstruction21t(Opcode.IF_NEZ, 1, allowed));
        locate.addInstruction(index, new BuilderInstruction11x(Opcode.RETURN_OBJECT, 2)); // stock Unit
    }

    private static BuilderInstruction35c call(String owner, String name, List<String> inputs, String result, int... regs) {
        var r = Arrays.copyOf(regs, 5);
        return new BuilderInstruction35c(Opcode.INVOKE_STATIC, regs.length, r[0], r[1], r[2], r[3], r[4],
                new ImmutableMethodReference(owner, name, inputs, result));
    }

    private static MutableMethodImplementation body(BytecodePatchContext ctx, String owner, String name, int regs, String... inputs) {
        MutableMethod method = ctx.mutableClassDefBy(owner).getMethods().stream()
                .filter(m -> m.getName().equals(name) && m.getParameterTypes().equals(List.of(inputs)))
                .findFirst().orElseThrow(YahooScreenRefreshPatch::changed);
        var code = method.getImplementation();
        if (code == null || code.getRegisterCount() != regs) throw changed();
        return code;
    }
    private static String ref(MutableMethodImplementation code, int i) {
        var op = code.getInstructions().get(i);
        return op instanceof ReferenceInstruction ? ((ReferenceInstruction) op).getReference().toString() : "";
    }
    private static int point(MutableMethodImplementation code, String match) {
        int result = -1;
        for (int i = 0; i < code.getInstructions().size(); i++) {
            if (!ref(code, i).equals(match)) continue;
            if (result >= 0) throw changed();
            result = i;
        }
        if (result < 0) throw changed();
        return result;
    }
    private static IllegalStateException changed() {
        return new IllegalStateException("現在の天気の受信・データ取得経路が対応版と一致しません");
    }
}

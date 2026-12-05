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
                OfflineDrawHook.install(ctx);
                LiveStatusHook.install(ctx);
                prioritizeLiveSession(ctx);
                protectSharedLocation(ctx);
                catchUpCurrentArea(ctx);
                return Unit.INSTANCE;
            });
            return Unit.INSTANCE;
        });

    private static void prioritizeLiveSession(BytecodePatchContext ctx) {
        var code = body(ctx, "Lpha;", "c", 29, CONTEXT, "Lxy;", CONTINUATION);
        int input = point(code, "Lma6;->f(Lx42;)Lma6;");
        int build = input + 3;
        if (!ref(code, build).equals("Lma6;->b()Lw8d;") ||
                !ref(code, build - 1).equals("Lpy7;") ||
                !ref(code, build + 2).equals("Lqy7;") ||
                !ref(code, build + 3).equals("Lxy;->a:Ljava/lang/String;") ||
                point(code, "Ljava/util/Map;->put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;") >= input)
            throw changed();
        var session = (BuilderInstruction22c) code.getInstructions().get(build + 3);
        var request = (BuilderInstruction35c) code.getInstructions().get(build);
        if (session.getRegisterB() != 1 || request.getRegisterC() != 0 ||
                code.getInstructions().get(input + 1).getOpcode() != Opcode.MOVE_RESULT_OBJECT)
            throw changed();
        // v2 previously held input Data; its next use reloads the same Context from p1.
        code.addInstruction(build++, new BuilderInstruction22x(Opcode.MOVE_OBJECT_FROM16, 2, 26));
        code.addInstruction(build, call("LHiroLiveRenderWork;", "prepare",
                List.of("Lma6;", "Lxy;", CONTEXT), "V", 0, 1, 2));
    }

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
        receive.addInstruction(2, call(SCHEDULE, "receive", List.of("Landroid/content/BroadcastReceiver;", CONTEXT, INTENT), "Z", 8, 9, 10));
        receive.addInstruction(3, new BuilderInstruction11x(Opcode.MOVE_RESULT, 0));
        receive.addInstruction(4, new BuilderInstruction21t(Opcode.IF_EQZ, 0, pass));
        receive.addInstruction(5, new BuilderInstruction10x(Opcode.RETURN_VOID));
    }

    private static void hookLiveUpdates(BytecodePatchContext ctx) {
        // Stock LiveWorker.c's initial path holds the extracted input Data in v5 and the
        // worker itself in v4. Resumed work branches past this block. v1 is dead here.
        String worker = "Ljp/co/yahoo/android/weather/feature/widget/impl/live/LiveWorker;";
        var run = body(ctx, worker, "c", 6, "Lau1;");
        int ids = point(run, "Lx42;->e()[I");
        if (!ref(run, ids - 1).equals("Landroidx/work/WorkerParameters;->b:Lx42;") ||
                !ref(run, ids - 2).equals("Ld56;->b:Landroidx/work/WorkerParameters;") ||
                !ref(run, ids + 1).isEmpty() || run.getInstructions().get(ids + 1).getOpcode() != Opcode.MOVE_RESULT_OBJECT) throw changed();
        run.addInstruction(ids++, new BuilderInstruction22c(Opcode.IGET_OBJECT, 1, 4,
                new ImmutableFieldReference(worker, "g", "Lq66;")));
        run.addInstruction(ids++, new BuilderInstruction22c(Opcode.IGET_OBJECT, 1, 1,
                new ImmutableFieldReference("Lq66;", "a", CONTEXT)));
        run.addInstruction(ids++, call("LHiroLiveRefreshWork;", "started", List.of(CONTEXT, "Lx42;"), "V", 1, 5));

        var done = run.newLabelForIndex(point(run, "Lc56;->a()Lb56;"));
        run.addInstruction(ids++, call("LHiroLiveObservationRetry;", "begin",
                List.of(CONTEXT, "Lx42;", CONTINUATION), "Z", 1, 5, 0));
        run.addInstruction(ids++, new BuilderInstruction11x(Opcode.MOVE_RESULT, 1));
        run.addInstruction(ids, new BuilderInstruction21t(Opcode.IF_EQZ, 1, done));
        int success = point(run, "Lc56;->a()Lb56;");
        if (run.getInstructions().get(success + 1).getOpcode() != Opcode.MOVE_RESULT_OBJECT ||
                run.getInstructions().get(success + 2).getOpcode() != Opcode.RETURN_OBJECT) throw changed();
        // Initial and resumed paths both pass the native success call and its move-result.
        run.addInstruction(success + 2, call("LHiroLiveObservationRetry;", "finish",
                List.of(CONTINUATION), "V", 0));

        var update = body(ctx, "Lq66;", "d", 24, NY, CONTINUATION);
        int transaction = point(update, "Ll66;->f(" + CONTEXT + "Lny;Ls14;Lcu1;)Ljava/lang/Object;");
        int write = transaction - 2;
        if (!ref(update, write).equals("Lp66;->f:Ljava/lang/Object;") ||
                !ref(update, write - 1).equals("Lp66;->e:Ljava/lang/Object;") ||
                update.getInstructions().get(write).getOpcode() != Opcode.IPUT_OBJECT ||
                update.getInstructions().get(transaction).getOpcode() != Opcode.INVOKE_STATIC) throw changed();
        var field = (BuilderInstruction22c) update.getInstructions().get(write);
        var commit = (BuilderInstruction35c) update.getInstructions().get(transaction);
        if (field.getRegisterA() != 0 || field.getRegisterB() != 3 ||
                commit.getRegisterD() != 7 || commit.getRegisterF() != 3) throw changed();
        // v0 is the unwrapped observation result, v7 is this AppWidgetId, v3 is its frame.
        update.addInstruction(write++, call("LHiroWidgetDelivery;", "response",
                List.of(CONTEXT, "Ljava/lang/Object;", NY), "V", 5, 0, 7));
        update.addInstruction(write, call("LHiroLiveObservationRetry;", "observe",
                List.of("Ljava/lang/Object;", NY, CONTINUATION), "V", 0, 7, 3));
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
        // Delegate the stock permission check and record that the original shared lookup actually starts.
        locate.replaceInstruction(index, call("LHiroLiveArea;", "sharedPermitted", List.of(CONTEXT), "Z", 5));
        var allowed = locate.newLabelForIndex(index);
        locate.addInstruction(index++, call("LHiroSharedWidgetLocation;", "needed", List.of(CONTEXT), "Z", 5));
        locate.addInstruction(index++, new BuilderInstruction11x(Opcode.MOVE_RESULT, 1));
        locate.addInstruction(index++, new BuilderInstruction21t(Opcode.IF_NEZ, 1, allowed));
        locate.addInstruction(index, new BuilderInstruction11x(Opcode.RETURN_OBJECT, 2)); // stock Unit

        int nativeCall = point(locate, "Liv9;->a(Lcu1;)Ljava/lang/Object;");
        if (!ref(locate, nativeCall - 1).equals(SHARED_WORKER + "->n:Liv9;")) throw changed();
        locate.replaceInstruction(nativeCall, call("LHiroLiveArea;", "shared",
                List.of("Liv9;", CONTINUATION, CONTEXT), "Ljava/lang/Object;", 4, 0, 1));
        // Before v4 is replaced by its locator, retain the worker's application context in dead v1.
        locate.addInstruction(nativeCall - 1, new BuilderInstruction22c(Opcode.IGET_OBJECT, 1, 4,
                new ImmutableFieldReference(SHARED_WORKER, "g", CONTEXT)));
    }

    private static void catchUpCurrentArea(BytecodePatchContext ctx) {
        var cached = body(ctx, "Lr99;", "m", 8, CONTINUATION);
        int valid = point(cached, "Lb10;->d()Z");
        int cachedReturn = valid + 3;
        if (cached.getInstructions().get(valid + 1).getOpcode() != Opcode.MOVE_RESULT ||
                cached.getInstructions().get(valid + 2).getOpcode() != Opcode.IF_EQZ ||
                cached.getInstructions().get(cachedReturn).getOpcode() != Opcode.RETURN_OBJECT ||
                !ref(cached, cachedReturn + 1).equals("Lr99;->a:Ljava/lang/Object;") ||
                point(cached, "Lkv9;->a(Lcu1;)Ljava/lang/Object;") <= cachedReturn) throw changed();
        cached.addInstruction(cachedReturn++, call("LHiroLiveArea;", "cached", List.of("Lb10;", "Lr99;", CONTINUATION),
                "Ljava/lang/Object;", 7, 6, 0));
        cached.addInstruction(cachedReturn, new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 7));

        int permission = point(cached, "Lyb6;->a(" + CONTEXT + ")Z");
        cached.replaceInstruction(permission, call("LHiroLiveArea;", "freshPermitted",
                List.of(CONTEXT, "Lt0d;"), "Z", 7, 0));

        int fresh = point(cached, "Llyb;->j0(Lx44;)Lb10;");
        if (!ref(cached, fresh - 1).equals("Lx44;")) throw changed();
        cached.replaceInstruction(fresh, call("LHiroLiveArea;", "resolvedFresh", List.of("Lx44;", "Lt0d;"),
                "Lb10;", 6, 0));

        var prepare = body(ctx, "Liv9;", "a", 7, CONTINUATION);
        int geocode = point(prepare, "Ljq6;->l(Ljava/lang/Object;Lyl4;Li12;Lcu1;)Ljava/lang/Object;");
        if (!ref(prepare, geocode - 2).equals("Liv9;->b:Lyl4;") ||
                !ref(prepare, geocode - 1).equals("Liv9;->c:Li12;")) throw changed();
        var allowed = prepare.newLabelForIndex(geocode);
        prepare.addInstruction(geocode++, call("LHiroLiveArea;", "mayGeocode", List.of(CONTINUATION), "Z", 0));
        prepare.addInstruction(geocode++, new BuilderInstruction11x(Opcode.MOVE_RESULT, 2));
        prepare.addInstruction(geocode++, new BuilderInstruction21t(Opcode.IF_NEZ, 2, allowed));
        prepare.addInstruction(geocode++, new BuilderInstruction11n(Opcode.CONST_4, 2, 0));
        prepare.addInstruction(geocode, new BuilderInstruction11x(Opcode.RETURN_OBJECT, 2));

        var initial = body(ctx, "Lkv9;", "a", 7, CONTINUATION);
        int continued = point(initial, "Ljq6;->i(Ljava/lang/Object;Lyl4;Li12;Ljv9;)Ljava/lang/Object;");
        if (!ref(initial, continued-2).equals("Lkv9;->b:Lyl4;") ||
                !ref(initial, continued-1).equals("Lkv9;->c:Li12;")) throw changed();
        var proceed = initial.newLabelForIndex(continued);
        initial.addInstruction(continued++, call("LHiroLiveArea;", "freshGeocode", List.of(CONTINUATION), "Z", 0));
        initial.addInstruction(continued++, new BuilderInstruction11x(Opcode.MOVE_RESULT, 2));
        initial.addInstruction(continued++, new BuilderInstruction21t(Opcode.IF_NEZ, 2, proceed));
        initial.addInstruction(continued++, new BuilderInstruction11n(Opcode.CONST_4, 2, 0));
        initial.addInstruction(continued, new BuilderInstruction11x(Opcode.RETURN_OBJECT, 2));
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

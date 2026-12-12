package app.hiro.berry.patches;

import app.hiro.berry.patches.BerryProfiles.Profile;
import app.morphe.patcher.extensions.InstructionExtensions;
import app.morphe.patcher.patch.BytecodePatch;
import app.morphe.patcher.patch.BytecodePatchContext;
import app.morphe.patcher.patch.PatchKt;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import app.morphe.patcher.util.smali.ExternalLabel;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter;
import com.android.tools.smali.dexlib2.builder.BuilderInstruction;
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.builder.Label;
import com.android.tools.smali.dexlib2.builder.MethodLocation;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.Field;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.formatter.DexFormatter;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.Opcode;
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass;
import app.morphe.patcher.util.proxy.mutableTypes.MutableField;
import com.android.tools.smali.dexlib2.immutable.ImmutableField;
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction;
import com.android.tools.smali.dexlib2.iface.reference.StringReference;
import java.util.Collections;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import kotlin.Unit;

public final class ForegroundTabsPatch {
    public static final String NAME = "プレビュー作成を後回しにして表示中タブを優先";
    public static final String EXTENSION = "extensions/berry_foreground_tabs.mpe";
    private static final String FINISHED = "Lc70;->onPageFinished(Landroid/webkit/WebView;Ljava/lang/String;)V";
    private static final String POST = "Landroid/view/View;->post(Ljava/lang/Runnable;)Z";
    private static final String PREVIEW_POST = "hiroPostAfterPageFinished";
    private static final InstructionExtensions I = InstructionExtensions.INSTANCE;

    private static final BytecodePatch CHECK = PatchKt.bytecodePatch(null, null, false, builder -> {
        builder.compatibleWith(BerryProfiles.TARGET);
        builder.execute(context -> {
            BerryProfiles.require(context.classDefByOrNull(c -> c.getType().startsWith("Lhiro/berry/")) == null,
                "表示中タブ優先は適用済みです。未改造の APK を選んでください");
            checked(context, BerryProfiles.select(context));
            return Unit.INSTANCE;
        });
        return Unit.INSTANCE;
    });

    public static final BytecodePatch PATCH = PatchKt.bytecodePatch(NAME,
        "ページを読み終えるたびに表示中のWebViewをタブ画像用に別描画する処理を止め、記事から戻った直後への割り込みを防ぎます。タブを離れる際はBerry標準の処理がプレビューを更新します。表示中タブの読み込み・操作中は新しい裏タブの初回HTTP(S)読み込みを短時間保留し、選択したタブはすぐに読み込みます。",
        true, builder -> {
            builder.compatibleWith(BerryProfiles.TARGET);
            builder.dependsOn(CHECK);
            builder.extendWith(() -> BerryProfiles.extension(ForegroundTabsPatch.class, EXTENSION));
            builder.execute(context -> { apply(context); return Unit.INSTANCE; });
            return Unit.INSTANCE;
        });

    private ForegroundTabsPatch() {}

    private static Map<String, MutableMethod> checked(BytecodePatchContext context, Profile profile) {
        Map<String, MutableMethod> methods = profile.checked(context, OriginalContracts.METHODS);
        profile.field(context, "Lg60;->l:B");
        profile.field(context, "Lg60;->m:Ltt5;");
        profile.field(context, "Ltt5;->q:Landroid/widget/FrameLayout;");
        profile.field(context, "Lc41;->q:Lcx;");
        pageFinishedPreviewPost(methods.get(FINISHED), profile);
        for (Method existing : context.classDefBy(profile.type("Lg60;")).getMethods())
            BerryProfiles.require(!PREVIEW_POST.equals(existing.getName()), "ページ完了時のプレビュー補正は適用済みです");
        BerryProfiles.require(methods.get("Lg60;->run()V").getImplementation().getRegisterCount() >= 3,
            "プレビュー処理に必要な一時レジスタがありません");
        BerryProfiles.require(methods.get("Lc41;->h(Landroid/os/Bundle;)Z").getImplementation().getRegisterCount() >= 3,
            "復元処理に必要な一時レジスタがありません");
        restoreWebViewLookup(profile, methods.get("Lc41;->h(Landroid/os/Bundle;)Z"), context);
        MutableMethod dispatch = dispatch(context, profile);
        if (dispatch != null) BerryProfiles.require(dispatch.getImplementation() != null
            && (dispatch.getAccessFlags() & 8) == 0, "タッチ転送処理の形式が異なります");
        return methods;
    }

    private static void apply(BytecodePatchContext context) {
        Profile profile = BerryProfiles.select(context);
        Map<String, MutableMethod> methods = checked(context, profile);
        skipFinishedPreview(context, profile, methods.get(FINISHED));
        if ("3.84.37".equals(context.getPackageMetadata().getVersionName())) {
            recoverEmptySession(context);
            boundWebViewWait(context);
            optimizeRequestChecks(context);
            optimizeEmptyRules(context);
        }
        MutableMethod method = methods.get("Lg60;->run()V");
        I.addInstructionsWithLabels(method, 0,
            "move-object/from16 v0, p0\niget-byte v0, v0, " + profile.ref("Lg60;->l:B") + "\n" +
            "if-ltz v0, :original\nconst/4 v1, 0x1\nif-gt v0, v1, :original\n" +
            "move-object/from16 v0, p0\niget-object v0, v0, " + profile.ref("Lg60;->m:Ltt5;") + "\n" +
            "iget-object v0, v0, " + profile.ref("Ltt5;->q:Landroid/widget/FrameLayout;") + "\n" +
            "move-object/from16 v1, p0\ninvoke-static {v0, v1}, Lhiro/berry/PreviewScheduler;->defer(Landroid/view/View;Ljava/lang/Runnable;)Z\n" +
            "move-result v0\nif-eqz v0, :original\nreturn-void\n",
            new ExternalLabel("original", method.getImplementation().getInstructions().get(0)));
        method = methods.get("Lc41;->S(Ljava/lang/String;)V");
        int load = BerryProfiles.unique(method, "Landroid/webkit/WebView;->loadUrl(Ljava/lang/String;)V");
        I.replaceInstruction(method, load, call(method, load,
            "Lhiro/berry/TabPriority;->load(Landroid/webkit/WebView;Ljava/lang/String;)V", 2));
        hook(methods.get("Lc41;->V()V"), "Landroid/webkit/WebView;->onResume()V", "resumed", true);
        hook(methods.get("Lc41;->t0()V"), "Landroid/webkit/WebView;->onPause()V", "paused", true);
        hook(methods.get("Lc41;->m()V"), "Landroid/webkit/WebView;->stopLoading()V", "stopped", false);
        hook(methods.get("Lc41;->destroy()V"), "Landroid/webkit/WebView;->destroy()V", "destroyed", false);
        method = methods.get("Lc41;->r(Landroid/os/Bundle;)V");
        int save = BerryProfiles.unique(method, "Landroid/webkit/WebView;->saveState(Landroid/os/Bundle;)Landroid/webkit/WebBackForwardList;");
        int position = "3.84.37".equals(context.getPackageMetadata().getVersionName())
            ? commonSavePosition(method, save, profile) : save;
        addBeforeWithIncoming(method, position, call(method, save,
            "Lhiro/berry/TabPriority;->savePending(Landroid/webkit/WebView;Landroid/os/Bundle;)V", 2));
        method = methods.get("Lc41;->h(Landroid/os/Bundle;)Z");
        String restoreWebView = restoreWebViewLookup(profile, method, context);
        String restore = method.getImplementation().getRegisterCount() <= 16
            ? restoreWebView +
              "invoke-static {v0, p1}, Lhiro/berry/TabPriority;->restorePending(Landroid/webkit/WebView;Landroid/os/Bundle;)Z\n"
            : restoreWebView +
              "move-object/from16 v1, p1\ninvoke-static/range {v0 .. v1}, Lhiro/berry/TabPriority;->restorePending(Landroid/webkit/WebView;Landroid/os/Bundle;)Z\n";
        I.addInstructionsWithLabels(method, 0, restore +
            "move-result v0\nif-eqz v0, :original\nconst/4 v0, 0x1\nreturn v0\n",
            new ExternalLabel("original", method.getImplementation().getInstructions().get(0)));
        I.addInstructions(methods.get("Lc70;->onPageStarted(Landroid/webkit/WebView;Ljava/lang/String;Landroid/graphics/Bitmap;)V"), 0,
            "invoke-static/range {p1 .. p1}, Lhiro/berry/TabPriority;->started(Landroid/webkit/WebView;)V");
        I.addInstructions(methods.get(FINISHED), 0,
            "invoke-static/range {p1 .. p2}, Lhiro/berry/TabPriority;->finished(Landroid/webkit/WebView;Ljava/lang/String;)V");
        I.addInstructions(methods.get("Lcx;->onScrollChanged(IIII)V"), 0,
            "invoke-static {}, Lhiro/berry/PreviewScheduler;->scroll()V\n" +
            "invoke-static/range {p0 .. p0}, Lhiro/berry/TabPriority;->scroll(Landroid/webkit/WebView;)V");
        MutableMethod dispatch = dispatch(context, profile);
        if (dispatch != null) {
            I.addInstructions(dispatch, 0,
                "invoke-static/range {p1 .. p1}, Lhiro/berry/PreviewScheduler;->touch(Landroid/view/MotionEvent;)V\n" +
                "invoke-static/range {p0 .. p1}, Lhiro/berry/TabPriority;->touch(Landroid/webkit/WebView;Landroid/view/MotionEvent;)V");
            return;
        }
        dispatch = new MutableMethod(new ImmutableMethod(profile.type("Lcx;"), "dispatchTouchEvent",
            Collections.singletonList(new ImmutableMethodParameter("Landroid/view/MotionEvent;", Collections.emptySet(), null)),
            "Z", 1, Collections.emptySet(), Collections.emptySet(),
            new ImmutableMethodImplementation(3, Collections.emptyList(), Collections.emptyList(), Collections.emptyList())));
        I.addInstructions(dispatch, 0,
            "invoke-static {p1}, Lhiro/berry/PreviewScheduler;->touch(Landroid/view/MotionEvent;)V\n" +
            "invoke-static {p0, p1}, Lhiro/berry/TabPriority;->touch(Landroid/webkit/WebView;Landroid/view/MotionEvent;)V\n" +
            "invoke-super {p0, p1}, Landroid/webkit/WebView;->dispatchTouchEvent(Landroid/view/MotionEvent;)Z\nmove-result v0\nreturn v0");
        context.mutableClassDefBy(profile.type("Lcx;")).getMethods().add(dispatch);
    }

    /**
     * Berry 3.84.37 selects between the Chromium provider and WebView.saveState.
     * At the feature test both paths still share the WebView and the Bundle.
     * Later the provider path reuses the WebView register for the byte limit.
     */
    private static int commonSavePosition(MutableMethod method, int fallback, Profile profile) {
        final String provider = "Lorg/chromium/support_lib_boundary/WebViewProviderBoundaryInterface;"
            + "->saveState(Landroid/os/Bundle;IZ)V";
        int modern = BerryProfiles.unique(method, provider);
        List<BuilderInstruction> ops = method.getImplementation().getInstructions();
        String failure = "Berry 3.84.37のタブ保存で共通のWebViewとBundleを特定できません";
        BerryProfiles.require(modern >= 2 && fallback > modern
            && ops.get(fallback).getOpcode() == Opcode.INVOKE_VIRTUAL
            && ops.get(modern).getOpcode() == Opcode.INVOKE_INTERFACE
            && (method.getAccessFlags() & 8) == 0
            && method.getParameterTypes().size() == 1
            && "Landroid/os/Bundle;".contentEquals(method.getParameterTypes().get(0)), failure);
        FiveRegisterInstruction normal = (FiveRegisterInstruction) ops.get(fallback);
        FiveRegisterInstruction boundary = (FiveRegisterInstruction) ops.get(modern);
        int bundle = method.getImplementation().getRegisterCount() - 1;
        BerryProfiles.require(normal.getRegisterCount() == 2 && normal.getRegisterD() == bundle
            && boundary.getRegisterCount() == 4 && boundary.getRegisterD() == bundle
            && normal.getRegisterC() != bundle, failure);
        for (int i = 1; i < modern; i++) {
            BuilderInstruction branch = ops.get(i);
            if (!(branch instanceof BuilderOffsetInstruction)) continue;
            BerryProfiles.require(branch.getOpcode() == Opcode.IF_EQZ
                && ((BuilderOffsetInstruction) branch).getTarget().getLocation().getIndex() == fallback, failure);
            Instruction read = ops.get(i - 1);
            BerryProfiles.require(read.getOpcode() == Opcode.IGET_OBJECT
                && ((TwoRegisterInstruction) read).getRegisterA() == normal.getRegisterC(), failure);
            FieldReference view = (FieldReference) ((ReferenceInstruction) read).getReference();
            BerryProfiles.require(profile.ref("Lc41;->q:Lcx;").equals(
                view.getDefiningClass() + "->" + view.getName() + ":" + view.getType()), failure);
            return i;
        }
        throw new IllegalStateException(failure);
    }

    /**
     * In this release z56.q handles both saving a tab and restoring it from disk.
     * Only the restore path, after both native restoration and URL lookup failed,
     * can recover an empty tab. Keep the original URL branch, including about:blank.
     */
    private static void recoverEmptySession(BytecodePatchContext context) {
        final String failure = "Berry 3.84.37のタブ復元失敗時の分岐を確認できません";
        final DexFormatter fmt = DexFormatter.INSTANCE;
        MutableMethod restore = null;
        for (MutableMethod candidate : context.mutableClassDefBy("Lz56;").getMethods()) {
            if (!"Lz56;->q(Ljava/lang/Object;)Ljava/lang/Object;".equals(fmt.getMethodDescriptor(candidate))) continue;
            BerryProfiles.require(restore == null, failure);
            restore = candidate;
        }
        BerryProfiles.require(restore != null && (restore.getAccessFlags() & 8) == 0
            && restore.getImplementation() != null && restore.getImplementation().getRegisterCount() == 5, failure);
        List<BuilderInstruction> ops = restore.getImplementation().getInstructions();
        BerryProfiles.require(ops.size() >= 21
            && BerryProfiles.unique(restore, "Ll46;->W(Landroid/os/Bundle;)Z") == 13
            && BerryProfiles.unique(restore, "Ll46;->K(Ljava/lang/String;)V") == 19
            && ops.get(13).getOpcode() == Opcode.INVOKE_VIRTUAL
            && ops.get(19).getOpcode() == Opcode.INVOKE_VIRTUAL
            && ops.get(14).getOpcode() == Opcode.MOVE_RESULT
            && ((OneRegisterInstruction) ops.get(14)).getRegisterA() == 4
            && ops.get(20).getOpcode() == Opcode.RETURN_OBJECT
            && ((OneRegisterInstruction) ops.get(20)).getRegisterA() == 2, failure);
        FiveRegisterInstruction state = (FiveRegisterInstruction) ops.get(13);
        FiveRegisterInstruction load = (FiveRegisterInstruction) ops.get(19);
        BerryProfiles.require(state.getRegisterCount() == 2 && state.getRegisterC() == 3 && state.getRegisterD() == 1
            && load.getRegisterCount() == 2 && load.getRegisterC() == 3 && load.getRegisterD() == 4, failure);
        for (int i = 12; i <= 18; i += 3) {
            BuilderInstruction branch = ops.get(i);
            BerryProfiles.require(branch.getOpcode() == (i == 15 ? Opcode.IF_NEZ : Opcode.IF_EQZ)
                && ((OneRegisterInstruction) branch).getRegisterA() == (i == 12 ? 1 : 4)
                && ((BuilderOffsetInstruction) branch).getTarget().getLocation().getIndex() == (i == 12 ? 16 : 20), failure);
        }
        for (int i = 16; i <= 17; i++) {
            Instruction read = ops.get(i);
            BerryProfiles.require(read.getOpcode() == Opcode.IGET_OBJECT
                && ((TwoRegisterInstruction) read).getRegisterA() == 4
                && ((TwoRegisterInstruction) read).getRegisterB() == (i == 16 ? 3 : 4)
                && (i == 16 ? "Ll46;->o:Le36;" : "Le36;->q:Ljava/lang/String;").equals(
                    fmt.getFieldDescriptor((FieldReference) ((ReferenceInstruction) read).getReference())), failure);
        }
        String[] required = {"Ll46;->J:Ljava/lang/String;", "Ll46;->Y:Z", "Ll46;->p:Lm71;", "Lm71;->w:Z", "Lm71;->s:Lty;"};
        for (String field : required) {
            boolean found = false;
            for (Field f : context.classDefBy(field.substring(0, field.indexOf("->"))).getFields()) {
                if (field.equals(fmt.getFieldDescriptor(f)) && (f.getAccessFlags() & 9) == 1
                    && (!"Ll46;->Y:Z".equals(field) || (f.getAccessFlags() & 16) == 0)) found = true;
            }
            BerryProfiles.require(found, failure);
        }
        boolean foundLoad = false;
        for (Method m : context.classDefBy("Lm71;").getMethods())
            if ("Lm71;->k(Ljava/lang/String;)V".equals(fmt.getMethodDescriptor(m))
                && (m.getAccessFlags() & 9) == 1) foundLoad = true;
        BerryProfiles.require(foundLoad, failure);
        // v0 and v1 are dead on this path. v2 is Kotlin Unit and v3 is the tab.
        I.addInstructionsWithLabels(restore, 18,
            "if-nez v4, :original\n" +
            "iget-object v0, v3, Ll46;->J:Ljava/lang/String;\nif-nez v0, :done\n" +
            "iget-object v0, v3, Ll46;->p:Lm71;\n" +
            "iget-boolean v1, v0, Lm71;->w:Z\nif-nez v1, :done\n" +
            "iget-object v1, v0, Lm71;->s:Lty;\n" +
            "invoke-static {v1}, Lhiro/berry/TabPriority;->canRecoverEmpty(Landroid/webkit/WebView;)Z\n" +
            "move-result v1\nif-eqz v1, :done\n" +
            "const/4 v1, 0x1\niput-boolean v1, v3, Ll46;->Y:Z\n" +
            "const-string v1, \"internal://start-page\"\n" +
            "invoke-virtual {v0, v1}, Lm71;->k(Ljava/lang/String;)V\ngoto :done",
            new ExternalLabel("original", ops.get(18)), new ExternalLabel("done", ops.get(20)));
    }

    /**
     * 3.84.37 waits for Chromium before it activates the first tab. Unlike 3.84.27
     * its timeout may be disabled or share a worker with the task it is timing.
     * Bound the two WebView awaits and the join on the dependent worker.
     * If initialization never started, first access the WebView provider.
     * Use the same StateFlow notification
     * as Berry's timeout. Never resume a Kotlin continuation directly.
     */
    private static void boundWebViewWait(BytecodePatchContext context) {
        final String failure = "Berry 3.84.37のWebView初期化待ちを特定できません";
        final DexFormatter fmt = DexFormatter.INSTANCE;
        final String signal = "Lhiro/berry/StartupSignal;";
        final String release = "hiroReleaseWebViewWait";
        final String marker = "hiroWebViewWait";
        final String activity = "Ljp/ejimax/berrybrowser/browser_impl/BrowserActivity;";
        final String flow = "Lh27;->c:Lct5;";
        final String await = "Lr57;->q(Lmd2;Lzl2;Ly01;)Ljava/lang/Object;";
        final String cas = "Lct5;->l(Ljava/lang/Object;Ljava/lang/Object;)Z";
        MutableClass owner = context.mutableClassDefBy("Lw90;");
        BerryProfiles.require(!owner.getInterfaces().contains(signal), failure);
        MutableMethod method = null;
        for (MutableMethod m : owner.getMethods()) {
            BerryProfiles.require(!release.equals(m.getName()), failure);
            if ("Lw90;->q(Ljava/lang/Object;)Ljava/lang/Object;".equals(fmt.getMethodDescriptor(m))) method = m;
        }
        for (Field f : owner.getFields()) BerryProfiles.require(!marker.equals(f.getName()), failure);
        BerryProfiles.require(method != null && (method.getAccessFlags() & 8) == 0
            && method.getImplementation() != null && method.getImplementation().getRegisterCount() == 21, failure);
        for (String field : new String[] {"Lw90;->w:" + activity, "Lw90;->v:B", flow,
                "Lg27;->o:Lg27;", "Lg27;->p:Lg27;", "Lg27;->q:Lg27;", "Lg27;->r:Lg27;"}) {
            boolean found = false;
            boolean local = field.startsWith("Lw90;");
            for (Field f : context.classDefBy(field.substring(0, field.indexOf("->"))).getFields())
                if (field.equals(fmt.getFieldDescriptor(f)) && (f.getAccessFlags() & 9) == (local ? 1 : 9)) found = true;
            BerryProfiles.require(found, failure);
        }
        boolean publicCas = false, publicRead = false;
        for (Method m : context.classDefBy("Lct5;").getMethods()) {
            if ((m.getAccessFlags() & 0x50f) != 1 || m.getImplementation() == null) continue;
            if (cas.equals(fmt.getMethodDescriptor(m))) publicCas = true;
            if ("Lct5;->j()Ljava/lang/Object;".equals(fmt.getMethodDescriptor(m))) publicRead = true;
        }
        BerryProfiles.require(publicCas && publicRead, failure);
        // Verify the four enum names and their ordinals, not only obfuscated field names.
        String[] states = {"NOT_LOADED", "LOADING_BY_STARTUP", "LOADING_BY_ACCESS", "LOADED"};
        boolean enumChecked = false;
        for (MutableMethod m : context.mutableClassDefBy("Lg27;").getMethods()) {
            if (!"<clinit>".equals(m.getName())) continue;
            List<BuilderInstruction> e = m.getImplementation().getInstructions();
            BerryProfiles.require(e.size() >= 20, failure);
            for (int n = 0; n <= 3; n++) {
                Instruction name = e.get(5*n+1), ordinal = e.get(5*n+2), store = e.get(5*n+4);
                BerryProfiles.require(name.getOpcode() == Opcode.CONST_STRING
                    && states[n].equals(((StringReference)((ReferenceInstruction) name).getReference()).getString())
                    && ordinal.getOpcode() == Opcode.CONST_4 && ((NarrowLiteralInstruction) ordinal).getNarrowLiteral() == n
                    && store.getOpcode() == Opcode.SPUT_OBJECT && ("Lg27;->" + "opqr".charAt(n) + ":Lg27;").equals(
                        fmt.getFieldDescriptor((FieldReference) ((ReferenceInstruction) store).getReference())), failure);
            }
            enumChecked = true;
        }
        List<BuilderInstruction> ops = method.getImplementation().getInstructions();
        BerryProfiles.require(enumChecked && ops.size() > 159
            && ops.get(0).getOpcode() == Opcode.MOVE_OBJECT_FROM16
            && ((TwoRegisterInstruction) ops.get(0)).getRegisterA() == 0
            && ((TwoRegisterInstruction) ops.get(0)).getRegisterB() == 19
            && ops.get(93).getOpcode() == Opcode.SGET_OBJECT
            && ((OneRegisterInstruction) ops.get(93)).getRegisterA() == 1
            && flow.equals(fmt.getFieldDescriptor((FieldReference) ((ReferenceInstruction) ops.get(93)).getReference()))
            && ops.get(99).getOpcode() == Opcode.IF_EQ && ops.get(100).getOpcode() == Opcode.IF_NE
            && ((BuilderOffsetInstruction) ops.get(99)).getTarget().getLocation().getIndex() == 123
            && ((BuilderOffsetInstruction) ops.get(100)).getTarget().getLocation().getIndex() == 145, failure);
        for (int i : new int[] {6, 9, 130}) {
            Instruction c = ops.get(i);
            BerryProfiles.require(c.getOpcode() == Opcode.CONST_4 && ((OneRegisterInstruction)c).getRegisterA()
                == (i == 6 ? 10 : i == 9 ? 13 : 9)
                && ((NarrowLiteralInstruction)c).getNarrowLiteral() == (i == 6 ? 2 : i == 9 ? 0 : 3), failure);
        }
        for (int i : new int[] {109, 132}) {
            Instruction save = ops.get(i-1), call = ops.get(i), resume = ops.get(i == 109 ? 35 : 31);
            BerryProfiles.require(save.getOpcode() == Opcode.IPUT_BYTE
                && ((TwoRegisterInstruction) save).getRegisterA() == (i == 109 ? 10 : 9)
                && ((TwoRegisterInstruction) save).getRegisterB() == 0
                && "Lw90;->v:B".equals(fmt.getFieldDescriptor((FieldReference) ((ReferenceInstruction) save).getReference()))
                && call.getOpcode() == Opcode.INVOKE_STATIC
                && await.equals(fmt.getMethodDescriptor((MethodReference) ((ReferenceInstruction) call).getReference()))
                && ((FiveRegisterInstruction) call).getRegisterC() == 1
                && ((FiveRegisterInstruction) call).getRegisterD() == 2
                && ((FiveRegisterInstruction) call).getRegisterE() == 0
                && resume.getOpcode() == Opcode.GOTO_16
                && ((BuilderOffsetInstruction) resume).getTarget().getLocation().getIndex() == i+4
                && ops.get(i+4).getOpcode() == Opcode.INVOKE_STATIC, failure);
        }

        // Label 4 joins t90, which waits even when provider access has never started.
        BerryProfiles.require(ops.get(151).getOpcode() == Opcode.INVOKE_DIRECT
            && ("Lq90;-><init>(" + activity + "Lvb3;Ly01;)V").equals(fmt.getMethodDescriptor(
                (MethodReference) ((ReferenceInstruction) ops.get(151)).getReference()))
            && ops.get(154).getOpcode() == Opcode.CONST_4
            && ((OneRegisterInstruction) ops.get(154)).getRegisterA() == 1
            && ((NarrowLiteralInstruction) ops.get(154)).getNarrowLiteral() == 4
            && ops.get(155).getOpcode() == Opcode.IPUT_BYTE
            && ((TwoRegisterInstruction) ops.get(155)).getRegisterA() == 1
            && ((TwoRegisterInstruction) ops.get(155)).getRegisterB() == 0
            && "Lw90;->v:B".equals(fmt.getFieldDescriptor(
                (FieldReference) ((ReferenceInstruction) ops.get(155)).getReference()))
            && ops.get(156).getOpcode() == Opcode.INVOKE_STATIC
            && ((FiveRegisterInstruction) ops.get(156)).getRegisterE() == 0
            && "Lt21;->P(Ll21;Lzl2;Ly01;)Ljava/lang/Object;".equals(fmt.getMethodDescriptor(
                (MethodReference) ((ReferenceInstruction) ops.get(156)).getReference()))
            && ops.get(27).getOpcode() == Opcode.GOTO_16
            && ((BuilderOffsetInstruction) ops.get(27)).getTarget().getLocation().getIndex() == 159
            && ops.get(159).getOpcode() == Opcode.SGET_OBJECT
            && "Lrc0;->e:Lct5;".equals(fmt.getFieldDescriptor(
                (FieldReference) ((ReferenceInstruction) ops.get(159)).getReference())), failure);

        owner.getInterfaces().add(signal);
        owner.getFields().add(new MutableField(new ImmutableField("Lw90;", marker, "B", 2,
            null, Collections.emptySet(), Collections.emptySet())));
        MutableMethod callback = new MutableMethod(new ImmutableMethod("Lw90;", release,
            Collections.singletonList(new ImmutableMethodParameter("Z", Collections.emptySet(), null)),
            "V", 17, Collections.emptySet(), Collections.emptySet(),
            new ImmutableMethodImplementation(6, Collections.emptyList(), Collections.emptyList(), Collections.emptyList())));
        // v0 holds the exact phase; v1 the expected state; v2 the flow; v3 scratch.
        String live = "iget-byte v3, p0, Lw90;->" + marker + ":B\nif-ne v0, v3, :done\n" +
            "iget-byte v3, p0, Lw90;->v:B\nif-ne v0, v3, :done\n" +
            "iget-object v3, p0, Lw90;->w:" + activity + "\nif-eqz v3, :done\n" +
            "invoke-virtual {v3}, Landroid/app/Activity;->isFinishing()Z\nmove-result v3\nif-nez v3, :done\n" +
            "iget-object v3, p0, Lw90;->w:" + activity + "\n" +
            "invoke-virtual {v3}, Landroid/app/Activity;->isDestroyed()Z\nmove-result v3\nif-nez v3, :done\n";
        I.addInstructions(callback, 0,
            "iget-byte v0, p0, Lw90;->" + marker + ":B\nif-eqz v0, :done\n" + live +
            "const/4 v3, 4\nif-ne v0, v3, :access\nsget-object v1, Lg27;->o:Lg27;\ngoto :check\n" +
            ":access\nconst/4 v3, 2\nif-ne v0, v3, :startup\nsget-object v1, Lg27;->q:Lg27;\ngoto :check\n" +
            ":startup\nconst/4 v3, 3\nif-ne v0, v3, :done\nsget-object v1, Lg27;->p:Lg27;\n" +
            ":check\nsget-object v2, " + flow + "\ninvoke-virtual {v2}, Lct5;->j()Ljava/lang/Object;\n" +
            "move-result-object v3\nif-ne v1, v3, :done\n" +
            // Keep the old timeout behavior only at the full deadline for a provider already starting.
            "if-nez p1, :probe\nconst/4 v3, 4\nif-ne v0, v3, :publish\n" +
            ":probe\ninvoke-static {p0}, Lhiro/berry/TabPriority;->prepareWebView(" + signal + ")Z\n" +
            "move-result v3\nif-eqz v3, :done\n" + live +
            ":publish\nsget-object v3, Lg27;->r:Lg27;\n" +
            "invoke-virtual {v2, v1, v3}, " + cas + "\n:done\nreturn-void");
        owner.getMethods().add(callback);
        for (int i : new int[] {156, 132, 109}) {
            // Both immediate completion and coroutine resumption disarm the pending probe.
            addBeforeWithIncoming(method, i == 156 ? 159 : i+4, "iput-byte v13, v0, Lw90;->" + marker + ":B");
            String phase = i == 109 ? "v10" : i == 132 ? "v9" : "v1";
            I.addInstructions(method, i, "iput-byte " + phase + ", v0, Lw90;->" + marker + ":B\n"
                + "invoke-static {v0, " + phase + "}, Lhiro/berry/TabPriority;->watchWebViewWait(" + signal + "I)V");
        }
    }

    // Only patch the verified Berry 3.84.37 operand layout, including branch offsets.
    private static String requestPrefix(MutableMethod method, int count) {
        StringBuilder out = new StringBuilder();
        List<BuilderInstruction> ops = method.getImplementation().getInstructions();
        if (ops.size() < count) return "";
        for (int n=0; n<count; n++) {
            Instruction op = ops.get(n);
            out.append(op.getOpcode().name()).append(':');
            if (op instanceof OneRegisterInstruction) out.append(((OneRegisterInstruction) op).getRegisterA());
            if (op instanceof TwoRegisterInstruction) out.append(',').append(((TwoRegisterInstruction) op).getRegisterB());
            if (op instanceof com.android.tools.smali.dexlib2.iface.instruction.ThreeRegisterInstruction)
                out.append(',').append(((com.android.tools.smali.dexlib2.iface.instruction.ThreeRegisterInstruction) op).getRegisterC());
            if (op instanceof FiveRegisterInstruction) {
                FiveRegisterInstruction r = (FiveRegisterInstruction) op;
                int[] reg = {r.getRegisterC(), r.getRegisterD(), r.getRegisterE(), r.getRegisterF(), r.getRegisterG()};
                for (int i=0; i<r.getRegisterCount(); i++) out.append(',').append(reg[i]);
            }
            if (op instanceof ReferenceInstruction)
                out.append('@').append(DexFormatter.INSTANCE.getReference(((ReferenceInstruction) op).getReference()));
            if (op instanceof NarrowLiteralInstruction) out.append('#').append(((NarrowLiteralInstruction) op).getNarrowLiteral());
            if (op instanceof BuilderOffsetInstruction) out.append('>').append(((BuilderOffsetInstruction) op).getTarget().getLocation().getIndex());
            out.append('\n');
        }
        try {
            byte[] bytes = out.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            return new java.math.BigInteger(1, java.security.MessageDigest.getInstance("SHA-256").digest(bytes)).toString(16);
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    /** Keep the original validators, duplicate handling and all content decisions. */
    private static void optimizeRequestChecks(BytecodePatchContext context) {
        String failure = "Berry 3.84.37のリクエスト解析処理が検証済みの構造と異なります";
        MutableMethod request = null, policy = null;
        for (MutableMethod method : context.mutableClassDefBy("Ltb;").getMethods()) {
            String id = DexFormatter.INSTANCE.getMethodDescriptor(method);
            if (id.equals("Ltb;->b(Lya;)Landroid/webkit/WebResourceResponse;")) request = method;
            if (id.equals("Ltb;->h(Ljava/lang/String;)Z")) policy = method;
        }
        BerryProfiles.require(request != null && request.getImplementation() != null &&
            request.getImplementation().getRegisterCount() == 43 &&
            "f57c2e010d41e00b69c061983c37f5825ea7192d7e83ea47c00552abb5404317".equals(requestPrefix(request,86)) &&
            policy != null && policy.getImplementation() != null && policy.getImplementation().getRegisterCount() == 9 &&
            "20b40d4105db152efa3770865c4f7892f762e46ed6ac927555a4f7a987f09eba".equals(requestPrefix(policy,58)), failure);
        boolean catchesInvalidHeader = false;
        for (com.android.tools.smali.dexlib2.iface.TryBlock<?> block : request.getImplementation().getTryBlocks()) {
            if (block.getStartCodeAddress() == 47 && block.getCodeUnitCount() == 20) {
                for (com.android.tools.smali.dexlib2.iface.ExceptionHandler handler : block.getExceptionHandlers())
                    if (handler.getHandlerCodeAddress() == 68 &&
                        "Ljava/lang/IllegalArgumentException;".equals(handler.getExceptionType())) catchesInvalidHeader = true;
            }
        }
        BerryProfiles.require(catchesInvalidHeader, failure);
        List<BuilderInstruction> ops = request.getImplementation().getInstructions();

        // An absent or wildcard Accept contributes no explicit type. Single values
        // have already been trimmed by Berry. Multi-value headers use its splitter.
        I.addInstructionsWithLabels(request, 49,
            "const-string v6, \"*/*\"\n" +
            "if-eqz v3, :ready\n" +
            "invoke-virtual {v6, v3}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z\n" +
            "move-result v4\nif-nez v4, :ready\n" +
            "const/16 v4, 44\ninvoke-virtual {v3, v4}, Ljava/lang/String;->indexOf(I)I\n" +
            "move-result v4\nif-gez v4, :list\n" +
            "const-string v4, \";q=\"\ninvoke-virtual {v3, v4}, Ljava/lang/String;->indexOf(Ljava/lang/String;)I\n" +
            "move-result v4\nif-gez v4, :ready\n" +
            "sget-object v4, Ljava/util/Locale;->ROOT:Ljava/util/Locale;\n" +
            "invoke-virtual {v3, v4}, Ljava/lang/String;->toLowerCase(Ljava/util/Locale;)Ljava/lang/String;\n" +
            "move-result-object v4\ninvoke-virtual {v2, v4}, Lwy3;->b(Ljava/lang/Object;)V\ngoto/16 :ready",
            new ExternalLabel("list",ops.get(49)), new ExternalLabel("ready",ops.get(84)));

        // Only Accept was used from the temporary header collection. Keep the last
        // validated occurrence in v2, retaining the original handler for invalid input.
        I.removeInstructions(request,39,8);
        I.replaceInstruction(request,38,"invoke-direct {v2}, Lwy3;-><init>()V");
        I.replaceInstruction(request,37,"new-instance v2, Lwy3;");
        I.replaceInstruction(request,35,"move-object v3, v2");
        I.replaceInstruction(request,30,"move-object v2, v4");
        I.replaceInstruction(request,25,"nop");
        ops = request.getImplementation().getInstructions();
        I.addInstructionsWithLabels(request,23,
            "if-eqz v6, :validate\nif-eqz v4, :validate\n" +
            "invoke-virtual {v7, v6}, Ljava/lang/String;->equalsIgnoreCase(Ljava/lang/String;)Z\n" +
            "move-result v8\nif-eqz v8, :next",
            new ExternalLabel("validate",ops.get(23)), new ExternalLabel("next",ops.get(11)));
        I.replaceInstruction(request,5,"nop");
        I.replaceInstruction(request,4,"const-string v7, \"Accept\"");
        I.replaceInstruction(request,3,"const/4 v2, 0");

        // Skip the domain substring only for Berry's two canonical empty lists.
        // Continue at the original URL policy cache and regular rule evaluation.
        ops = policy.getImplementation().getInstructions();
        I.addInstructionsWithLabels(policy,3,
            "sget-object v3, Lmw1;->o:Lmw1;\n" +
            "iget-object v2, v7, Ltb;->x:Ljava/util/List;\nif-ne v2, v3, :original\n" +
            "iget-object v2, v7, Ltb;->w:Ljava/util/List;\nif-ne v2, v3, :original\n" +
            "const/4 v3, 1\ngoto/16 :rules",
            new ExternalLabel("original",ops.get(3)), new ExternalLabel("rules",ops.get(56)));
    }

    /** Reuse the empty rule sequence already used by Berry when URL matching is off.
     * Re-read the active list for every lookup. No decisions or URLs are cached. */
    private static void optimizeEmptyRules(BytecodePatchContext context) {
        String failure = "Berry 3.84.37のURLルール判定が検証済みの構造と異なります";
        String[] owners = { "Ljo6;", "Ljo6;", "Lhp6;", "Lq04;" };
        String[] methods = { "isEmpty()Z", "iterator()Ljava/util/Iterator;", "a(Ll46;Ljava/lang/String;)V",
            "a(Ll46;Ljava/lang/String;Lzk3;)Z" };
        int[] sizes = {4,4,39,850}, registers = {1,1,7,32};
        String[] expected = {
            "26ff22e625be1ba6d4c117d44c85b57c15cfc2fceec9b5c4e75b58986d288f97",
            "56c7f9f55d625ce699e758a8ab94fdbdc2ecbfbc5cee8a2836e18ecf2309d8bc",
            "fdf3486362f63755b8c707720ff282a840221bb13f102f1a07deebec322570c2",
            "407f8d16b59fc45730d19e0f99e70376c554f0394fb3ce3a829d5f9dba3aa064"
        };
        MutableMethod[] found = new MutableMethod[4];
        for (int i=0; i<owners.length; i++) {
            for (MutableMethod m : context.mutableClassDefBy(owners[i]).getMethods()) {
                if (methods[i].equals(DexFormatter.INSTANCE.getShortMethodDescriptor(m))) found[i]=m;
            }
            MutableMethod m=found[i];
            BerryProfiles.require(m != null && m.getImplementation()!=null &&
                m.getImplementation().getRegisterCount()==registers[i] &&
                expected[i].equals(requestPrefix(m,sizes[i])), failure);
        }
        // Method, construction site, list register, temporary register, native empty path.
        int[][] checks = {{2,23,4,1,37},{3,430,14,3,443},{3,276,14,2,291},{3,47,3,5,61}};
        for (int[] check : checks) {
            MutableMethod m = found[check[0]];
            List<BuilderInstruction> ops = m.getImplementation().getInstructions();
            I.addInstructionsWithLabels(m, check[1],
                "invoke-virtual {v"+check[2]+"}, Ljo6;->isEmpty()Z\n" +
                "move-result v"+check[3]+"\nif-nez v"+check[3]+", :empty",
                new ExternalLabel("empty", ops.get(check[4])));
        }
        optimizeNavigation(context, found[3]);
    }

    /** The positions below include the three guards just inserted in q04. */
    private static void optimizeNavigation(BytecodePatchContext context, MutableMethod router) {
        String failure = "Berry 3.84.37のリンク処理が検証済みの構造と異なります";
        List<BuilderInstruction> ops = router.getImplementation().getInstructions();
        BuilderInstruction original = ops.get(472);
        BerryProfiles.require(((BuilderOffsetInstruction)ops.get(457)).getTarget().getLocation() == original.getLocation()
            && ops.get(857).getOpcode() == Opcode.CONST_16 && ops.get(858).getOpcode() == Opcode.RETURN, failure);
        List<Label> incoming = new ArrayList<>(original.getLocation().getLabels());
        // All user-defined URL actions and rewrites have already been evaluated. v5 and
        // v15 represent the same URL. Keep the subscription endpoint on the full path.
        I.addInstructionsWithLabels(router,472,
            "const/4 v6, 1\n" +
            "const-string v3, \"https://\"\n" +
            "invoke-static {v5, v3, v6}, Lvu5;->W0(Ljava/lang/String;Ljava/lang/String;Z)Z\n" +
            "move-result v3\nif-nez v3, :web\n" +
            "const-string v3, \"http://\"\n" +
            "invoke-static {v5, v3, v6}, Lvu5;->W0(Ljava/lang/String;Ljava/lang/String;Z)Z\n" +
            "move-result v3\nif-eqz v3, :full\n" +
            ":web\ninvoke-virtual {v15}, Landroid/net/Uri;->getHost()Ljava/lang/String;\n" +
            "move-result-object v3\nconst-string v8, \"subscribe.adblockplus.org\"\n" +
            "invoke-static {v3, v8}, Lb83;->d(Ljava/lang/Object;Ljava/lang/Object;)Z\n" +
            "move-result v3\nif-eqz v3, :browser",
            new ExternalLabel("full", original),new ExternalLabel("browser", ops.get(857)));
        MethodLocation start = router.getImplementation().getInstructions().get(472).getLocation();
        original.getLocation().getLabels().removeAll(incoming);
        start.getLabels().addAll(incoming);

        // Berry excludes generic HTTP browsers when choosing an app. Query the same
        // filter directly. No changes to OS query flags, authority checks or ranking.
        ops = router.getImplementation().getInstructions();
        BuilderInstruction next = ops.get(211);
        I.removeInstructions(router,191,18);
        I.addInstructionsWithLabels(router,191,
            "const-string v6, \"http\"\n" +
            "invoke-virtual {v3, v6}, Landroid/content/IntentFilter;->hasDataScheme(Ljava/lang/String;)Z\n" +
            "move-result v6\nif-nez v6, :next\n" +
            "const-string v6, \"https\"\n" +
            "invoke-virtual {v3, v6}, Landroid/content/IntentFilter;->hasDataScheme(Ljava/lang/String;)Z\n" +
            "move-result v6\nif-nez v6, :next", new ExternalLabel("next", next));

        // Check the supplied scheme before allocating its hierarchical or opaque prefix.
        // Matching inputs still pass Berry's delimiter, Uri type and exact scheme tests.
        String[] names = {"x", "y"};
        String[] hashes = {
            "ea22a243e0de6c30f02f14883d4ce6258fa51112fbefec9d5a08214e827adce0",
            "835b364304eabfafa8f60983c3e2c4c535443e6d9b3edb277c20a51ba4c40d14"
        };
        for (int j=0; j<names.length; j++) {
            MutableMethod match = null;
            for (MutableMethod m : context.mutableClassDefBy("Lw60;").getMethods())
                if ((names[j]+"(Ljava/lang/String;Ljava/lang/String;)Z").equals(DexFormatter.INSTANCE.getShortMethodDescriptor(m))) match=m;
            BerryProfiles.require(match != null && match.getImplementation()!=null &&
                match.getImplementation().getRegisterCount()==4 && hashes[j].equals(requestPrefix(match,23)), failure);
            I.addInstructionsWithLabels(match,4,
                "const/4 v1, 1\n" +
                "invoke-static {v2, v3, v1}, Lvu5;->W0(Ljava/lang/String;Ljava/lang/String;Z)Z\n" +
                "move-result v0\nif-eqz v0, :miss", new ExternalLabel("miss",match.getImplementation().getInstructions().get(21)));
        }
    }

    /** Match the post of the constructed runnable, not the other delayed UI work in this callback. */
    private static int pageFinishedPreviewPost(MutableMethod finished, Profile profile) {
        List<BuilderInstruction> ins = finished.getImplementation().getInstructions();
        int result = -1;
        for (int i = 1; i + 1 < ins.size(); i++) {
            Instruction post = ins.get(i), init = ins.get(i - 1);
            if (!(post instanceof FiveRegisterInstruction) || post.getOpcode() != Opcode.INVOKE_VIRTUAL
                    || !(init instanceof FiveRegisterInstruction) || init.getOpcode() != Opcode.INVOKE_DIRECT)
                continue;
            MethodReference callee = (MethodReference) ((ReferenceInstruction) post).getReference();
            MethodReference constructor = (MethodReference) ((ReferenceInstruction) init).getReference();
            if (!POST.equals(com.android.tools.smali.dexlib2.formatter.DexFormatter.INSTANCE.getMethodDescriptor(callee))
                    || !profile.type("Lg60;").equals(constructor.getDefiningClass())
                    || !"<init>".equals(constructor.getName())
                    || ((FiveRegisterInstruction) post).getRegisterD() != ((FiveRegisterInstruction) init).getRegisterC())
                continue;
            BerryProfiles.require(result == -1 && !ins.get(i + 1).getOpcode().name.startsWith("move-result"),
                "ページ完了時のプレビュー予約が一意でないか、予約結果が利用されています");
            result = i;
        }
        BerryProfiles.require(result >= 0, "ページ完了時のプレビュー予約を確認できませんでした");
        return result;
    }

    private static void skipFinishedPreview(BytecodePatchContext context, Profile profile, MutableMethod finished) {
        int position = pageFinishedPreviewPost(finished, profile);
        String preview = profile.type("Lg60;");
        String args = "(Landroid/view/View;Ljava/lang/Runnable;)V";
        MutableMethod bridge = new MutableMethod(new ImmutableMethod(preview, PREVIEW_POST, java.util.Arrays.asList(
            new ImmutableMethodParameter("Landroid/view/View;", Collections.emptySet(), null),
            new ImmutableMethodParameter("Ljava/lang/Runnable;", Collections.emptySet(), null)),
            "V", 0x9, Collections.emptySet(), Collections.emptySet(),
            new ImmutableMethodImplementation(4, Collections.emptyList(), Collections.emptyList(), Collections.emptyList())));
        // The runnable class is shared with unrelated Activity actions. Only the two
        // verified bitmap switch cases can be discarded. Keep Berry's dirty flag
        // set so detaching the tab still takes its regular up-to-date preview.
        I.addInstructions(bridge, 0, "instance-of v0, p1, " + preview + "\nif-eqz v0, :post\n"
            + "move-object v0, p1\ncheck-cast v0, " + preview + "\niget-byte v0, v0, "
            + profile.ref("Lg60;->l:B") + "\nif-ltz v0, :post\nconst/4 v1, 0x1\nif-gt v0, v1, :post\nreturn-void\n"
            + ":post\ninvoke-virtual {p0, p1}, " + POST + "\nreturn-void");
        context.mutableClassDefBy(preview).getMethods().add(bridge);
        I.replaceInstruction(finished, position, call(finished, position, preview + "->" + PREVIEW_POST + args, 2));
    }

    /** 3.84.21 moved restoreState from the WebView controller into its owning
     * tab. Resolve the receiver through that proven field chain; older APKs
     * keep the direct controller receiver and identical injected instructions. */
    private static String restoreWebViewLookup(Profile profile, MutableMethod method, BytecodePatchContext context) {
        boolean tabReceiver = method.getDefiningClass().equals(profile.type("Ltt5;"));
        BerryProfiles.require(tabReceiver || method.getDefiningClass().equals(profile.type("Lc41;")),
            "復元処理の所有クラスが想定と異なります");
        if (tabReceiver) profile.field(context, "Ltt5;->hiroController:Lc41;");
        String first = method.getImplementation().getRegisterCount() <= 16 ? "p0" : "v0";
        String code = "p0".equals(first) ? "" : "move-object/from16 v0, p0\n";
        if (tabReceiver) {
            code += "iget-object v0, " + first + ", " + profile.ref("Ltt5;->hiroController:Lc41;") + "\n";
            first = "v0";
        }
        return code + "iget-object v0, " + first + ", " + profile.ref("Lc41;->q:Lcx;") + "\n";
    }

    private static void hook(MutableMethod method, String anchor, String helper, boolean after) {
        int position = BerryProfiles.unique(method, anchor);
        String code = call(method, position, "Lhiro/berry/TabPriority;->" + helper + "(Landroid/webkit/WebView;)V", 1);
        if (after) I.addInstructions(method, position + 1, code);
        else addBeforeWithIncoming(method, position, code);
    }

    /** Branches that originally entered an Android call must enter its before
     * hook too. This matters for the ordinary saveState fallback in 3.84.21. */
    private static void addBeforeWithIncoming(MutableMethod method, int position, String code) {
        BuilderInstruction original = method.getImplementation().getInstructions().get(position);
        List<Label> incoming = new ArrayList<>(original.getLocation().getLabels());
        I.addInstructions(method, position, code);
        MethodLocation inserted = method.getImplementation().getInstructions().get(position).getLocation();
        original.getLocation().getLabels().removeAll(incoming);
        inserted.getLabels().addAll(incoming);
    }

    private static MutableMethod dispatch(BytecodePatchContext context, Profile profile) {
        MutableMethod found = null;
        for (MutableMethod method : context.mutableClassDefBy(profile.type("Lcx;")).getMethods()) {
            if (!"dispatchTouchEvent".equals(method.getName()) || !"Z".equals(method.getReturnType())
                || method.getParameterTypes().size() != 1
                || !"Landroid/view/MotionEvent;".contentEquals(method.getParameterTypes().get(0))) continue;
            BerryProfiles.require(found == null, "タッチ転送処理が重複しています");
            found = method;
        }
        return found;
    }

    private static String call(MutableMethod method, int position, String target, int count) {
        Instruction instruction = method.getImplementation().getInstructions().get(position);
        int[] registers;
        if (instruction instanceof RegisterRangeInstruction) {
            RegisterRangeInstruction range = (RegisterRangeInstruction) instruction;
            BerryProfiles.require(range.getRegisterCount() == count, "呼び出し引数数が異なります");
            return "invoke-static/range {v" + range.getStartRegister() + " .. v" +
                (range.getStartRegister() + count - 1) + "}, " + target;
        }
        BerryProfiles.require(instruction instanceof FiveRegisterInstruction, "呼び出し形式が異なります");
        FiveRegisterInstruction invoke = (FiveRegisterInstruction) instruction;
        BerryProfiles.require(invoke.getRegisterCount() == count, "呼び出し引数数が異なります");
        registers = new int[] {invoke.getRegisterC(), invoke.getRegisterD(), invoke.getRegisterE(),
            invoke.getRegisterF(), invoke.getRegisterG()};
        StringBuilder code = new StringBuilder("invoke-static {");
        for (int i = 0; i < count; i++) {
            if (i != 0) code.append(", ");
            code.append('v').append(registers[i]);
        }
        return code.append("}, ").append(target).toString();
    }
}

package app.hiro.berry.links.patches;

import app.hiro.berry.patches.LinkShape;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.HashSet;
import java.util.Set;
import app.morphe.patcher.extensions.InstructionExtensions;
import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import app.morphe.patcher.util.smali.ExternalLabel;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.builder.BuilderInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import kotlin.Unit;

public final class InstagramPostLinkPatch {
    private static final String EXTENSION = "extensions/berry_instagram_post_links.mpe";
    private static final String RUNTIME = "Lapp/hiro/berry/links/InstagramPostLinks;->";
    private static final String CALLBACK = "shouldOverrideUrlLoading(Landroid/webkit/WebView;Landroid/webkit/WebResourceRequest;)Z";
    private static final String FINISH = "onPageFinished(Landroid/webkit/WebView;Ljava/lang/String;)V";
    private static final String URL_LOADER = "Landroid/webkit/WebView;->loadUrl(Ljava/lang/String;)V";
    private static final String PRIORITY_LOADER = "Lhiro/berry/TabPriority;->load(Landroid/webkit/WebView;Ljava/lang/String;)V";
    private static final String CLIENT_SETTER = "Landroid/webkit/WebView;->setWebViewClient(Landroid/webkit/WebViewClient;)V";
    // These contracts keep registers, numerical operands, Android calls, catch blocks and all branch destinations.
    private static final String EARLY_CALLBACK = "67f6914805f25960dfa74334b4beab712e6468600d8cd1e2974430376c4b19ba";
    private static final String LATE_CALLBACK = "ea898899f02694053c83e37c9dbef352d1a11735bd5750f05c8080e8d894d45b";
    private static final String CALLBACK_38427 = "e4efcfe442f85f59a4825c25e134f876ffa92d867c79d3ef9de36be507946730";
    private static final String DISPATCH_SHAPE = "f3b77d8db4330b9c7ed4f99ca6eaee5731615b841e7624d257acb5893384e1c6";

    private static final Compatibility TARGET = new Compatibility("jp.ejimax.berrybrowser", "Berry Browser",
            "Berry Browser", null, "#6750A4", null, Arrays.asList(
            new AppTarget("3.84.37", Collections.emptyMap(), false, Integer.valueOf(32), null),
            new AppTarget("3.84.27", Collections.emptyMap(), false, null, null),
            new AppTarget("3.84.26", Collections.emptyMap(), false, null, null),
            new AppTarget("3.84.22", Collections.emptyMap(), false, null, null),
            new AppTarget("3.84.21", Collections.emptyMap(), false, null, null),
            new AppTarget("3.84.12", Collections.emptyMap(), false, null, null)), FormFactor.MOBILE);

    public static final BytecodePatch PATCH = PatchKt.bytecodePatch("Instagramの投稿リンクをアプリで開く",
            "AndroidでInstagramに許可したプロフィール・投稿・リールを、Googleの共有リンクや画像検索の共有リンクからもアプリで開きます。", true, builder -> {
                builder.compatibleWith(TARGET);
                builder.extendWith(() -> {
                    InputStream stream = InstagramPostLinkPatch.class.getClassLoader().getResourceAsStream(EXTENSION);
                    if (stream == null) throw new IllegalStateException("Instagramリンクの実行部品がありません");
                    return stream;
                });
                builder.finalize(context -> {
                    patchLinks(context);
                    return Unit.INSTANCE;
                });
                return Unit.INSTANCE;
            });

    private static void patchLinks(BytecodePatchContext context) {
        List<Method> callbacks = new ArrayList<>();
        for (ClassDef cls : context.classDefByStrings("about:blank#blocked", app.morphe.patcher.StringComparisonType.EQUALS)) {
            if ("Landroid/webkit/WebViewClient;".equals(cls.getSuperclass())) {
                for (Method method : cls.getVirtualMethods()) {
                    if (method.toString().equals(cls.getType() + "->" + CALLBACK) && method.getImplementation() != null) {
                        String shape = LinkShape.hash(method);
                        if (EARLY_CALLBACK.equals(shape) || LATE_CALLBACK.equals(shape) || CALLBACK_38427.equals(shape)) callbacks.add(method);
                    }
                }
            }
        }
        Method original = single(callbacks, "WebViewリンク判定", context);
        boolean older = EARLY_CALLBACK.equals(LinkShape.hash(original));
        String client = original.getDefiningClass();
        MutableMethod callback = mutable(context, original);
        MutableMethod finish = method(context, client, FINISH);

        List<BuilderInstruction> originalOps = callback.getImplementation().getInstructions();
        MethodReference policy = (MethodReference) ((ReferenceInstruction) originalOps.get(older ? 117 : 110)).getReference();
        // The policy's first parameter is the tab. Its constructor receives the
        // controller that owns both the URL loader and the WebViewClient setter.
        ClassDef tab = context.classDefBy(policy.getParameterTypes().get(0).toString());
        Set<String> visited = new HashSet<>();
        List<Method> loaders = new ArrayList<>();
        for (Method constructor : tab.getDirectMethods()) {
            if (!constructor.getName().equals("<init>")) continue;
            for (CharSequence parameter : constructor.getParameterTypes()) {
                if (!visited.add(parameter.toString())) continue;
                ClassDef candidate = context.classDefByOrNull(parameter.toString());
                if (candidate != null) collectLoaders(candidate, loaders);
            }
        }
        MutableMethod load = mutable(context, single(loaders, "WebView URL読み込み", context));
        ClassDef ruleOwner = context.classDefBy(policy.getDefiningClass());
        List<Method> choices = new ArrayList<>();
        List<String> fields = new ArrayList<>();
        for (com.android.tools.smali.dexlib2.iface.Field field : ruleOwner.getInstanceFields()) {
            ClassDef type = context.classDefByOrNull(field.getType());
            if (type == null) continue;
            for (Method candidate : type.getVirtualMethods()) {
                if (!candidate.toString().endsWith("(Landroid/content/Intent;Ljava/lang/String;Z)Z") ||
                        candidate.getImplementation() == null || !DISPATCH_SHAPE.equals(LinkShape.hash(candidate))) continue;
                choices.add(candidate);
                fields.add(field.toString());
            }
        }
        MutableMethod dispatch = mutable(context, single(choices, "外部アプリ起動", context));
        String dispatchField = fields.get(0);

        InstructionExtensions edit = InstructionExtensions.INSTANCE;
        edit.addInstructions(load, 1, "invoke-static {v0, v1}, " + RUNTIME + "browserLoad(Landroid/webkit/WebView;Ljava/lang/String;)V");
        edit.addInstructions(finish, 0, "invoke-static/range {p1 .. p2}, " + RUNTIME + "pageFinished(Landroid/webkit/WebView;Ljava/lang/String;)V");
        List<BuilderInstruction> ops = callback.getImplementation().getInstructions();
        String selected = RUNTIME + "selectedIntent(Landroid/app/Activity;Landroid/webkit/WebResourceRequest;Z)Landroid/content/Intent;";

        if (older) {
            // 3.84.12's IF_EQZ jumps directly to the web fallback. Inserting at
            // that target would miss that incoming edge. Intercept the result
            // before IF_EQZ and preserve v10 for the original decision.
            edit.addInstructionsWithLabels(callback, 119,
                    "if-nez v10, :native\n"
                    + "invoke-static {v8, v7, v5}, " + selected + "\n"
                    + "move-result-object v7\nif-eqz v7, :native\n"
                    + "iget-object v1, v1, " + dispatchField + "\nconst-string v5, \"instagram_post_link\"\n"
                    + "invoke-virtual {v1, v7, v5, v0}, " + dispatch.toString() + "\n"
                    + "move-result v5\nif-eqz v5, :native\nreturn v6",
                    new ExternalLabel("native", ops.get(119)));
        } else {
            // The 3.84.27 compiler shifted the policy result and false constant up one register.
            // Both callback shapes fall through only after Berry declines the URL.
            boolean shifted = CALLBACK_38427.equals(LinkShape.hash(original));
            String scratch = shifted ? "v9" : "v8";
            String falseRegister = shifted ? "v11" : "v10";
            edit.addInstructionsWithLabels(callback, 113,
                    "invoke-static {v0, v7, v5}, " + selected + "\n"
                    + "move-result-object v7\nif-eqz v7, :web\n"
                    + "iget-object v1, v1, " + dispatchField + "\nconst-string " + scratch + ", \"instagram_post_link\"\n"
                    + "invoke-virtual {v1, v7, " + scratch + ", " + falseRegister + "}, " + dispatch.toString() + "\n"
                    + "move-result " + scratch + "\nif-eqz " + scratch + ", :web\nreturn v6",
                    new ExternalLabel("web", ops.get(113)));
        }
        edit.addInstructions(callback, 0, "move-object v7, p2\n"
                + "invoke-static {p1, p2}, " + RUNTIME + "allowsHandoff(Landroid/webkit/WebView;Landroid/webkit/WebResourceRequest;)Z\n"
                + "move-result v5");
        edit.addInstructions(dispatch, 38,
                "invoke-static {v1, v11}, " + RUNTIME + "routeSelectedLink(Landroid/app/Activity;Landroid/content/Intent;)V");
    }

    private static Method single(List<Method> found, String role, BytecodePatchContext context) {
        if (found.size() == 1) return found.get(0);
        throw new IllegalStateException("Berry " + context.getPackageMetadata().getVersionName() + "の" + role +
                "に一致した処理は" + found.size() + "件です");
    }

    private static MutableMethod mutable(BytecodePatchContext context, Method original) {
        return method(context, original.getDefiningClass(), original.toString().split("->", 2)[1]);
    }

    private static void collectLoaders(ClassDef cls, List<Method> found) {
        // The loader and WebViewClient setter must wrap the same WebView instance.
        Set<String> clientFields = new HashSet<>();
        List<Method> candidates = new ArrayList<>();
        for (Method m : cls.getVirtualMethods()) {
            if (!"V".equals(m.getReturnType()) || m.getParameterTypes().size() != 1 || m.getImplementation() == null ||
                    m.getImplementation().getRegisterCount() != 2) continue;
            String param = m.getParameterTypes().get(0).toString();
            boolean setter = param.equals("Landroid/webkit/WebViewClient;");
            if (!setter && !param.equals("Ljava/lang/String;")) continue;
            Iterator<? extends Instruction> it = m.getImplementation().getInstructions().iterator();
            if (!it.hasNext()) continue;
            Instruction get = it.next();
            if (get.getOpcode() != Opcode.IGET_OBJECT || ((TwoRegisterInstruction)get).getRegisterA() != 0 ||
                    ((TwoRegisterInstruction)get).getRegisterB() != 0 || !it.hasNext()) continue;
            FieldReference field = (FieldReference)((ReferenceInstruction)get).getReference();
            if (!field.getDefiningClass().equals(cls.getType())) continue;
            Instruction call = it.next();
            if (!(call instanceof FiveRegisterInstruction) || !(call instanceof ReferenceInstruction) ||
                    !it.hasNext() || it.next().getOpcode() != Opcode.RETURN_VOID || it.hasNext()) continue;
            FiveRegisterInstruction args = (FiveRegisterInstruction)call;
            if (args.getRegisterCount() != 2 || args.getRegisterC() != 0 || args.getRegisterD() != 1) continue;
            String target = ((ReferenceInstruction)call).getReference().toString();
            if (setter && call.getOpcode() == Opcode.INVOKE_VIRTUAL && CLIENT_SETTER.equals(target)) {
                clientFields.add(field.toString());
            } else if (!setter && ((call.getOpcode() == Opcode.INVOKE_VIRTUAL && URL_LOADER.equals(target)) ||
                    (call.getOpcode() == Opcode.INVOKE_STATIC && PRIORITY_LOADER.equals(target)))) {
                candidates.add(m);
            }
        }
        for (Method m : candidates) {
            Instruction get = m.getImplementation().getInstructions().iterator().next();
            if (clientFields.contains(((ReferenceInstruction)get).getReference().toString())) found.add(m);
        }
    }

    private static MutableMethod method(BytecodePatchContext context, String owner, String signature) {
        String descriptor = owner + "->" + signature;
        for (MutableMethod method : context.mutableClassDefBy(owner).getVirtualMethods())
            if (descriptor.equals(method.toString()) && method.getImplementation() != null) return method;
        throw new IllegalStateException("Berryのリンク処理が見つかりません: " + descriptor);
    }

}

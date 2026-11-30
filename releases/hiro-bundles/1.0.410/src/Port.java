package app.hiro.x1246;

import java.util.*;
import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.proxy.mutableTypes.*;
import app.hiro.newxui.patches.ChatRecommendationsHook;
import app.hiro.newx.patches.NewXKeepCategoriesPatch;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction3rc;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import kotlin.Unit;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c;

public final class Port {
    private static final String OLD = "12.43.0-prod.01", NEW = "12.46.1-prod.01";
    public static boolean supports(String version) { return OLD.equals(version) || NEW.equals(version); }
    public static boolean isNew() { return NEW.equals(PatchFunctionsKt.getPackageMetadata().getVersionName()); }
    public static String extension(String name) {
        return "/extensions/" + name + (isNew() ? "_1246.mpe" : ".mpe");
    }
    public static List<AppTarget> targets(boolean withCode) {
        Map<SupportedAbi,Integer> codes = new EnumMap<>(SupportedAbi.class);
        if (withCode) {
            codes.put(SupportedAbi.ARM64_V8A,312461001);
            codes.put(SupportedAbi.ARMEABI_V7A,312461001);
        }
        return Arrays.asList(new AppTarget(NEW,codes,false,null,null),new AppTarget(OLD,
            withCode ? Collections.singletonMap(SupportedAbi.ARM64_V8A,312430001) : Collections.emptyMap(),false,null,null));
    }
    public static MutableMethod checked(MutableClass cls,String name,String digest) {
        for (MutableMethod m : cls.getMethods()) {
            if (name.equals(m.getName()) && m.getImplementation()!=null &&
                    digest.equals(ChatRecommendationsHook.fingerprint(ChatRecommendationsHook.code(m)))) return m;
        }
        throw new IllegalStateException("X 12.46.1の対象処理が一致しません: "+cls.getType()+"->"+name);
    }
    public static Unit categories(BytecodePatchContext c) {
        MutableClass timeline=c.mutableClassDefBy("Lcom/x/home/foryou/w;");
        MutableMethod startup=checked(timeline,"<init>","82027aa37060fd2e09ebee3129e4c91bc2f42fd4bc5623b6c37897117ac8e3e3");
        MutableMethod read=checked(c.mutableClassDefBy("Lcom/x/repositories/home/k;"),"a","d764940da8a263768b4502a1dfabde5439ce7ed896a44aa0e448a0ce91f0e068");
        checked(timeline,"W","7539cf6ca4b8d3edb2c56147cd7217b946f80c6bf0d177bf0afd739160f6499d");
        checked(c.mutableClassDefBy("Lcom/x/http/n;"),"a","ad737241d2ee16acafeebdfc2022db90513aaf8cc4b8a033dfc47add3e8b7ea6");
        // X's own apply and manual clear paths remain reachable.
        NewXKeepCategoriesPatch.nop(startup,237,3);
        NewXKeepCategoriesPatch.nop(read,18,2);
        return Unit.INSTANCE;
    }
    private static final String MAIN = "Lcom/x/android/main/MainActivity;";
    private static final String BUNDLE = "Landroid/os/Bundle;";
    private static final String SUPER_CREATE = "Landroidx/fragment/app/m0;->onCreate(" + BUNDLE + ")V";
    private static final ImmutableMethodReference INSTALL = new ImmutableMethodReference(
        "Lapp/hiro/newx/back/RootExit1246;", "install", Collections.singletonList(MAIN), "V");

    private static int receiver(Instruction call, int argumentCount) {
        if (call instanceof FiveRegisterInstruction) {
            FiveRegisterInstruction invoke = (FiveRegisterInstruction) call;
            if (invoke.getRegisterCount() == argumentCount) return invoke.getRegisterC();
        } else if (call instanceof RegisterRangeInstruction) {
            RegisterRangeInstruction invoke = (RegisterRangeInstruction) call;
            if (invoke.getRegisterCount() == argumentCount) return invoke.getStartRegister();
        }
        throw new IllegalStateException("NewX Back: unexpected lifecycle call operands");
    }

    static void installBackHook(MutableMethod create) {
        MutableMethodImplementation body = create.getImplementation();
        List<? extends Instruction> instructions = body.getInstructions();
        int parentIndex = -1, installIndex = -1;
        for (int i = 0; i < instructions.size(); i++) {
            Instruction ins = instructions.get(i);
            if (!(ins instanceof ReferenceInstruction)) continue;
            String target = ((ReferenceInstruction) ins).getReference().toString();
            if (SUPER_CREATE.equals(target) &&
                    (ins.getOpcode() == Opcode.INVOKE_SUPER || ins.getOpcode() == Opcode.INVOKE_SUPER_RANGE)) {
                if (parentIndex >= 0) throw new IllegalStateException("NewX Back: ambiguous super.onCreate(Bundle)");
                parentIndex = i;
            } else if (INSTALL.toString().equals(target)) {
                if (installIndex >= 0) throw new IllegalStateException("NewX Back: duplicate lifecycle hook");
                installIndex = i;
            }
        }
        if (parentIndex < 0) throw new IllegalStateException("NewX Back: missing super.onCreate(Bundle)");
        int activityRegister = receiver(instructions.get(parentIndex), 2);
        if (installIndex >= 0) {
            Instruction existing = instructions.get(installIndex);
            if (installIndex != parentIndex + 1 ||
                    (existing.getOpcode() != Opcode.INVOKE_STATIC && existing.getOpcode() != Opcode.INVOKE_STATIC_RANGE) ||
                    receiver(existing, 1) != activityRegister) {
                throw new IllegalStateException("NewX Back: unexpected existing lifecycle hook");
            }
            return;
        }
        // Register before Compose installs higher-priority screen and overlay callbacks.
        body.addInstruction(parentIndex + 1, new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE,
            activityRegister, 1, INSTALL));
    }

    private static final String BROWSER = "Lapp/hiro/newx/back/BrowserReturn;";
    private static final String INTENT = "Landroid/content/Intent;";
    private static final String OBJECT = "Ljava/lang/Object;";
    private static ImmutableMethodReference browserCall(String name, String... args) {
        return new ImmutableMethodReference(BROWSER, name, Arrays.asList(args), "V");
    }

    private static void browserHooks(BytecodePatchContext context) {
        MutableMethod observer = checked(context.mutableClassDefBy("Lcom/x/android/main/s9;"), "invoke",
            "5e3ab199cae267f4da1c5eafeb4820b089c2553d7a49ff9fedab0e05922d831a");
        // v8 now contains the owning ea. v9 is the new stack and v10 the old stack.
        observer.getImplementation().addInstruction(3, new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, 8, 3,
            browserCall("changed", "Lcom/x/android/main/ea;", OBJECT, OBJECT)));

        MutableMethod parser = checked(context.mutableClassDefBy("Lcom/x/deeplink/e;"), "a",
            "27179c4728e29f3edcbc925bf651ef76dffdf945ea18b187da7d4cae29bf4b6c");
        MutableMethodImplementation body = parser.getImplementation();
        // Report each handler result while the input register still contains the Intent.
        // X reuses it for log messages in the unmatched/opaque paths.
        body.addInstruction(83, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 2, 7, 3, 0, 0, 0,
            browserCall("resolved", INTENT, "Ljava/util/List;")));

        MutableMethod commit = checked(context.mutableClassDefBy("Landroidx/navigationevent/h;"), "b",
            "bffc37b5a708da1dc65a694471f86384c9bb31d3651b326fb017e5458160ff59");
        commit.getImplementation().addInstruction(0, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 0, 0, 0, 0, 0, 0,
            browserCall("committed")));

        for (MutableMethod m : context.mutableClassDefBy(MAIN).getMethods()) {
            if (!m.getName().equals("onNewIntent") || !m.getReturnType().equals("V") ||
                    !m.getParameterTypes().equals(Collections.singletonList(INTENT))) continue;
            MutableMethodImplementation replay = m.getImplementation();
            int at = -1, reg = -1;
            for (int i = 0; i < replay.getInstructions().size(); i++) {
                Instruction ins = replay.getInstructions().get(i);
                if (!(ins instanceof ReferenceInstruction) ||
                    !"Landroid/app/Activity;->setIntent(Landroid/content/Intent;)V".equals(((ReferenceInstruction) ins).getReference().toString())) continue;
                if (at >= 0) throw new IllegalStateException("NewX Back: ambiguous setIntent");
                at = i; reg = receiver(ins, 2);
            }
            if (at < 0) throw new IllegalStateException("NewX Back: missing setIntent");
            replay.addInstruction(at+1, new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, reg, 1,
                browserCall("redelivered", MAIN)));
            return;
        }
        throw new IllegalStateException("NewX Back: missing onNewIntent");
    }

    public static Unit back(BytecodePatchContext context) {
        for (MutableMethod method : context.mutableClassDefBy(MAIN).getMethods()) {
            if (method.getName().equals("onCreate") && method.getReturnType().equals("V")
                    && method.getParameterTypes().equals(Collections.singletonList(BUNDLE))
                    && !AccessFlags.STATIC.isSet(method.getAccessFlags()) && method.getImplementation() != null) {
                installBackHook(method);
                browserHooks(context);
                return Unit.INSTANCE;
            }
        }
        throw new IllegalStateException("NewX Back: missing MainActivity.onCreate(Bundle)");
    }
}

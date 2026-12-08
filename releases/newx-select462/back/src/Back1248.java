package app.hiro.x1248;

import app.hiro.newx.patches.NewXBackPatch;
import app.morphe.patcher.patch.BytecodePatchContext;
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction3rc;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import kotlin.Unit;

/** Verified navigation hooks for X 12.48.1. */
public final class Back1248 {
    private static final String MAIN = "Lcom/x/android/main/MainActivity;";
    private static final String INTENT = "Landroid/content/Intent;";
    private static final String OBJECT = "Ljava/lang/Object;";
    private static final String ROOT = "Lcom/x/android/main/db;";
    private static final String RUNTIME = "Lapp/hiro/newx/back/BrowserReturn1248;";
    private Back1248() {}

    private static ImmutableMethodReference browser(String name, String... args) {
        return new ImmutableMethodReference(RUNTIME, name, Arrays.asList(args), "V");
    }

    private static MutableMethod checked(MutableClass type, String name, String fingerprint) {
        MutableMethod result = null;
        for (MutableMethod method : type.getMethods()) {
            if (method.getName().equals(name) && method.getImplementation() != null
                    && fingerprint.equals(NewXBackPatch.fingerprint(NewXBackPatch.code(method)))) {
                if (result != null) throw new IllegalStateException("NewX Back: ambiguous target " + name);
                result = method;
            }
        }
        if (result == null) throw new IllegalStateException("NewX Back 12.48.1: target changed " + type.getType() + "->" + name);
        return result;
    }

    private static MutableMethod lifecycle(MutableClass main, String name, String parameter) {
        MutableMethod found = null;
        for (MutableMethod method : main.getMethods()) {
            if (method.getName().equals(name) && method.getReturnType().equals("V")
                    && method.getParameterTypes().equals(Collections.singletonList(parameter))
                    && method.getImplementation() != null) {
                if (found != null) throw new IllegalStateException("NewX Back: ambiguous " + name);
                found = method;
            }
        }
        if (found == null) throw new IllegalStateException("NewX Back: missing " + name);
        return found;
    }

    private static int callIndex(MutableMethod method, String reference, Opcode opcode) {
        int found = -1;
        List<? extends Instruction> code = method.getImplementation().getInstructions();
        for (int index = 0; index < code.size(); index++) {
            Instruction ins = code.get(index);
            if (ins instanceof ReferenceInstruction && reference.equals(((ReferenceInstruction) ins).getReference().toString())
                    && (ins.getOpcode() == opcode || ins.getOpcode().name().equals(opcode.name() + "_RANGE"))) {
                if (found >= 0) throw new IllegalStateException("NewX Back: ambiguous lifecycle boundary");
                found = index;
            }
        }
        if (found < 0) throw new IllegalStateException("NewX Back: missing lifecycle boundary");
        return found;
    }

    private static int receiver(Instruction call, int arguments) {
        if (call instanceof FiveRegisterInstruction && ((FiveRegisterInstruction) call).getRegisterCount() == arguments)
            return ((FiveRegisterInstruction) call).getRegisterC();
        if (call instanceof RegisterRangeInstruction && ((RegisterRangeInstruction) call).getRegisterCount() == arguments)
            return ((RegisterRangeInstruction) call).getStartRegister();
        throw new IllegalStateException("NewX Back: unexpected lifecycle operands");
    }

    public static Unit apply(BytecodePatchContext context) {
        MutableClass main = context.mutableClassDefBy(MAIN);
        MutableMethod create = lifecycle(main, "onCreate", "Landroid/os/Bundle;");
        MutableMethod replay = lifecycle(main, "onNewIntent", INTENT);
        int parent = callIndex(create, "Landroidx/fragment/app/m0;->onCreate(Landroid/os/Bundle;)V", Opcode.INVOKE_SUPER);
        int delivery = callIndex(replay, "Landroid/app/Activity;->setIntent(Landroid/content/Intent;)V", Opcode.INVOKE_VIRTUAL);
        int activity = receiver(create.getImplementation().getInstructions().get(parent), 2);
        int warmActivity = receiver(replay.getImplementation().getInstructions().get(delivery), 2);
        MutableMethod observer = checked(context.mutableClassDefBy("Lcom/x/android/main/ta;"), "invoke",
                "d7a9ede8afc1efa4c449c8af9d1f3c2cad7b4cc0c11841d11c9210cfd49adb2c");
        MutableMethod parser = checked(context.mutableClassDefBy("Lcom/x/deeplink/f;"), "a",
                "4a84d989f5b742c08f5fda388fa37a5f00da49b113b71fa8817fc36aec694602");
        MutableMethod commit = checked(context.mutableClassDefBy("Landroidx/navigationevent/h;"), "b",
                "a191491ce5658e8a809a3d8ea403997d3f3801883bc4ef0901660602a046a238");
        for (Instruction ins : create.getImplementation().getInstructions()) {
            if (ins instanceof ReferenceInstruction && ((ReferenceInstruction) ins).getReference().toString().startsWith("Lapp/hiro/newx/back/"))
                throw new IllegalStateException("NewX Back: lifecycle already patched");
        }
        // Registers 9, 10 and 11 hold the owning root, new stack and prior stack before either switch arm mutates them.
        observer.getImplementation().addInstruction(3, new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, 9, 3,
                browser("changed", ROOT, OBJECT, OBJECT)));
        // X's handler result is in v3 and its original input Intent is still in v7.
        parser.getImplementation().addInstruction(83, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 2, 7, 3, 0, 0, 0,
                browser("resolved", INTENT, "Ljava/util/List;")));
        commit.getImplementation().addInstruction(0, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 0, 0, 0, 0, 0, 0,
                browser("committed")));
        replay.getImplementation().addInstruction(delivery + 1, new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE,
                warmActivity, 1, browser("redelivered", MAIN)));
        create.getImplementation().addInstruction(parent + 1, new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE,
                activity, 1, new ImmutableMethodReference("Lapp/hiro/newx/back/RootExit1248;", "install", Collections.singletonList(MAIN), "V")));
        return Unit.INSTANCE;
    }
}

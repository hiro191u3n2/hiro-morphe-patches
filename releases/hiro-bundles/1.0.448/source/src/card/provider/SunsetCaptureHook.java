package app.hiro.yahooweathercard.patches;

import app.morphe.patcher.patch.BytecodePatchContext;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.List;

final class SunsetCaptureHook {
    private SunsetCaptureHook() {}

    static void install(BytecodePatchContext context) {
        var method = context.mutableClassDefBy("Lq66;").getMethods().stream()
                .filter(m -> m.getName().equals("d") && m.getReturnType().equals("Ljava/lang/Object;") &&
                        m.getParameterTypes().equals(List.of("Lny;", "Lcu1;")))
                .findFirst().orElseThrow(SunsetCaptureHook::unexpected);
        MutableMethodImplementation code = method.getImplementation();
        if (code == null || code.getRegisterCount() != 24) throw unexpected();
        // Both coroutine paths converge on the same saved widget/area/state register block.
        // Insert after its first store so a resumed continuation's original jump reaches the hook.
        String owner = "Lp66;->";
        int at = -1;
        var instructions = code.getInstructions();
        boolean foundContext = false;
        int selection = -1;
        for (int i = 0; i + 4 < instructions.size(); i++) {
            foundContext |= field(code, i, Opcode.IGET_OBJECT, "Lq66;->a:Landroid/content/Context;", 5, 0);
            if (field(code, i, Opcode.IGET_OBJECT, "Lb10;->b:Ljava/lang/String;", 9, 2)) {
                if (selection >= 0) throw unexpected();
                selection = i + 1;
            }
            if (field(code, i, Opcode.IPUT_OBJECT, owner + "a:Lny;", 9, 3)
                    && field(code, i+1, Opcode.IPUT_OBJECT, owner + "b:Lja7;", 8, 3)
                    && field(code, i+2, Opcode.IPUT_OBJECT, owner + "c:Lb10;", 4, 3)
                    && field(code, i+3, Opcode.IPUT_OBJECT, owner + "d:Ljava/lang/String;", 11, 3)
                    && field(code, i+4, Opcode.IPUT_OBJECT, owner + "e:Ljava/lang/Object;", 2, 3)) {
                if (at >= 0) throw unexpected();
                at = i + 1;
            }
        }
        if (selection < 0 || selection >= at || !foundContext) throw unexpected();
        code.addInstruction(at, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 3, 5, 4, 2, 0, 0,
                new ImmutableMethodReference("LHiroSunset;", "capture",
                        List.of("Landroid/content/Context;", "Lb10;", "Ljava/lang/Object;"), "V")));
        code.addInstruction(selection, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 2, 5, 2, 0, 0, 0,
                new ImmutableMethodReference("LHiroSunset;", "select",
                        List.of("Landroid/content/Context;", "Lb10;"), "V")));
        LiveObservationHook.install(context);
    }

    private static boolean field(MutableMethodImplementation code, int index, Opcode opcode,
                                 String field, int a, int b) {
        var ins = code.getInstructions().get(index);
        if (ins.getOpcode() != opcode || !(ins instanceof TwoRegisterInstruction) ||
                !(ins instanceof ReferenceInstruction)) return false;
        var registers = (TwoRegisterInstruction) ins;
        return registers.getRegisterA() == a && registers.getRegisterB() == b &&
                ((ReferenceInstruction) ins).getReference().toString().equals(field);
    }

    private static IllegalStateException unexpected() {
        return new IllegalStateException("現在の天気の地点別日予報を確認できません");
    }
}

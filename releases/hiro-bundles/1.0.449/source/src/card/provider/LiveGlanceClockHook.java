package app.hiro.yahooweathercard.patches;

import app.morphe.patcher.patch.BytecodePatchContext;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.List;

final class LiveGlanceClockHook {
    private static final String OBJECT = "Ljava/lang/Object;";

    static void install(BytecodePatchContext context) {
        var method = context.mutableClassDefBy("Loy;").getMethods().stream()
                .filter(m -> m.getName().equals("invoke") && m.getReturnType().equals(OBJECT)
                        && m.getParameterTypes().equals(List.of(OBJECT, OBJECT)))
                .findFirst().orElseThrow(LiveGlanceClockHook::unexpected);
        var code = method.getImplementation();
        if (code == null) throw unexpected();
        var ops = code.getInstructions();
        int match = -1;
        int androidContext = -1;
        for (int i = 0; i + 4 < ops.size(); i++) {
            if (ops.get(i).getOpcode() == Opcode.IGET_OBJECT &&
                    ((ReferenceInstruction) ops.get(i)).getReference().toString().equals("Loy;->c:Landroid/content/Context;")) {
                if (androidContext != -1) throw unexpected();
                androidContext = ((TwoRegisterInstruction) ops.get(i)).getRegisterA();
            }
            if (!(ops.get(i) instanceof ReferenceInstruction) ||
                    !((ReferenceInstruction) ops.get(i)).getReference().toString().equals("Lwn1;->c:Lnx2;")) continue;
            if (match != -1) throw unexpected();
            match = i;
        }
        if (match < 0 || androidContext != 3 || code.getRegisterCount() != 14) throw unexpected();
        var field = ops.get(match + 1);
        var getter = ops.get(match + 2);
        var result = ops.get(match + 3);
        var provide = ops.get(match + 4);
        if (field.getOpcode() != Opcode.IGET_OBJECT ||
                !((ReferenceInstruction) field).getReference().toString().equals("Lxy;->j:Ln48;") ||
                getter.getOpcode() != Opcode.INVOKE_VIRTUAL ||
                !((ReferenceInstruction) getter).getReference().toString().equals("Ln48;->getValue()Ljava/lang/Object;") ||
                result.getOpcode() != Opcode.MOVE_RESULT_OBJECT || provide.getOpcode() != Opcode.INVOKE_VIRTUAL ||
                !((ReferenceInstruction) provide).getReference().toString().equals("Lnx2;->a(Ljava/lang/Object;)Lro8;"))
            throw unexpected();
        int session = ((TwoRegisterInstruction) field).getRegisterB();
        int value = ((OneRegisterInstruction) result).getRegisterA();
        if (((FiveRegisterInstruction) provide).getRegisterD() != value || session == value) throw unexpected();
        code.addInstruction(match + 4, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 3, session, value, androidContext, 0, 0,
                new ImmutableMethodReference("LHiroLiveGlanceClock;", "state", List.of("Lxy;", OBJECT, "Landroid/content/Context;"), OBJECT)));
        code.addInstruction(match + 5, new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, value));
    }

    private static IllegalStateException unexpected() {
        return new IllegalStateException("現在の天気のGlance表示用状態を確認できません");
    }
}

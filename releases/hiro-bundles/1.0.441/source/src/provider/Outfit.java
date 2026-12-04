package app.hiro.yahoohome.patches;

import app.morphe.patcher.patch.BytecodePatchContext;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21s;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction22c;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;

import java.util.List;

final class Outfit {
    private static final String HOLDER = "Lj92;";
    private static final String BINDING = HOLDER + "->u:Lbhc;";
    private static final String STRIP = "Lbhc;->b0:Landroid/widget/LinearLayout;";
    private static final String SET_VISIBILITY = "Landroid/view/View;->setVisibility(I)V";

    static void apply(BytecodePatchContext context) {
        MutableMethodImplementation constructor = body(context, "<init>", List.of("Lbhc;", "Laq4;", "Lun2;"));
        MutableMethodImplementation bind = body(context, "y", List.of("Lm05;"));
        var init = constructor.getInstructions();
        int count = init.size();
        require(count >= 4 && init.get(count - 1).getOpcode() == Opcode.RETURN_VOID
                && SET_VISIBILITY.equals(ref(init.get(count - 2)))
                && init.get(count - 3).getOpcode() == Opcode.CONST_16
                && ((NarrowLiteralInstruction) init.get(count - 3)).getNarrowLiteral() == 8
                && ((OneRegisterInstruction) init.get(count - 3)).getRegisterA()
                   == ((FiveRegisterInstruction) init.get(count - 2)).getRegisterD()
                && init.get(count - 4).getOpcode() == Opcode.IF_EQZ
                && init.stream().anyMatch(i -> STRIP.equals(ref(i))));

        var code = bind.getInstructions();
        FieldReference binding = (FieldReference) reference(code, BINDING).getReference();
        FieldReference strip = (FieldReference) reference(code, STRIP).getReference();
        MethodReference setter = (MethodReference) reference(code, SET_VISIBILITY).getReference();
        require(code.stream().anyMatch(i -> i instanceof NarrowLiteralInstruction
                && ((NarrowLiteralInstruction) i).getNarrowLiteral() == 0x7f080212));
        int receiver = bind.getRegisterCount() - 2;
        require(receiver >= 2 && receiver < 16);

        // Construction normally skips the GONE assignment before 11:00 and after 18:00.
        constructor.replaceInstruction(count - 4, new BuilderInstruction10x(Opcode.NOP));

        // Full binds and index-only payloads share this method. Skip its text, click and impression handlers.
        bind.addInstruction(0, new BuilderInstruction22c(Opcode.IGET_OBJECT, 0, receiver, binding));
        bind.addInstruction(1, new BuilderInstruction22c(Opcode.IGET_OBJECT, 0, 0, strip));
        bind.addInstruction(2, new BuilderInstruction21s(Opcode.CONST_16, 1, 8));
        bind.addInstruction(3, new BuilderInstruction35c(Opcode.INVOKE_VIRTUAL, 2, 0, 1, 0, 0, 0, setter));
        bind.addInstruction(4, new BuilderInstruction10x(Opcode.RETURN_VOID));
    }

    private static MutableMethodImplementation body(BytecodePatchContext context, String name, List<String> params) {
        for (Method method : context.mutableClassDefBy(HOLDER).getMethods()) {
            if (method.getName().equals(name) && method.getParameterTypes().equals(params)
                    && method.getReturnType().equals("V")) {
                return ((MutableMethod) method).getImplementation();
            }
        }
        throw new IllegalStateException("天気ホームの日別予報の表示処理を特定できません");
    }

    private static ReferenceInstruction reference(List<? extends Instruction> instructions, String target) {
        for (Instruction i : instructions) {
            if (target.equals(ref(i))) return (ReferenceInstruction) i;
        }
        throw new IllegalStateException("天気ホームのおすすめ欄の参照が一致しません");
    }

    private static String ref(Instruction i) {
        return i instanceof ReferenceInstruction ? ((ReferenceInstruction) i).getReference().toString() : "";
    }

    private static void require(boolean condition) {
        if (!condition) throw new IllegalStateException("天気ホームのおすすめ欄の構造が一致しません");
    }
}

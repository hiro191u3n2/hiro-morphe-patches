package app.hiro.yahoohome.patches;

import app.morphe.patcher.patch.BytecodePatchContext;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21s;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21t;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction23x;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ThreeRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction;
import java.util.ArrayList;
import java.util.List;

final class Sections {
    static void apply(BytecodePatchContext context) {
        compactHomeSections(body(context, "Lyw7;", "R", List.of("Landroid/view/View;", "Landroid/os/Bundle;")));
        guardRemovedScrollTarget(body(context, "Lnw7;", "invokeSuspend", List.of("Ljava/lang/Object;")));
    }

    private static void compactHomeSections(MutableMethodImplementation code) {
        int concat = unique(code, Opcode.INVOKE_DIRECT, "Ldo1;-><init>([Lam9;)V");
        int newArray = unique(code, Opcode.NEW_ARRAY, "[Lam9;");
        int length = newArray - 1;
        var instructions = code.getInstructions();
        require(length >= 0 && concat > newArray, "配列の構造");
        var array = (TwoRegisterInstruction) instructions.get(newArray);
        int arrayReg = array.getRegisterA();
        require(((FiveRegisterInstruction) instructions.get(concat)).getRegisterD() == arrayReg
                && instructions.get(length).getOpcode() == Opcode.CONST_16
                && ((NarrowLiteralInstruction) instructions.get(length)).getNarrowLiteral() == 8
                && ((OneRegisterInstruction) instructions.get(length)).getRegisterA() == array.getRegisterB(),
                "元の8セクション");
        List<Integer> writes = new ArrayList<>();
        for (int i = newArray + 1; i < concat; i++) {
            if (instructions.get(i).getOpcode() == Opcode.APUT_OBJECT) {
                var write = (ThreeRegisterInstruction) instructions.get(i);
                require(write.getRegisterB() == arrayReg, "セクション配列");
                writes.add(i);
            }
        }
        require(writes.size() == 8, "セクション数");
        String[] directlyCreated = {"Lklb;", "Lx82;", "Lw2c;", "Lhqc;", "Lof6;", "Lk13;"};
        for (int i = 0; i < directlyCreated.length; i++) {
            int creation = unique(code, Opcode.NEW_INSTANCE, directlyCreated[i]);
            require(creation < length && ((OneRegisterInstruction) instructions.get(creation)).getRegisterA()
                    == ((ThreeRegisterInstruction) instructions.get(writes.get(i))).getRegisterA(), "セクション順 " + i);
        }
        var slotTwo = (ThreeRegisterInstruction) instructions.get(writes.get(2));
        int indexLoad = writes.get(2) - 1;
        require(instructions.get(indexLoad).getOpcode() == Opcode.CONST_16
                && ((OneRegisterInstruction) instructions.get(indexLoad)).getRegisterA() == slotTwo.getRegisterC()
                && ((NarrowLiteralInstruction) instructions.get(indexLoad)).getNarrowLiteral() == 2, "週間予報の移動先");
        int weekly = ((ThreeRegisterInstruction) instructions.get(writes.get(4))).getRegisterA();
        // Keep the alerts, today's/hourly forecasts and the complete original weekly adapter.
        // Removing the unwanted children from ConcatAdapter also removes their item spacing.
        code.replaceInstruction(length, new BuilderInstruction21s(Opcode.CONST_16, array.getRegisterB(), 3));
        code.replaceInstruction(writes.get(2), new BuilderInstruction23x(Opcode.APUT_OBJECT, weekly, arrayReg, slotTwo.getRegisterC()));
        for (int i = 3; i < writes.size(); i++) {
            code.replaceInstruction(writes.get(i), new BuilderInstruction10x(Opcode.NOP));
        }
    }

    private static void guardRemovedScrollTarget(MutableMethodImplementation code) {
        int check = unique(code, Opcode.INSTANCE_OF, "Lk13;");
        var instructions = code.getInstructions();
        int exhausted = check - 5;
        require(exhausted >= 2 && instructions.get(exhausted).getOpcode() == Opcode.IF_EQZ
                && ref(code, exhausted - 2).equals("Ljava/util/Iterator;->hasNext()Z")
                && ref(code, exhausted + 1).equals("Ljava/util/Iterator;->next()Ljava/lang/Object;"), "削除欄へのスクロール判定");
        int scroll = check;
        while (scroll < instructions.size() && !ref(code, scroll).equals("Lyw7;->i0(IZ)V")) scroll++;
        require(scroll + 2 < instructions.size() && instructions.get(scroll + 1).getOpcode() == Opcode.MOVE_OBJECT
                && instructions.get(scroll + 2).getOpcode() == Opcode.RETURN_OBJECT, "スクロール完了処理");
        int condition = ((OneRegisterInstruction) instructions.get(exhausted)).getRegisterA();
        code.replaceInstruction(exhausted, new BuilderInstruction21t(Opcode.IF_EQZ, condition,
                code.newLabelForIndex(scroll + 1)));
    }

    private static MutableMethodImplementation body(BytecodePatchContext context, String type, String name, List<String> arguments) {
        for (MutableMethod method : context.mutableClassDefBy(type).getMethods()) {
            if (method.getName().equals(name) && method.getParameterTypes().equals(arguments)
                    && method.getImplementation() != null) return method.getImplementation();
        }
        throw new IllegalStateException("ホーム画面の処理を検出できません " + type + name);
    }

    private static int unique(MutableMethodImplementation code, Opcode opcode, String target) {
        int index = -1;
        for (int i = 0; i < code.getInstructions().size(); i++) {
            if (code.getInstructions().get(i).getOpcode() == opcode && ref(code, i).equals(target)) {
                require(index < 0, target);
                index = i;
            }
        }
        require(index >= 0, target);
        return index;
    }

    private static String ref(MutableMethodImplementation code, int index) {
        var instruction = code.getInstructions().get(index);
        return instruction instanceof ReferenceInstruction ? ((ReferenceInstruction) instruction).getReference().toString() : "";
    }

    private static void require(boolean condition, String detail) {
        if (!condition) throw new IllegalStateException("ホーム画面の構造が一致しません " + detail);
    }

    private Sections() {}
}

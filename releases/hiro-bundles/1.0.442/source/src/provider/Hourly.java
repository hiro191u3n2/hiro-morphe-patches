package app.hiro.yahooforecastexpand.patches;

import app.morphe.patcher.patch.BytecodePatchContext;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction22c;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.ArrayList;
import java.util.List;

final class Hourly {
    private static final String HELPER = "Lapp/hiro/yahooforecastexpand/runtime/HourlyState;";
    private static final String VIEW = "Landroid/view/View;";
    private static final String OBJECT = "Ljava/lang/Object;";
    private static final String ROOT = "Lzm9;->a:" + VIEW;
    private static final String VALUE_ANIMATOR = "Landroid/animation/ValueAnimator;";

    static void apply(BytecodePatchContext context) {
        MutableMethodImplementation attach = body(context, "Lx82;", "p", List.of("Lzm9;"));
        MutableMethodImplementation resume = body(context, "Lww7;", "onResume", List.of("Ly06;"));
        MutableMethodImplementation toggle = body(context, "Lj92;", "v", List.of());
        var entry = attach.getInstructions();
        require(entry.size() >= 4 && entry.get(1).getOpcode() == Opcode.IPUT_OBJECT
                && "Lx82;->o:Lj92;".equals(ref(entry.get(1)))
                && entry.get(2).getOpcode() == Opcode.IGET_OBJECT && ROOT.equals(ref(entry.get(2))));
        int adapter = ((TwoRegisterInstruction) entry.get(1)).getRegisterB();
        int card = ((TwoRegisterInstruction) entry.get(2)).getRegisterA();
        FieldReference root = (FieldReference) ((ReferenceInstruction) entry.get(2)).getReference();

        var first = resume.getInstructions().get(0);
        require(first.getOpcode() == Opcode.IGET_OBJECT && "Lww7;->a:Lx82;".equals(ref(first)));
        int resumedAdapter = ((TwoRegisterInstruction) first).getRegisterA();

        // Both branches of Yahoo's original toggle animate the frame. Record the chosen target
        // at start, after its existing arrow, listeners, dimensions and duration have been set.
        var code = toggle.getInstructions();
        List<Integer> starts = new ArrayList<>();
        String action = null;
        for (int i = 0; i < code.size(); i++) {
            Instruction instruction = code.get(i);
            if (instruction instanceof NarrowLiteralInstruction) {
                int value = ((NarrowLiteralInstruction) instruction).getNarrowLiteral();
                if (value == 0x7f08020f) action = "open";
                if (value == 0x7f08020e) action = "close";
            }
            if ((VALUE_ANIMATOR + "->start()V").equals(ref(instruction))) {
                require((starts.isEmpty() ? "open" : "close").equals(action));
                require(i > 0 && (VALUE_ANIMATOR + "->addUpdateListener(Landroid/animation/ValueAnimator$AnimatorUpdateListener;)V").equals(ref(code.get(i - 1))));
                starts.add(i);
                action = null;
            }
        }
        require(starts.size() == 2 && toggle.getRegisterCount() == 11);
        attach.addInstruction(3, call("attach", List.of(OBJECT, VIEW), adapter, card));
        resume.addInstruction(1, call("resume", List.of(OBJECT), resumedAdapter, 0));
        for (int i = starts.size() - 1; i >= 0; i--) {
            int index = starts.get(i);
            FiveRegisterInstruction addListener = (FiveRegisterInstruction) toggle.getInstructions().get(index - 1);
            int scratch = addListener.getRegisterD(); // Last use of the listener in this branch.
            int anim = ((FiveRegisterInstruction) toggle.getInstructions().get(index)).getRegisterC();
            require(scratch == 2 && anim == 1);
            toggle.replaceInstruction(index, call(i == 0 ? "open" : "close", List.of(VALUE_ANIMATOR, VIEW), anim, scratch));
            toggle.addInstruction(index, new BuilderInstruction22c(Opcode.IGET_OBJECT, scratch, 10, root));
        }
    }

    private static BuilderInstruction35c call(String name, List<String> parameters, int first, int second) {
        return new BuilderInstruction35c(Opcode.INVOKE_STATIC, parameters.size(), first, second, 0, 0, 0,
            new ImmutableMethodReference(HELPER, name, parameters, "V"));
    }

    private static MutableMethodImplementation body(BytecodePatchContext context, String owner, String name, List<String> parameters) {
        for (Method m : context.mutableClassDefBy(owner).getMethods()) {
            if (name.equals(m.getName()) && parameters.equals(m.getParameterTypes()) && "V".equals(m.getReturnType())) {
                return ((MutableMethod) m).getImplementation();
            }
        }
        throw new IllegalStateException("時間別予報の処理が見つかりません " + owner + name);
    }

    private static String ref(Instruction i) {
        return i instanceof ReferenceInstruction ? ((ReferenceInstruction) i).getReference().toString() : "";
    }

    private static void require(boolean condition) {
        if (!condition) throw new IllegalStateException("時間別予報の初期化・開閉処理が11.39.0と一致しません");
    }
}

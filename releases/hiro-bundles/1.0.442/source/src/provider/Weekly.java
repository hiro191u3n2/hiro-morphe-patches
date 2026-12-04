package app.hiro.yahooforecastexpand.patches;

import app.morphe.patcher.patch.BytecodePatchContext;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11n;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction22c;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference;
import java.util.List;

final class Weekly {
    private static final String HOLDER = "Lrf6;";
    private static final String EXPANDED = HOLDER + "->B:Z";
    private static final String EXPAND_ROWS = "Lccc;->a()V";
    private static final String VISIBILITY = "Landroid/view/View;->setVisibility(I)V";

    static void apply(BytecodePatchContext context) {
        var click = method(context, "Lqf6;", "onClick", List.of("Landroid/view/View;"));
        int setFlag = unique(click, Opcode.IPUT_BOOLEAN, EXPANDED);
        var trueValue = click.getInstructions().get(setFlag - 1);
        require(trueValue.getOpcode() == Opcode.CONST_4 && ((NarrowLiteralInstruction) trueValue).getNarrowLiteral() == 1
                && ((OneRegisterInstruction) trueValue).getRegisterA() ==
                   ((TwoRegisterInstruction) click.getInstructions().get(setFlag)).getRegisterA()
                && unique(click, Opcode.INVOKE_VIRTUAL, EXPAND_ROWS) < setFlag, "展開ボタンの状態");

        var bind = method(context, "Lof6;", "k", List.of("Lzm9;", "I"));
        int readFlag = unique(bind, Opcode.IGET_BOOLEAN, EXPANDED);
        require(bind.getInstructions().get(readFlag + 1).getOpcode() == Opcode.IF_EQZ
                && unique(bind, Opcode.INVOKE_VIRTUAL, EXPAND_ROWS) == readFlag + 2
                && reference(bind, readFlag + 3).equals(VISIBILITY), "週間予報の展開とボタン非表示");

        var holder = method(context, HOLDER, "<init>", List.of("Lyu;", "Laq4;", "Lun2;"));
        int end = holder.getInstructions().size() - 1;
        int self = holder.getRegisterCount() - 4;
        require(end > 0 && self > 0 && self <= 15 && holder.getInstructions().get(end).getOpcode() == Opcode.RETURN_VOID
                && reference(holder, end - 1).equals("Landroid/view/View;->setOnClickListener(Landroid/view/View$OnClickListener;)V"),
                "週間予報ホルダーの初期化");
        // Seed the same local flag as the native down arrow. Binding supplies current rows
        // when the forecast arrives and still owns the user's vertical/horizontal selection.
        holder.addInstruction(end, new BuilderInstruction11n(Opcode.CONST_4, 0, 1));
        holder.addInstruction(end + 1, new BuilderInstruction22c(Opcode.IPUT_BOOLEAN, 0, self,
                new ImmutableFieldReference(HOLDER, "B", "Z")));
    }

    private static MutableMethodImplementation method(BytecodePatchContext context, String owner, String name, List<String> args) {
        for (MutableMethod method : context.mutableClassDefBy(owner).getMethods()) {
            if (name.equals(method.getName()) && args.equals(method.getParameterTypes()) && method.getImplementation() != null) {
                return method.getImplementation();
            }
        }
        throw new IllegalStateException("週間予報の処理を検出できません " + owner + name);
    }

    private static int unique(MutableMethodImplementation body, Opcode opcode, String ref) {
        int found = -1;
        for (int i = 0; i < body.getInstructions().size(); i++) {
            if (body.getInstructions().get(i).getOpcode() == opcode && reference(body, i).equals(ref)) {
                require(found < 0, ref);
                found = i;
            }
        }
        require(found >= 0, ref);
        return found;
    }

    private static String reference(MutableMethodImplementation body, int index) {
        var instruction = body.getInstructions().get(index);
        return instruction instanceof ReferenceInstruction ? ((ReferenceInstruction) instruction).getReference().toString() : "";
    }

    private static void require(boolean condition, String what) {
        if (!condition) throw new IllegalStateException("週間予報の構造が一致しません " + what);
    }

    private Weekly() {}
}

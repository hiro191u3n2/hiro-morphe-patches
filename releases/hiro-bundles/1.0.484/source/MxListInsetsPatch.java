package app.hiro.lockfree.patches;

import app.morphe.patcher.patch.AppTarget;
import app.morphe.patcher.patch.Compatibility;
import app.morphe.patcher.patch.FormFactor;
import app.morphe.patcher.patch.BytecodePatch;
import app.morphe.patcher.patch.BytecodePatchContext;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11n;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction11n;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction21c;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.Collections;
import java.util.List;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;

/** Keep status and navigation insets outside the fixed-height MX list toolbar. */
public final class MxListInsetsPatch implements Function1<BytecodePatchContext, Unit> {
    private static final String OWNER = "Lcom/mxtech/videoplayer/pro/ActivityMediaList;";
    private static final String ROOT = "Landroid/widget/RelativeLayout;";
    private static final String FIT = "Landroid/view/View;->setFitsSystemWindows(Z)V";

    public static final BytecodePatch LIST_INSETS = make();

    private static BytecodePatch make() {
        Compatibility app = new Compatibility("com.mxtech.videoplayer.pro", "MX Player Pro", null, null, (Integer)null, null,
                Collections.singletonList(new AppTarget("1.93.4", null, false, 21, null)), FormFactor.MOBILE);
        return new BytecodePatch("フォルダ・動画一覧のタイトルの欠けを修正",
                "ステータスバーの余白を一覧全体で確保し、フォルダ一覧とフォルダ内のタイトルを本来の高さで表示します。再生画面には適用しません。",
                true, Collections.singletonList(app), Collections.emptySet(), Collections.emptySet(),
                Collections.emptyList(), new MxListInsetsPatch(), null, null, null);
    }

    private static boolean call(Instruction i, Opcode op, String signature, int receiver, int argument) {
        if (i.getOpcode() != op || !(i instanceof Instruction35c)) return false;
        Instruction35c c = (Instruction35c)i;
        return c.getRegisterCount() == 2 && c.getRegisterC() == receiver && c.getRegisterD() == argument
                && signature.equals(c.getReference().toString());
    }

    private static boolean flag(Instruction i, int value) {
        return i.getOpcode() == Opcode.CONST_4 && ((Instruction11n)i).getRegisterA() == 0
                && ((Instruction11n)i).getNarrowLiteral() == value;
    }

    static void patch(MutableMethodImplementation code) {
        if (code == null || code.getRegisterCount() != 9 || code.getInstructions().size() < 10)
            throw new IllegalStateException("Unexpected MX list method");
        List<? extends Instruction> ins = code.getInstructions();
        int end = ins.size() - 1;
        boolean installed = flag(ins.get(2), 1) && call(ins.get(3), Opcode.INVOKE_VIRTUAL, FIT, 8, 0);
        int index = installed ? 4 : 2;
        if (ins.get(0).getOpcode() != Opcode.NEW_INSTANCE
                || ((Instruction21c)ins.get(0)).getRegisterA() != 8
                || !ROOT.equals(((Instruction21c)ins.get(0)).getReference().toString())
                || !call(ins.get(1), Opcode.INVOKE_DIRECT, ROOT + "-><init>(Landroid/content/Context;)V", 8, 7)
                || !flag(ins.get(index), 0)
                || !call(ins.get(index + 1), Opcode.INVOKE_VIRTUAL, "Landroid/view/ViewGroup;->setClipChildren(Z)V", 8, 0)
                || !call(ins.get(index + 2), Opcode.INVOKE_VIRTUAL, "Landroid/view/ViewGroup;->setClipToPadding(Z)V", 8, 0)
                || !call(ins.get(end - 1), Opcode.INVOKE_VIRTUAL, "Landroidx/appcompat/app/e;->setContentView(Landroid/view/View;)V", 7, 8)
                || ins.get(end).getOpcode() != Opcode.RETURN_VOID)
            throw new IllegalStateException("Unexpected MX list container");
        if (installed) return;
        // v8 is the root shared by list_pro and list_pro_no_drawer. v0 is immediately
        // overwritten by the original const/4. No new register or runtime class is needed.
        code.addInstruction(2, new BuilderInstruction11n(Opcode.CONST_4, 0, 1));
        code.addInstruction(3, new BuilderInstruction35c(Opcode.INVOKE_VIRTUAL, 2, 8, 0, 0, 0, 0,
                new ImmutableMethodReference("Landroid/view/View;", "setFitsSystemWindows",
                        Collections.singletonList("Z"), "V")));
    }

    @Override public Unit invoke(BytecodePatchContext context) {
        if (!"com.mxtech.videoplayer.pro".equals(context.getPackageMetadata().getPackageName())
                || !"1.93.4".equals(context.getPackageMetadata().getVersionName())
                || !"2001002584".equals(context.getPackageMetadata().getVersionCode()))
            throw new IllegalStateException("MX Player Pro 1.93.4 (2001002584) required");
        for (MutableMethod method : context.mutableClassDefBy(OWNER).getMethods()) {
            if ("setContentView".equals(method.getName()) && "V".equals(method.getReturnType())
                    && method.getParameterTypes().size() == 1 && "I".contentEquals(method.getParameterTypes().get(0))) {
                patch(method.getImplementation());
                return Unit.INSTANCE;
            }
        }
        throw new IllegalStateException("MX list screen missing");
    }
}

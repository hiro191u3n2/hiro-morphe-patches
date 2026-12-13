package app.hiro.tiktokfeed4813.patches;

import app.morphe.patcher.patch.AppTarget;
import app.morphe.patcher.patch.BytecodePatch;
import app.morphe.patcher.patch.BytecodePatchContext;
import app.morphe.patcher.patch.Compatibility;
import app.morphe.patcher.patch.FormFactor;
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11n;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction22s;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction;
import java.util.Collections;
import java.util.List;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;

/** Keep feed elements on their normal render path for the entire gesture. */
public final class ScrollLayersPatch implements Function1<BytecodePatchContext,Unit> {
    static final String DELEGATE = "Lcom/ss/android/ugc/aweme/feed/perf/hwlayer/ScrollHardwareLayerDelegateKt;";
    static final String REGISTER = DELEGATE + "->LIZ(Lcom/ss/android/ugc/feed/platform/cell/BaseCellSlotComponent;"
            + "Lcom/ss/android/ugc/aweme/feed/adapter/VideoViewModel;Landroid/view/View;II)V";
    static final String PAGER = "Lcom/ss/android/ugc/aweme/common/widget/VerticalViewPager;";
    static final String SET_SWIPE = PAGER + "->setIsDownGradeViewOpt1Open(Z)V";
    static final String BAR = "Lapp/morphe/extension/tiktok/feed/SeeThroughBottomBar;";
    static final String COLLAPSE = BAR + "->collapseAllowed()Z";
    static final String PKG = "com.zhiliaoapp.musically";
    public static final BytecodePatch STABLE_SCROLL = make();
    private final boolean finish;
    private ScrollLayersPatch(boolean finish) { this.finish = finish; }

    private static BytecodePatch make() {
        Compatibility target = new Compatibility(PKG,"TikTok",null,null,(Integer)null,null,
                Collections.singletonList(new AppTarget("48.1.3",null,false,23,null)), FormFactor.MOBILE);
        return new BytecodePatch("スクロール中の文字とアイコンの描画を安定させる（TikTok 48.1.3）",
                "TikTok 48.1.3でスワイプ中に投稿者名、説明、右側のアイコンを一時的に消す処理と描画の切り替えを抑えます。対応するMetraの透過バーでは下の余白を維持するため、動画がタブの裏まで広がらない場合があります。",
                true, Collections.singletonList(target), Collections.emptySet(), Collections.emptySet(),
                Collections.emptyList(), new ScrollLayersPatch(false), new ScrollLayersPatch(true), null, null);
    }

    static boolean ref(Instruction i, Opcode op, String name) {
        return i.getOpcode() == op && i instanceof ReferenceInstruction
                && name.equals(((ReferenceInstruction)i).getReference().toString());
    }

    static boolean pair(Instruction i, Opcode op, int a, int b) {
        return i.getOpcode() == op && i instanceof TwoRegisterInstruction
                && ((TwoRegisterInstruction)i).getRegisterA() == a && ((TwoRegisterInstruction)i).getRegisterB() == b;
    }

    static boolean literal(Instruction i, int value) {
        return i instanceof NarrowLiteralInstruction && ((NarrowLiteralInstruction)i).getNarrowLiteral() == value;
    }

    static void stabilize(MutableMethodImplementation impl) {
        if (impl == null || impl.getRegisterCount() != 13)
            throw new IllegalStateException("Unexpected feed delegate registers");
        List<? extends Instruction> ops = impl.getInstructions();
        if (ops.size() < 30 || !ref(ops.get(0), Opcode.SGET_OBJECT, "LX/06lU;->LIZ:LX/0302;")
                || !pair(ops.get(6), Opcode.AND_INT_2ADDR, 12, 0))
            throw new IllegalStateException("Unexpected feed delegate flags");
        boolean applied = pair(ops.get(7), Opcode.AND_INT_LIT16, 12, 12) && literal(ops.get(7), -256);
        int at = applied ? 8 : 7;
        Instruction gate = ops.get(at);
        if (gate.getOpcode()!=Opcode.IF_EQZ || ((OneRegisterInstruction)gate).getRegisterA()!=12
                || !ref(ops.get(at+17), Opcode.INVOKE_VIRTUAL,"Landroid/view/View;->findViewById(I)Landroid/view/View;")
                || !ref(ops.get(at+21), Opcode.NEW_INSTANCE,"LX/0DIl;"))
            throw new IllegalStateException("Unexpected feed delegate target");
        int offset = ((OffsetInstruction)gate).getCodeOffset();
        int dst = at;
        while (offset > 0 && dst < ops.size()) offset -= ops.get(dst++).getCodeUnits();
        if (offset != 0 || dst >= ops.size() || ops.get(dst).getOpcode() != Opcode.RETURN_VOID)
            throw new IllegalStateException("Unknown feed delegate exit");
        // Caption, author, comments, share, like, favorite, music and avatar are
        // bits 0..7 of the registration mask. Preserve all other flags.
        if (!applied) impl.addInstruction(at, new BuilderInstruction22s(Opcode.AND_INT_LIT16,12,12,-256));
    }

    static void keepSwipeContent(MutableMethodImplementation impl) {
        if (impl == null || impl.getRegisterCount() != 2)
            throw new IllegalStateException("Unexpected pager registers");
        List<? extends Instruction> ops = impl.getInstructions();
        int start = ops.size() == 3 ? 1 : 0;
        if (ops.size() != 2 + start || !ref(ops.get(start),Opcode.IPUT_BOOLEAN,PAGER+"->LLLL:Z")
                || !pair(ops.get(start),Opcode.IPUT_BOOLEAN,1,0) || ops.get(start+1).getOpcode() != Opcode.RETURN_VOID)
            throw new IllegalStateException("Unexpected swipe UI setting");
        if (start == 1) {
            if (ops.get(0).getOpcode() != Opcode.CONST_4 || !literal(ops.get(0),0)
                    || ((OneRegisterInstruction)ops.get(0)).getRegisterA() != 1)
                throw new IllegalStateException("Unexpected swipe UI flag");
            return;
        }
        // Disable only the paired pagination callbacks that hide and restore
        // the current cell mid-swipe. Do not force any View to be visible.
        impl.addInstruction(0,new BuilderInstruction11n(Opcode.CONST_4,1,0));
    }

    // Metra 0.11.0 tests both a permanent and a per-page refusal flag.
    // Keep both reads and both false branches intact. Only change the final
    // success literal in the known eight-instruction implementation.
    static boolean reserveBar(MutableMethodImplementation impl) {
        if (impl == null || impl.getRegisterCount() != 1) return false;
        List<? extends Instruction> ops = impl.getInstructions();
        if (ops.size() != 8 || !ref(ops.get(0), Opcode.SGET_BOOLEAN, BAR+"->collapseRefused:Z")
                || !ref(ops.get(2), Opcode.SGET_BOOLEAN, BAR+"->settledRefused:Z")
                || ops.get(1).getOpcode()!=Opcode.IF_NEZ || ((OffsetInstruction)ops.get(1)).getCodeOffset()!=8
                || ops.get(3).getOpcode()!=Opcode.IF_NEZ || ((OffsetInstruction)ops.get(3)).getCodeOffset()!=4
                || ops.get(4).getOpcode()!=Opcode.CONST_4 || ops.get(5).getOpcode()!=Opcode.RETURN
                || ops.get(6).getOpcode()!=Opcode.CONST_4 || !literal(ops.get(6),0)
                || ops.get(7).getOpcode()!=Opcode.RETURN) return false;
        for (Instruction op : ops) {
            if (!(op instanceof OneRegisterInstruction) || ((OneRegisterInstruction)op).getRegisterA()!=0) return false;
        }
        if (literal(ops.get(4),0)) return true;
        if (!literal(ops.get(4),1)) return false;
        impl.replaceInstruction(4,new BuilderInstruction11n(Opcode.CONST_4,0,0));
        return true;
    }

    @Override public Unit invoke(BytecodePatchContext context) {
        if (finish) {
            MutableClass bar = context.mutableClassDefByOrNull(BAR);
            if (bar != null) for (MutableMethod method : bar.getMethods()) {
                if (COLLAPSE.equals(method.toString())) reserveBar(method.getImplementation());
            }
            return Unit.INSTANCE;
        }
        if (!PKG.equals(context.getPackageMetadata().getPackageName())
                || !"48.1.3".equals(context.getPackageMetadata().getVersionName()))
            throw new IllegalStateException("TikTok 48.1.3 required");
        boolean setterFound = false;
        for (MutableMethod method : context.mutableClassDefBy(PAGER).getMethods()) {
            if (SET_SWIPE.equals(method.toString())) {
                keepSwipeContent(method.getImplementation());
                setterFound = true;
            }
        }
        if (!setterFound) throw new IllegalStateException("TikTok swipe UI setter missing");
        for (MutableMethod method : context.mutableClassDefBy(DELEGATE).getMethods()) {
            if (REGISTER.equals(method.toString())) {
                stabilize(method.getImplementation());
                return Unit.INSTANCE;
            }
        }
        throw new IllegalStateException("TikTok scroll delegate missing");
    }
}

package app.hiro.mxplay.patches;

import app.morphe.patcher.patch.BytecodePatchContext;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.*;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c;
import com.android.tools.smali.dexlib2.immutable.reference.*;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static app.hiro.mxplay.patches.MxPlaybackPatch.*;

/** Only the routine position callback and the formatted seek overlay in 1.93.4. */
public final class OverlayHooks {
    private OverlayHooks() {}
    private static final String SUB = "Lcom/mxtech/videoplayer/subtitle/SubView;";
    private static final String LIST = "Ljava/util/ArrayList;";
    private static final String TEXT = "Landroid/text/SpannableStringBuilder;";
    private static final String OBJ = "Ljava/lang/Object;";

    public static void apply(BytecodePatchContext ctx, String ext) {
        subtitles(ctx);
        seekLabel(ctx, ext);
    }

    private static void subtitles(BytecodePatchContext ctx) {
        // In f(IIZZ), forced updates can clear old subtitles even with zero tracks.
        // Only t5 passes the literal zero for both mode and force, with no result consumed.
        MutableMethodImplementation m = body(ctx, A, "t5(IZ)V");
        List<BuilderInstruction> ops = m.getInstructions();
        int start = unique(m, SUB+"->z:I");
        int tick = unique(m, SUB+"->f(IIZZ)Z");
        check(m.getRegisterCount()==9 && start==7 && tick==13 && ops.size()==15
                && ref(ops.get(4)).equals(A+"->c1:"+SUB) && ((TwoRegisterInstruction)ops.get(4)).getRegisterA()==0
                && ops.get(1).getOpcode()==Opcode.CONST_4 && ((OneRegisterInstruction)ops.get(1)).getRegisterA()==1
                && ((NarrowLiteralInstruction)ops.get(1)).getNarrowLiteral()==0
                && ops.get(6).getOpcode()==Opcode.IF_NEZ && ops.get(7).getOpcode()==Opcode.IGET
                && ((TwoRegisterInstruction)ops.get(7)).getRegisterA()==2 && ((TwoRegisterInstruction)ops.get(7)).getRegisterB()==0
                && ops.get(14).getOpcode()==Opcode.RETURN_VOID && ops.get(tick).getOpcode()==Opcode.INVOKE_VIRTUAL, "normal subtitle tick");
        Instruction35c invoke = (Instruction35c)ops.get(tick);
        check(invoke.getRegisterCount()==5 && invoke.getRegisterC()==0 && invoke.getRegisterD()==7
                && invoke.getRegisterE()==1 && invoke.getRegisterF()==1 && invoke.getRegisterG()==8, "normal subtitle flags");
        MutableMethodImplementation f = body(ctx, SUB, "f(IIZZ)Z");
        check(unique(f,SUB+"->k:"+LIST)==4 && unique(f,"Lcom/mxtech/videoplayer/subtitle/SubView$a;->u1()I")>0, "subtitle source");
        Label done = m.newLabelForIndex(tick + 1);
        m.addInstruction(start++,new BuilderInstruction22c(Opcode.IGET_OBJECT,2,0,new ImmutableFieldReference(SUB,"k",LIST)));
        m.addInstruction(start++,new BuilderInstruction35c(Opcode.INVOKE_VIRTUAL,1,2,0,0,0,0,
                new ImmutableMethodReference(LIST,"isEmpty",Collections.emptyList(),"Z")));
        m.addInstruction(start++,new BuilderInstruction11x(Opcode.MOVE_RESULT,2));
        m.addInstruction(start,new BuilderInstruction21t(Opcode.IF_NEZ,2,done));
    }

    private static void seekLabel(BytecodePatchContext ctx, String ext) {
        MutableMethodImplementation m = body(ctx,A,"S4(IILcom/mxtech/videoplayer/ActivityScreen$G;)V");
        List<BuilderInstruction> ops = m.getInstructions();
        int init = unique(m,TEXT+"-><init>()V");
        check(m.getRegisterCount()==10 && init==3 && unique(m,A+"->B1(Ljava/lang/CharSequence;)V")==ops.size()-2
                && ops.get(2).getOpcode()==Opcode.NEW_INSTANCE && ((OneRegisterInstruction)ops.get(2)).getRegisterA()==0
                && ops.get(ops.size()-1).getOpcode()==Opcode.RETURN_VOID, "seek label builder");
        for (int i=0;i<2;i++) {
            check(ops.get(i).getOpcode()==Opcode.DIV_INT_LIT16 && ((NarrowLiteralInstruction)ops.get(i)).getNarrowLiteral()==1000
                    && ((TwoRegisterInstruction)ops.get(i)).getRegisterA()==7+i && ((TwoRegisterInstruction)ops.get(i)).getRegisterB()==7+i,
                    "seek time unit");
        }
        MutableMethodImplementation show = body(ctx,A,"X4(Ljava/lang/CharSequence;Landroid/graphics/drawable/Drawable;ZZ)V");
        check(unique(show,H+"->removeMessages(I)V")==2 && ((NarrowLiteralInstruction)show.getInstructions().get(1)).getNarrowLiteral()==4,
                "seek label timer");
        Label done = m.newLabelForIndex(ops.size()-1);
        m.addInstruction(init+1,call(ext,"remember","V",0,0,OBJ));
        m.addInstruction(2,new BuilderInstruction35c(Opcode.INVOKE_STATIC,4,6,7,8,9,0,
                new ImmutableMethodReference(ext,"reuse",Arrays.asList(A,"I","I",OBJ),"Z")));
        m.addInstruction(3,new BuilderInstruction11x(Opcode.MOVE_RESULT,0));
        m.addInstruction(4,new BuilderInstruction21t(Opcode.IF_NEZ,0,done));
    }
}

package app.hiro.mxplay.patches;

import app.morphe.patcher.patch.BytecodePatchContext;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.*;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c;
import com.android.tools.smali.dexlib2.immutable.reference.*;
import java.util.Collections;
import java.util.List;
import static app.hiro.mxplay.patches.MxPlaybackPatch.*;

/** Only update the computed Fit/Crop sizes, not the source Surface, custom aspect or pinch bounds. */
public final class FitHooks {
    private FitHooks() {}
    private static final String ZOOM = "LBH0;";

    public static void apply(BytecodePatchContext ctx, String ext) {
        zoom(body(ctx,A,"O5()V"),ext);
        pending(body(ctx,A,"J0(II)V"),body(ctx,A,"handleMessage(Landroid/os/Message;)Z"),ext);
    }

    static void zoom(MutableMethodImplementation m,String ext) {
        int at=unique(m,ZOOM+"->a()V");
        List<BuilderInstruction> op=m.getInstructions();
        check(m.getRegisterCount()==14 && at>=8 && op.get(at).getOpcode()==Opcode.INVOKE_VIRTUAL
                && ((Instruction35c)op.get(at)).getRegisterC()==0
                && ref(op.get(at-1)).equals(ZOOM+"->y:D") && op.get(at-1).getOpcode()==Opcode.IPUT_WIDE
                && op.get(at-2).getOpcode()==Opcode.IF_GEZ && ((OneRegisterInstruction)op.get(at-2)).getRegisterA()==5
                && ((BuilderInstruction21t)op.get(at-2)).getTarget().getLocation().getIndex()==at
                && ref(op.get(at-4)).equals(ZOOM+"->q:D"),"zoom bounds");
        for(String name:new String[]{"n","p","q","r"}) {
            int writes=0;
            for(int i=0;i<at;i++) {
                BuilderInstruction x=op.get(i);
                if(x.getOpcode()==Opcode.IPUT_WIDE && ref(x).equals(ZOOM+"->"+name+":D")
                        && ((TwoRegisterInstruction)x).getRegisterB()==0) writes++;
            }
            check(writes==2,"fit/crop branch "+name);
        }
        // Insert after all valid-size calculations. Original early exits, including
        // invalid content or viewport, still target the original Zoom.a() call.
        // Both paths through the final max-zoom clamp enter this block.
        Label done=m.newLabelForIndex(at);
        int next=at;
        m.addInstruction(next++,call(ext,"active","Z",13,0,A));
        m.replaceInstruction(at-2,new BuilderInstruction21t(Opcode.IF_GEZ,5,m.newLabelForIndex(at)));
        m.addInstruction(next++,new BuilderInstruction11x(Opcode.MOVE_RESULT,3));
        m.addInstruction(next++,new BuilderInstruction21t(Opcode.IF_EQZ,3,done));
        ImmutableMethodReference pixel=new ImmutableMethodReference(ext,"pixel",Collections.singletonList("D"),"D");
        for(String name:new String[]{"n","p","q","r"}) {
            ImmutableFieldReference field=new ImmutableFieldReference(ZOOM,name,"D");
            m.addInstruction(next++,new BuilderInstruction22c(Opcode.IGET_WIDE,1,0,field));
            m.addInstruction(next++,new BuilderInstruction35c(Opcode.INVOKE_STATIC,2,1,2,0,0,0,pixel));
            m.addInstruction(next++,new BuilderInstruction11x(Opcode.MOVE_RESULT_WIDE,1));
            m.addInstruction(next++,new BuilderInstruction22c(Opcode.IPUT_WIDE,1,0,field));
        }
        check(done.getLocation().getIndex()==next && ref(op.get(next)).equals(ZOOM+"->a()V"),"fit target");
    }

    static void pending(MutableMethodImplementation m,MutableMethodImplementation handler,String ext) {
        int delayed=unique(m,A+"->o2:I");
        int queued=unique(m,H+"->sendEmptyMessageAtTime(IJ)Z");
        int has=unique(m,H+"->hasMessages(I)Z");
        List<BuilderInstruction> op=m.getInstructions();
        int read=unique(handler,A+"->o2:I");
        check(m.getRegisterCount()==11 && delayed==queued+1 && has>1
            && ref(op.get(has-2)).equals(A+"->b0:"+H)
            && op.get(has-1).getOpcode()==Opcode.CONST_4
            && ((NarrowLiteralInstruction)op.get(has-1)).getNarrowLiteral()==5
            && op.get(delayed).getOpcode()==Opcode.IPUT
            && ref(op.get(delayed+1)).equals(A+"->p2:I")
            && op.get(delayed+2).getOpcode()==Opcode.RETURN_VOID
            && op.get(delayed+3).getOpcode()==Opcode.IPUT_WIDE
            && ref(op.get(delayed+3)).equals(A+"->n2:J")
            && ((TwoRegisterInstruction)op.get(delayed+3)).getRegisterB()==8
            && ref(op.get(delayed+4)).equals("Landroid/widget/RelativeLayout$LayoutParams;->width:I")
            && ref(handler.getInstructions().get(read+1)).equals(A+"->p2:I")
            && ref(handler.getInstructions().get(read+2)).equals(A+"->J0(II)V"),"queued resize");
        // All immediate commits pass this point. The original queued path still returns above it.
        m.addInstruction(delayed+4,call(ext,"applied","V",8,0,A));
    }
}

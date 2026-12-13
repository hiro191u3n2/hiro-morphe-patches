package app.hiro.mxplay.patches;

import static app.hiro.mxplay.patches.MxPlaybackPatch.*;
import app.morphe.patcher.patch.BytecodePatchContext;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.*;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.Collections;
import java.util.List;

final class SeekHooks {
    private static final String BAR = "Lcom/mxtech/videoplayer/menu/widget/BookmarkSeekBar;";
    private static final String MOTION = "Landroid/view/MotionEvent;";
    private static final String PLAYER = "Lcom/mxtech/videoplayer/l;";

    private static void clearOnEntry(BytecodePatchContext ctx,String ext,String sig,int words) {
        MutableMethodImplementation m=body(ctx,A,sig);
        int self=m.getRegisterCount()-words;
        check(self>=0 && self<16,"invalidate seek "+sig);
        m.addInstruction(0,call(ext,"clear","V",self,0,A));
    }

    public static void apply(BytecodePatchContext ctx,String ext) {
        String base=A+"->s4(I)V";
        // Confirm that the stock final path uses SeekBar progress and the configured seek mode.
        MutableMethodImplementation b=body(ctx,A,"b3(Z)Z");
        int read=unique(b,"Landroid/widget/ProgressBar;->getProgress()I");
        int mode=unique(b,PLAYER+"->R()I");
        check(read<mode && mode<unique(b,PLAYER+"->y0(II)V"),"slider commit");
        redirect(body(ctx,A,"w3(Landroid/view/View;Landroid/view/MotionEvent;I)V"),base,ext,"preview","V",A,"I");
        redirect(body(ctx,A,"K4(II)Z"),base,ext,"preview","V",A,"I");
        redirect(body(ctx,A,"onProgressChanged(Landroid/widget/SeekBar;IZ)V"),base,ext,"slider","V",A,"I");
        redirect(body(ctx,A,"onStopTrackingTouch(Landroid/widget/SeekBar;)V"),A+"->b3(Z)Z",ext,"finish","Z",A,"Z");

        MutableMethodImplementation done=body(ctx,A,"K()V");
        int t=unique(done,A+"->t5(IZ)V");
        int self=done.getRegisterCount()-1;
        check(self>=0 && self<16 && t>=1 && done.getInstructions().get(t).getOpcode()==Opcode.INVOKE_VIRTUAL,
                "seek acknowledgement");
        done.addInstruction(t+1,call(ext,"complete","V",self,0,A));
        clearOnEntry(ctx,ext,"b3(Z)Z",2);
        clearOnEntry(ctx,ext,"onStartTrackingTouch(Landroid/widget/SeekBar;)V",2);
        clearOnEntry(ctx,ext,"D4("+PLAYER+")V",2);
        clearOnEntry(ctx,ext,"onNewIntent(Landroid/content/Intent;)V",2);
        clearOnEntry(ctx,ext,"onPause()V",1);
        clearOnEntry(ctx,ext,"onDestroy()V",1);

        // At this point v0 contains the dot listener (ActivityScreen). Both it and
        // p1 (v12) are non-null, and v1 will not be read until overwritten by getY().
        MutableMethodImplementation touch=body(ctx,BAR,"onTouchEvent("+MOTION+")Z");
        List<BuilderInstruction> ops=touch.getInstructions();
        check(touch.getRegisterCount()==13 && ref(ops.get(0)).equals(BAR+"->y:"+BAR.substring(0,BAR.length()-1)+"$a;")
              && ((TwoRegisterInstruction)ops.get(0)).getRegisterA()==0
              && ops.get(1).getOpcode()==Opcode.IF_EQZ && ops.get(2).getOpcode()==Opcode.IF_EQZ
              && ((OneRegisterInstruction)ops.get(2)).getRegisterA()==12
              && ref(ops.get(3)).equals(MOTION+"->getX()F")
              && ref(ops.get(5)).equals(MOTION+"->getY()F")
              && ((OneRegisterInstruction)ops.get(6)).getRegisterA()==1,"slider cancel");
        touch.addInstruction(3,new BuilderInstruction35c(Opcode.INVOKE_VIRTUAL,1,12,0,0,0,0,
            new ImmutableMethodReference(MOTION,"getActionMasked",Collections.emptyList(),"I")));
        touch.addInstruction(4,new BuilderInstruction11x(Opcode.MOVE_RESULT,1));
        touch.addInstruction(5,call(ext,"touch","V",0,1,"Ljava/lang/Object;","I"));
    }
}

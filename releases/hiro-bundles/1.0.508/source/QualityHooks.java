package app.hiro.mxplay.patches;
import static app.hiro.mxplay.patches.MxPlaybackPatch.*;
import app.morphe.patcher.patch.BytecodePatchContext;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.*;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c;

final class QualityHooks {
    private static final String SURFACE="Landroid/view/Surface;";
    static void apply(BytecodePatchContext ctx,String ext) {
        EntryHooks.apply(ctx,ext);
        MutableMethodImplementation m=body(ctx,F,"l0(Landroid/view/SurfaceHolder;Landroid/view/Display;I)Z");
        int k=unique(m,"Landroid/view/SurfaceHolder;->getSurface()"+SURFACE);
        BuilderInstruction target=m.getInstructions().get(k+3);
        check(m.getRegisterCount()==7 && m.getInstructions().get(k+1).getOpcode()==Opcode.MOVE_RESULT_OBJECT &&
                ((OneRegisterInstruction)m.getInstructions().get(k+1)).getRegisterA()==5 &&
                ref(target).equals(F+"->setSurface("+SURFACE+"DI)Z") && target instanceof Instruction35c &&
                ((Instruction35c)target).getRegisterC()==3 && ((Instruction35c)target).getRegisterD()==5,"surface argument");
        // Only the synchronous, deliberately requested switch can substitute an input.
        // The holder and return value remain MX's, including its own fallback logic.
        m.addInstruction(k+2,call(ext,"select",SURFACE,3,5,F,SURFACE));
        m.addInstruction(k+3,new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT,5));
        m.addInstruction(0,call(ext,"binding","V",3,0,F));
        insert(ctx,F,"close()V",ext,"closed",1);
        invalidateOnSeek(body(ctx,F,"J(III)V"),body(ctx,F,"handleMessage("+M+")Z"),ext);
        // MX reports state 5 after starting the native player. The entry pair
        // copies p0/p1 to low registers without changing either argument.
        MutableMethodImplementation play=body(ctx,A,"R0(III)V");
        BuilderInstruction first=play.getInstructions().get(0),second=play.getInstructions().get(1);
        check(play.getRegisterCount()==28 && first.getOpcode()==Opcode.MOVE_OBJECT_FROM16 &&
            second.getOpcode()==Opcode.MOVE_FROM16 &&
            ((TwoRegisterInstruction)first).getRegisterA()==1 && ((TwoRegisterInstruction)first).getRegisterB()==24 &&
            ((TwoRegisterInstruction)second).getRegisterA()==2 && ((TwoRegisterInstruction)second).getRegisterB()==25,
            "playback state");
        play.addInstruction(2,call(ext,"playback","V",1,2,A,"I"));
        MutableMethodImplementation focus=body(ctx,A,"onWindowFocusChanged(Z)V");
        check(focus.getRegisterCount()==4,"focus transition");
        focus.addInstruction(0,call(ext,"focus","V",2,3,A,"Z"));
        insert(ctx,A,"onResume()V",ext,"resume",1);
        insert(ctx,A,"onPause()V",ext,"pause",1);
        insert(ctx,A,"surfaceChanged(Landroid/view/SurfaceHolder;III)V",ext,"request",5);
        insert(ctx,A,"O(II)V",ext,"request",3);
        insert(ctx,A,"onStop()V",ext,"stop",1);
        insert(ctx,A,"onDestroy()V",ext,"stop",1);
        insert(ctx,F,"m0()V",ext,"state",1);
        MutableMethodImplementation speed=body(ctx,F,"L(D)V");
        int speedSet=unique(speed,F+"->setSpeed_(D)V");
        check(speed.getRegisterCount()==6,"speed event");
        speed.addInstruction(speedSet+1,call(ext,"state","V",3,0,F));
    }
    static void invalidateOnSeek(MutableMethodImplementation request,MutableMethodImplementation callback,String ext) {
        int send=unique(request,F+"->_seekTo(II)V");
        BuilderInstruction nativeCall=request.getInstructions().get(send);
        check(request.getRegisterCount()==4 && nativeCall.getOpcode()==Opcode.INVOKE_DIRECT &&
            nativeCall instanceof Instruction35c && ((Instruction35c)nativeCall).getRegisterCount()==3 &&
            ((Instruction35c)nativeCall).getRegisterC()==0 && ((Instruction35c)nativeCall).getRegisterD()==1 &&
            ((Instruction35c)nativeCall).getRegisterE()==3 &&
            ref(request.getInstructions().get(send+1)).equals(F+"->x:I"),"native seek arguments");
        int reset=unique(callback,F+"->x:I");
        int ack=unique(callback,"Lcom/mxtech/media/a$a;->v()V");
        int self=callback.getRegisterCount()-2;
        BuilderInstruction write=callback.getInstructions().get(reset);
        BuilderInstruction clear=callback.getInstructions().get(reset-1);
        check(self==11 && write.getOpcode()==Opcode.IPUT && ((TwoRegisterInstruction)write).getRegisterB()==self &&
            ((TwoRegisterInstruction)write).getRegisterA()==self+1 && clear.getOpcode()==Opcode.CONST_4 &&
            ((NarrowLiteralInstruction)clear).getNarrowLiteral()==-1 && ((OneRegisterInstruction)clear).getRegisterA()==self+1 &&
            (ack==reset+3 || (ack==reset+4 && ref(callback.getInstructions().get(reset+1)).equals(
                R+"PerfInfo;->complete("+F+")V"))) && callback.getInstructions().get(ack).getOpcode()==Opcode.INVOKE_INTERFACE,
            "seek acknowledgement");
        // Entry covers both branches of MX's position clamp. Invalidate again at
        // completion to discard pre-seek buffers that arrived while seeking.
        // Leave the gap from the x reset to the listener intact for PerfInfo.
        request.addInstruction(0,call(ext,"seeking","V",0,0,F));
        callback.addInstruction(reset,call(ext,"seeking","V",self,0,F));
    }
    static void insert(BytecodePatchContext ctx,String type,String sig,String ext,String name,int words) {
        MutableMethodImplementation m=body(ctx,type,sig);
        int self=m.getRegisterCount()-words;
        check(self>=0 && self<16,"instance "+sig);
        m.addInstruction(0,call(ext,name,"V",self,0,type));
    }
}

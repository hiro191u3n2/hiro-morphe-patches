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
        // Only the synchronous, user-requested switch can substitute an input.
        // The holder and return value remain MX's, including its own fallback logic.
        m.addInstruction(k+2,call(ext,"select",SURFACE,3,5,F,SURFACE));
        m.addInstruction(k+3,new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT,5));
        m.addInstruction(0,call(ext,"binding","V",3,0,F));
        insert(ctx,F,"close()V",ext,"closed",1);
        insert(ctx,A,"onStop()V",ext,"stop",1);
        insert(ctx,A,"onDestroy()V",ext,"stop",1);
        insert(ctx,F,"m0()V",ext,"state",1);
        MutableMethodImplementation speed=body(ctx,F,"L(D)V");
        int speedSet=unique(speed,F+"->setSpeed_(D)V");
        check(speed.getRegisterCount()==6,"speed event");
        speed.addInstruction(speedSet+1,call(ext,"state","V",3,0,F));
    }
    static void insert(BytecodePatchContext ctx,String type,String sig,String ext,String name,int words) {
        MutableMethodImplementation m=body(ctx,type,sig);
        int self=m.getRegisterCount()-words;
        check(self>=0 && self<16,"instance "+sig);
        m.addInstruction(0,call(ext,name,"V",self,0,type));
    }
}

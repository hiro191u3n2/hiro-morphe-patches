package app.hiro.mxplay.patches;

import app.morphe.patcher.patch.BytecodePatchContext;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c;

import static app.hiro.mxplay.patches.MxPlaybackPatch.*;

public final class DisplayHooks {
    private static void after(MutableMethodImplementation method, String target, Opcode opcode,
                              String ext, String name, int args) {
        int index = unique(method, F + "->" + target);
        Instruction ins = method.getInstructions().get(index);
        int player = method.getRegisterCount() - args;
        check(player >= 0 && player < 16 && ins.getOpcode() == opcode && ins instanceof Instruction35c
              && ((Instruction35c)ins).getRegisterC() == player, "display transition " + target);
        method.addInstruction(index+1, call(ext, name, "V", player, 0, F));
    }

    public static void apply(BytecodePatchContext ctx, String ext) {
        // MX calls m0() before _start() as well as on pause/close/end/error. Only clear here.
        MutableMethodImplementation state = body(ctx, F, "m0()V");
        int player = state.getRegisterCount() - 1;
        check(player >= 0 && player < 16 && unique(state,F+"->p:Landroid/view/SurfaceHolder;") >= 0
            && unique(state,"Landroid/view/SurfaceHolder;->setKeepScreenOn(Z)V") > 0,"display lifecycle");
        state.addInstruction(0, call(ext,"idle","V",player,0,F));

        MutableMethodImplementation start = body(ctx, F, "start()V");
        check(unique(start,F+"->m0()V") < unique(start,F+"->_start()V"),"native start sequence");
        after(start,"_start()V",Opcode.INVOKE_DIRECT,ext,"sync",1);
        MutableMethodImplementation surface = body(ctx, F, "l0(Landroid/view/SurfaceHolder;Landroid/view/Display;I)Z");
        check(unique(surface,F+"->p:Landroid/view/SurfaceHolder;") < unique(surface,F+"->m0()V"),"surface binding");
        after(surface,"m0()V",Opcode.INVOKE_VIRTUAL,ext,"sync",4);

        after(body(ctx,F,"L(D)V"),"setSpeed_(D)V",Opcode.INVOKE_DIRECT,ext,"ready",3);
        MutableMethodImplementation message = body(ctx,F,"handleMessage(Landroid/os/Message;)Z");
        after(message,"X()V",Opcode.INVOKE_VIRTUAL,ext,"ready",2);
        int size = unique(message,F+"->y:Z");
        player = message.getRegisterCount() - 2;
        check(message.getInstructions().get(size).getOpcode() == Opcode.IPUT_BOOLEAN
              && size < unique(message,"Lcom/mxtech/media/a$a;->q(II)V"),"video size event");
        message.addInstruction(size+1,call(ext,"ready","V",player,0,F));
    }
}

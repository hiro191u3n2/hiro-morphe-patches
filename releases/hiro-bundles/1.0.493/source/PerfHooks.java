package app.hiro.mxplay.patches;

import static app.hiro.mxplay.patches.MxPlaybackPatch.*;
import app.morphe.patcher.patch.BytecodePatchContext;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.*;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.*;
import java.util.Arrays;

public final class PerfHooks {
    private static final String OBJ = "Ljava/lang/Object;";
    private static final String TV = "LTv;";
    private static final String CHAR = "Ljava/lang/CharSequence;";
    private static final String TABLE = TV + "->e(Landroid/net/Uri;LwK;LxK;ILAK;LSW;I)V";

    private static BuilderInstruction35c row(int table, boolean heading) {
        return new BuilderInstruction35c(Opcode.INVOKE_VIRTUAL,4,table,1,3,4,0,
            new ImmutableMethodReference(TV, heading ? "a" : "c", Arrays.asList(S, heading ? "I" : CHAR, "Z"),"I"));
    }

    /** Both Properties implementations end with the same metadata call, followed by goto/return.
     *  Keep its table receiver (v0 or v2), reuse dead locals and leave existing branch labels intact. */
    private static void properties(MutableMethodImplementation m,String ext,int table) {
        int k = unique(m,TABLE);
        BuilderInstruction at = m.getInstructions().get(k);
        check(at.getOpcode()==Opcode.INVOKE_VIRTUAL_RANGE && ((RegisterRangeInstruction)at).getStartRegister()==table
            && ((RegisterRangeInstruction)at).getRegisterCount()==8 && m.getRegisterCount()==11, "properties registers");
        Opcode next = m.getInstructions().get(k+1).getOpcode();
        check(next==Opcode.GOTO || next==Opcode.RETURN_VOID, "properties tail");
        Label done = m.newLabelForIndex(k+1);
        int i = k+1;
        m.addInstruction(i++,call(ext,"snapshot","["+S,table+5,table+3,OBJ,OBJ));
        m.addInstruction(i++,new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT,6));
        m.addInstruction(i++,new BuilderInstruction21t(Opcode.IF_EQZ,6,done));
        m.addInstruction(i++,new BuilderInstruction21c(Opcode.CONST_STRING,1,new ImmutableStringReference("再生診断")));
        m.addInstruction(i++,new BuilderInstruction11n(Opcode.CONST_4,3,-1));
        m.addInstruction(i++,new BuilderInstruction11n(Opcode.CONST_4,4,1));
        m.addInstruction(i++,row(table,true));
        String[] names = {"デコーダー","MXの公称値","速度換算","画面（OS）","シーク","直近の応答"};
        for(int q=0;q<names.length;q++){
            m.addInstruction(i++,new BuilderInstruction21c(Opcode.CONST_STRING,1,new ImmutableStringReference(names[q])));
            m.addInstruction(i++,new BuilderInstruction11n(Opcode.CONST_4,3,q));
            m.addInstruction(i++,new BuilderInstruction23x(Opcode.AGET_OBJECT,3,6,3));
            m.addInstruction(i++,row(table,false));
        }
    }

    public static void apply(BytecodePatchContext ctx,String ext) {
        MutableMethodImplementation request = body(ctx,F,"J(III)V");
        int send = unique(request,F+"->_seekTo(II)V");
        check(request.getRegisterCount()==4 && request.getInstructions().get(send).getOpcode()==Opcode.INVOKE_DIRECT &&
            ref(request.getInstructions().get(send+1)).equals(F+"->x:I"),"seek request");
        request.addInstruction(0,call(ext,"request","V",0,0,F));

        MutableMethodImplementation callback = body(ctx,F,"handleMessage("+M+")Z");
        int reset = unique(callback,F+"->x:I");
        BuilderInstruction write = callback.getInstructions().get(reset);
        check(write.getOpcode()==Opcode.IPUT && ((TwoRegisterInstruction)write).getRegisterB()==callback.getRegisterCount()-2
            && callback.getRegisterCount()<=17 && unique(callback,"Lcom/mxtech/media/a$a;->v()V")==reset+3,"seek completion");
        callback.addInstruction(reset+1,call(ext,"complete","V",callback.getRegisterCount()-2,0,F));

        body(ctx,TV,"a("+S+"IZ)I");
        body(ctx,TV,"c("+S+CHAR+"Z)I");
        properties(body(ctx,"LlX;","T1()V"),ext,2);
        properties(body(ctx,"Lw20;","onViewCreated(Landroid/view/View;Landroid/os/Bundle;)V"),ext,0);
    }
}

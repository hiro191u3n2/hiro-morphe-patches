package app.hiro.mxplay.patches;

import static app.hiro.mxplay.patches.MxPlaybackPatch.*;
import app.morphe.patcher.patch.BytecodePatchContext;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.*;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c;
import com.android.tools.smali.dexlib2.immutable.reference.*;
import java.util.Arrays;
import java.util.List;

/** Add a neutral button to the playback decoder chooser, outside its indexed decoder list. */
public final class EntryHooks {
    private static final String CHOOSER="Lcom/mxtech/videoplayer/ActivityScreen$s;";
    private static final String ALERT="Landroidx/appcompat/app/d;";
    private static final String OBJ="Ljava/lang/Object;";
    private static final String LISTENER="Landroid/content/DialogInterface$OnClickListener;";
    private static final int NEUTRAL=-3;

    private static void addButton(MutableMethodImplementation m,String ext) {
        int end=unique(m,"LhV;->C0(Landroid/app/Dialog;)Landroid/app/Dialog;");
        int create=unique(m,"Landroidx/appcompat/app/d$a;->a()"+ALERT);
        List<BuilderInstruction> ops=m.getInstructions();
        Instruction35c present=(Instruction35c)ops.get(end);
        check(m.getRegisterCount()==7 && create+1<end && present.getOpcode()==Opcode.INVOKE_VIRTUAL
              && present.getRegisterC()==0 && present.getRegisterD()==1
              && ops.get(create+1).getOpcode()==Opcode.MOVE_RESULT_OBJECT
              && ((OneRegisterInstruction)ops.get(create+1)).getRegisterA()==1
              && ref(ops.get(0)).equals(CHOOSER+"->t:"+A)
              && ref(ops.get(end-1)).equals(CHOOSER+"->p:Landroid/view/LayoutInflater;")
              && ops.get(end+1).getOpcode()==Opcode.RETURN_VOID,"decoder chooser dialog");

        // v0 is ActivityScreen, v1 is the dialog, v6 is MX's existing listener.
        // v2 and v3 are dead after the list row inflater has been stored.
        Label presentDialog=m.newLabelForIndex(end);
        int i=end;
        m.addInstruction(i++,call(ext,"supported","Z",0,0,OBJ));
        m.addInstruction(i++,new BuilderInstruction11x(Opcode.MOVE_RESULT,2));
        m.addInstruction(i++,new BuilderInstruction21t(Opcode.IF_EQZ,2,presentDialog));
        m.addInstruction(i++,new BuilderInstruction11n(Opcode.CONST_4,2,NEUTRAL));
        m.addInstruction(i++,new BuilderInstruction21c(Opcode.CONST_STRING,3,new ImmutableStringReference("画質設定")));
        m.addInstruction(i,new BuilderInstruction35c(Opcode.INVOKE_VIRTUAL,4,1,2,3,6,0,
            new ImmutableMethodReference(ALERT,"m",Arrays.asList("I",S,LISTENER),"V")));
    }

    private static void onChoice(MutableMethodImplementation m,String ext) {
        List<BuilderInstruction> ops=m.getInstructions();
        int last=ops.size()-1;
        check(m.getRegisterCount()==6 && ref(ops.get(0)).equals("Landroid/content/DialogInterface;->dismiss()V")
              && ref(ops.get(1)).equals(CHOOSER+"->t:"+A)
              && ((TwoRegisterInstruction)ops.get(1)).getRegisterB()==3
              && ops.get(last).getOpcode()==Opcode.RETURN_VOID
              && unique(m,A+"->G2(B)V")>1,"decoder choice listener");
        // AppCompat posts the button callback followed by the chooser's dismissal.
        // Register the next dialog synchronously through MX's C0 before that dismissal
        // so that MX's dialog count does not drop to zero between the two dialogs.
        Label stock=m.newLabelForIndex(0);
        Label done=m.newLabelForIndex(last);
        int i=0;
        m.addInstruction(i++,new BuilderInstruction11n(Opcode.CONST_4,0,NEUTRAL));
        m.addInstruction(i++,new BuilderInstruction22t(Opcode.IF_NE,5,0,stock));
        m.addInstruction(i++,new BuilderInstruction21t(Opcode.IF_EQZ,4,done));
        m.addInstruction(i++,new BuilderInstruction22c(Opcode.IGET_OBJECT,0,3,new ImmutableFieldReference(CHOOSER,"t",A)));
        m.addInstruction(i++,call(ext,"supported","Z",0,0,OBJ));
        m.addInstruction(i++,new BuilderInstruction11x(Opcode.MOVE_RESULT,1));
        m.addInstruction(i++,new BuilderInstruction21t(Opcode.IF_EQZ,1,done));
        m.addInstruction(i++,call(ext,"show","V",0,0,OBJ));
        m.addInstruction(i,new BuilderInstruction10x(Opcode.RETURN_VOID));
    }

    public static void apply(BytecodePatchContext ctx,String ext) {
        body(ctx,ALERT,"m(I"+S+LISTENER+")V");
        addButton(body(ctx,CHOOSER,"a()V"),ext);
        onChoice(body(ctx,CHOOSER,"onClick(Landroid/content/DialogInterface;I)V"),ext);
    }
}

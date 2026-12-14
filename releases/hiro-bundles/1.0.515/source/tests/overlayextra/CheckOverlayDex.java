import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.builder.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c;
import java.io.File;
import java.util.*;

/** Pass the patched APK as argument. Check both the skip target and the ordinary subtitle path. */
public final class CheckOverlayDex {
    static void require(boolean v) { if (!v) throw new AssertionError(); }
    static String ref(Instruction i) { return ((ReferenceInstruction)i).getReference().toString(); }
    static int branch(Instruction i) { return ((BuilderOffsetInstruction)i).getTarget().getLocation().getIndex(); }
    static void subtitles(List<BuilderInstruction> op) {
        require(op.size()==19 && op.get(18).getOpcode()==Opcode.RETURN_VOID);
        require(ref(op.get(3)).endsWith("->Y4(IZ)V") && branch(op.get(2))==4);
        require(op.get(6).getOpcode()==Opcode.IF_NEZ && branch(op.get(6))==18);
        require(ref(op.get(7)).endsWith("SubView;->k:Ljava/util/ArrayList;"));
        require(ref(op.get(8)).equals("Ljava/util/ArrayList;->isEmpty()Z"));
        require(((TwoRegisterInstruction)op.get(7)).getRegisterB()==0);
        require(((TwoRegisterInstruction)op.get(7)).getRegisterA()==2 && ((Instruction35c)op.get(8)).getRegisterC()==2);
        require(op.get(9).getOpcode()==Opcode.MOVE_RESULT && ((OneRegisterInstruction)op.get(9)).getRegisterA()==2);
        require(op.get(10).getOpcode()==Opcode.IF_NEZ && ((OneRegisterInstruction)op.get(10)).getRegisterA()==2 && branch(op.get(10))==18);
        require(ref(op.get(11)).endsWith("SubView;->z:I") && ref(op.get(14)).endsWith("SubView;->A:D"));
        require(ref(op.get(17)).endsWith("SubView;->f(IIZZ)Z"));
        Instruction35c i=(Instruction35c)op.get(17);
        require(i.getRegisterC()==0 && i.getRegisterD()==7 && i.getRegisterE()==1 && i.getRegisterF()==1 && i.getRegisterG()==8);
    }
    static void label(List<BuilderInstruction> op) {
        require(op.get(0).getOpcode()==Opcode.DIV_INT_LIT16 && op.get(1).getOpcode()==Opcode.DIV_INT_LIT16);
        require(ref(op.get(2)).equals("Lapp/hiro/mxplay/Overlay;->reuse(Lcom/mxtech/videoplayer/ActivityScreen;IILjava/lang/Object;)Z"));
        require(op.get(4).getOpcode()==Opcode.IF_NEZ && branch(op.get(4))==op.size()-1);
        require(op.get(5).getOpcode()==Opcode.NEW_INSTANCE && op.get(6).getOpcode()==Opcode.INVOKE_DIRECT);
        require(ref(op.get(7)).equals("Lapp/hiro/mxplay/Overlay;->remember(Ljava/lang/Object;)V"));
        require(ref(op.get(op.size()-2)).endsWith("->B1(Ljava/lang/CharSequence;)V") && op.get(op.size()-1).getOpcode()==Opcode.RETURN_VOID);
    }
    public static void main(String[] args) throws Exception {
        var dex = DexFileFactory.loadDexContainer(new File(args[0]),Opcodes.forApi(26));
        int tested=0;
        for (String name:dex.getDexEntryNames()) for (var c:dex.getEntry(name).getDexFile().getClasses()) {
            if (!c.getType().equals("Lcom/mxtech/videoplayer/ActivityScreen;")) continue;
            for (var m:c.getMethods()) {
                if (m.toString().endsWith("->t5(IZ)V")) {
                    subtitles(new MutableMethodImplementation(m.getImplementation()).getInstructions());
                    tested|=1;
                }
                if (m.toString().endsWith("->S4(IILcom/mxtech/videoplayer/ActivityScreen$G;)V")) {
                    label(new MutableMethodImplementation(m.getImplementation()).getInstructions());
                    tested|=2;
                }
            }
        }
        require(tested==3);
        System.out.println("Overlay DEX OK: routine subtitle branch and seek display");
    }
}

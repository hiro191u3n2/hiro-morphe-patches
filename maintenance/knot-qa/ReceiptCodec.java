package app.hiro.knot.patches;
import app.morphe.patcher.patch.BytecodePatchContext;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.Arrays;
import static com.android.tools.smali.dexlib2.Opcode.*;

// Keep Knot's existing varlong wire format. Only the timestamp of a reader
// changes; the sender, creation time and message contents remain untouched.
public final class ReceiptCodec {
    private static final String K="Lapp/zipper/knot/SettingsStore;", R="Lapp/zipper/knot/ReceiptRetention;";
    private static final String J="Lorg/json/JSONObject;", T="Ljava/text/SimpleDateFormat;", S="Ljava/lang/String;";
    private static void require(boolean ok){if(!ok)throw new IllegalStateException("Unexpected Knot 3.3.1 history codec");}
    private static int locate(MutableMethodImplementation b,String target){
        int n=0,last=-1,i=0;
        for(Instruction ins:b.getInstructions()){
            if(ins instanceof ReferenceInstruction&&target.equals(((ReferenceInstruction)ins).getReference().toString())){last=i;n++;}
            i++;
        }
        require(n==2);
        return last;
    }
    private static void regs(MutableMethodImplementation b,int index,int c,int d,int e,int count){
        FiveRegisterInstruction ins=(FiveRegisterInstruction)b.getInstructions().get(index);
        require(ins.getRegisterCount()==count&&ins.getRegisterC()==c&&ins.getRegisterD()==d&&(count==2||ins.getRegisterE()==e));
    }
    public static void apply(BytecodePatchContext ctx){
        MutableMethodImplementation read=null,write=null;
        for(MutableMethod m:ctx.mutableClassDefBy(K).getMethods()){
            if("readMessage".equals(m.getName())){require(read==null);read=m.getImplementation();}
            if("writeMessage".equals(m.getName())){require(write==null);write=m.getImplementation();}
        }
        require(read!=null&&write!=null);
        int r=locate(read,K+"->formatTime("+T+"J)"+S);
        int w=locate(write,K+"->parseTimeSafe("+T+S+")J");
        regs(read,r,10,6,7,3);regs(read,r+3,5,7,6,3);
        regs(write,w,6,2,0,2);regs(write,w-2,3,2,1,3);
        require(read.getInstructions().get(r-1).getOpcode()==MOVE_RESULT_WIDE);
        require(write.getInstructions().get(w+1).getOpcode()==MOVE_RESULT_WIDE);
        read.addInstruction(r,new BuilderInstruction35c(INVOKE_STATIC,3,5,6,7,0,0,
            new ImmutableMethodReference(R,"restoreTime",Arrays.asList(J,"J"),"V")));
        write.replaceInstruction(w,new BuilderInstruction35c(INVOKE_STATIC,3,6,2,3,0,0,
            new ImmutableMethodReference(R,"saveTime",Arrays.asList(T,S,J),"J")));
    }
}

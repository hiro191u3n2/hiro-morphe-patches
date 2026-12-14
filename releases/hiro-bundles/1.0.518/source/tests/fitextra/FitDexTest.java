package app.hiro.mxplay.patches;

import java.io.File;
import java.util.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.builder.*;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import static app.hiro.mxplay.patches.MxPlaybackPatch.*;

/** Structural test against a real 1.93.4 input or a rebuilt output. */
public final class FitDexTest {
    static final String EXT="Lapp/hiro/mxplay/QualityFit;";
    public static void main(String[] argv) throws Exception {
        MultiDexContainer<?> apk=DexFileFactory.loadDexContainer(new File(argv[0]),Opcodes.forApi(35));
        for(String name:apk.getDexEntryNames()) {
            for(ClassDef c:apk.getEntry(name).getDexFile().getClasses()) if(c.getType().equals(A)) {
                Map<String,MutableMethodImplementation> m=new HashMap<>();
                for(Method method:c.getMethods()) if(Arrays.asList("O5","J0","handleMessage").contains(method.getName()))
                    m.put(method.getName(),new MutableMethodImplementation(method.getImplementation()));
                MutableMethodImplementation zoom=m.get("O5"),pending=m.get("J0");
                if(argv.length==1) {
                    FitHooks.zoom(zoom,EXT);
                    FitHooks.pending(pending,m.get("handleMessage"),EXT);
                }
                int active=unique(zoom,EXT+"->active("+A+")Z");
                int render=unique(zoom,"LBH0;->a()V");
                var op=zoom.getInstructions();
                assert render-active==19;
                assert ((BuilderInstruction21t)op.get(active-2)).getTarget().getLocation().getIndex()==active;
                assert ((BuilderInstruction21t)op.get(active+2)).getTarget().getLocation().getIndex()==render;
                int exits=0;
                for(int i=0;i<active-2;i++) if(op.get(i) instanceof BuilderOffsetInstruction &&
                    ((BuilderOffsetInstruction)op.get(i)).getTarget().getLocation().getIndex()==render) exits++;
                assert exits>=4 : exits;
                for(int i=0;i<4;i++) {
                    String field="LBH0;->"+"npqr".charAt(i)+":D";
                    int idx=active+3+4*i;
                    assert ref(op.get(idx)).equals(field);
                    assert ref(op.get(idx+1)).equals(EXT+"->pixel(D)D");
                    assert op.get(idx+2).getOpcode()==Opcode.MOVE_RESULT_WIDE;
                    assert ref(op.get(idx+3)).equals(field);
                }
                int end=unique(pending,EXT+"->applied("+A+")V");
                assert ref(pending.getInstructions().get(end-1)).equals(A+"->n2:J");
                assert pending.getInstructions().get(end-2).getOpcode()==Opcode.RETURN_VOID;
                assert ref(pending.getInstructions().get(end+1)).endsWith("->width:I");
                System.out.println("Geometry hooks confirmed, original exits="+exits+" DEX="+name);
                return;
            }
        }
        throw new AssertionError("ActivityScreen missing");
    }
}

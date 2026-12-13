import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c;
import java.io.File;
import java.util.*;

/** Match all actual entry calls in the patched DEX to the injected static method definitions. */
public class QualityDexCheck {
    static String screen="Lcom/mxtech/videoplayer/ActivityScreen;";
    static String ff="Lcom/mxtech/media/FFPlayer;";
    static String target="Lapp/hiro/mxplay/Quality;";
    public static void main(String[] args) throws Exception {
        for(String path:args) verify(path);
    }
    static void verify(String path) throws Exception {
        var dex=DexFileFactory.loadDexContainer(new File(path),Opcodes.forApi(36));
        Map<String,ClassDef> all=new HashMap<>();
        for(String name:dex.getDexEntryNames()) for(ClassDef c:dex.getEntry(name).getDexFile().getClasses())
            if(all.put(c.getType(),c)!=null) throw new AssertionError(c.getType());
        Set<String> definitions=new HashSet<>();
        for(Method m:all.get(target).getMethods()) if((m.getAccessFlags()&9)==9) definitions.add(m.toString());
        Set<String> required=new HashSet<>(List.of("R0:playback","onResume:resume","onPause:pause",
            "onWindowFocusChanged:focus","surfaceChanged:request","O:request","onStop:stop","onDestroy:stop",
            "l0:binding","l0:select","close:closed","m0:state","L:state","a:supported","onClick:supported","onClick:show"));
        for (String owner:List.of(screen,screen.replace(";","$s;"),ff)) {
            for(Method m:all.get(owner).getMethods()) {
                if(m.getImplementation()==null) continue;
                for(var i:m.getImplementation().getInstructions()) {
                    if(!(i instanceof ReferenceInstruction)) continue;
                    String ref=((ReferenceInstruction)i).getReference().toString();
                    if(!ref.startsWith(target+"->")) continue;
                    String id=m.getName()+":"+ref.substring(target.length()+2,ref.indexOf('('));
                    if(i.getOpcode()!=Opcode.INVOKE_STATIC || !definitions.contains(ref) || !required.remove(id))
                        throw new AssertionError(id+" "+ref);
                    var op=(Instruction35c)i;
                    int r=op.getRegisterC(), t=op.getRegisterD();
                    if(id.equals("R0:playback") && (r!=1 || t!=2) ||
                       id.equals("onWindowFocusChanged:focus") && (r!=2 || t!=3))
                        throw new AssertionError(id+" operands");
                }
            }
        }
        if(!required.isEmpty()) throw new AssertionError(required);
        System.out.println("Verified 16 selected player hooks in "+new File(path).getName());
    }
}

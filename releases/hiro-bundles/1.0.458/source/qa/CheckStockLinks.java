import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;

class CheckStockLinks {
    public static void main(String[] args) throws Exception {
        Map<String,ClassDef> classes=new HashMap<>();
        var dexes=DexFileFactory.loadDexContainer(new File(args[0]),Opcodes.forApi(37));
        for(String dex:dexes.getDexEntryNames()) for(var type:dexes.getEntry(dex).getDexFile().getClasses())
            classes.put(type.getType(),type);
        var used=new TreeSet<String>();
        for(var type:classes.values()) {
            if(!type.getType().startsWith("Lapp/hiro/copysms/")) continue;
            for(var method:type.getMethods()) {
                if(method.getImplementation()==null)continue;
                for(var ins:method.getImplementation().getInstructions()) {
                    if(!(ins instanceof ReferenceInstruction op))continue;
                    var ref=op.getReference();
                    String owner;
                    if(ref instanceof MethodReference m) owner=m.getDefiningClass();
                    else if(ref instanceof FieldReference f) owner=f.getDefiningClass();
                    else continue;
                    if(owner.startsWith("Lapp/hiro/copysms/") || !owner.matches("L[a-z][a-z0-9]{0,2}/.*")) continue;
                    var target=classes.get(owner);
                    if(target==null || (target.getAccessFlags()&1)==0) throw new AssertionError("Missing public class "+owner);
                    boolean found=false;
                    if(ref instanceof FieldReference) for(var f:target.getFields())
                        if(f.equals(ref) && (f.getAccessFlags()&1)!=0) found=true;
                    if(ref instanceof MethodReference) for(var m:target.getMethods())
                        if(m.equals(ref) && (m.getAccessFlags()&1)!=0) found=true;
                    if(!found) throw new AssertionError("Missing public target "+ref);
                    used.add(ref.toString());
                }
            }
        }
        if(used.isEmpty()) throw new AssertionError("No stock linkage");
        for(String ref:used)System.out.println(ref);
    }
}

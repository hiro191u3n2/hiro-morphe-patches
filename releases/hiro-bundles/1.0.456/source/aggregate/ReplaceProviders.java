import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.nio.file.*;
import java.util.*;

class ReplaceProviders {
    static final String SCOPE = "Lapp/hiro/copysms/";
    static final Opcodes OPS = Opcodes.forApi(26);
    static TreeMap<String,ClassDef> load(String filename) throws Exception {
        var rows = new TreeMap<String,ClassDef>();
        for(var c : DexFileFactory.loadDexFile(new File(filename), OPS).getClasses())
            if(rows.put(c.getType(),c) != null) throw new IllegalArgumentException(c.getType());
        return rows;
    }
    static void dump(Path path, Map<String,ClassDef> classes) throws Exception {
        DexPool.writeTo(path.toString(),new ImmutableDexFile(OPS,classes.values()));
    }
    public static void main(String[] args) throws Exception {
        var original=load(args[0]); var patch=load(args[1]); var target=Path.of(args[2]);
        if(patch.isEmpty() || !patch.keySet().stream().allMatch(n -> n.startsWith(SCOPE)))
            throw new IllegalArgumentException("Unexpected component dex scope");
        var rest=new TreeMap<>(original); rest.keySet().removeIf(n -> n.startsWith(SCOPE));
        if(rest.size()==original.size()) throw new IllegalArgumentException("Released provider not present");
        var merged=new TreeMap<>(rest);merged.putAll(patch);dump(target,merged);
        var restored=load(target.toString());
        if(!restored.keySet().equals(merged.keySet())) throw new IllegalStateException("Unexpected merged types");
        var afterRest=new TreeMap<>(restored);afterRest.keySet().removeIf(n -> n.startsWith(SCOPE));
        var afterPatch=new TreeMap<>(restored);afterPatch.keySet().retainAll(patch.keySet());
        for(var pair : List.of(List.of(rest, afterRest),List.of(patch, afterPatch))) {
            var a=target.resolveSibling("partition-before.dex"); var b=target.resolveSibling("partition-after.dex");
            dump(a,pair.get(0)); dump(b,pair.get(1));
            if(Files.mismatch(a,b)!=-1) throw new IllegalStateException("Unintended changes to provider partition");
            Files.delete(a);Files.delete(b);
        }
        System.out.println("Unrelated provider classes preserved: "+rest.size()+". Replacement count: "+patch.size());
    }
}

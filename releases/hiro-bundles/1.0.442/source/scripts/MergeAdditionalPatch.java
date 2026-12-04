import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.util.TreeMap;

class MergeAdditionalPatch {
    public static void main(String[] args) throws Exception {
        var ops = Opcodes.forApi(26);
        var classes = new TreeMap<String, ClassDef>();
        for (ClassDef definition : DexFileFactory.loadDexFile(new File(args[0]), ops).getClasses()) {
            classes.put(definition.getType(), definition);
        }
        int baselineCount = classes.size();
        for (ClassDef definition : DexFileFactory.loadDexFile(new File(args[1]), ops).getClasses()) {
            String type = definition.getType();
            if (!type.startsWith("Lapp/hiro/yahooforecastexpand/patches/") || classes.putIfAbsent(type, definition) != null) {
                throw new IllegalStateException("Unexpected provider type " + type);
            }
        }
        if (classes.size() <= baselineCount) throw new IllegalStateException("No additional patch classes");
        DexPool.writeTo(args[2], new ImmutableDexFile(ops, classes.values()));
        var restored = DexFileFactory.loadDexFile(new File(args[2]), ops).getClasses();
        if (restored.size() != classes.size()) throw new IllegalStateException("Merged provider count changed");
        System.out.println("baseline=" + baselineCount + " added=" + (classes.size() - baselineCount));
    }
}

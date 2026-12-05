import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.util.TreeMap;

class AddProviders {
    public static void main(String[] args) throws Exception {
        var opcodes = Opcodes.forApi(26);
        var classes = new TreeMap<String, ClassDef>();
        for (String input : new String[]{args[0], args[1]}) {
            var addition = DexFileFactory.loadDexFile(new File(input), opcodes).getClasses();
            if (addition.isEmpty()) throw new IllegalArgumentException("Empty dex");
            for (var cls : addition) {
                if (classes.putIfAbsent(cls.getType(), cls) != null)
                    throw new IllegalArgumentException("Duplicate provider " + cls.getType());
            }
        }
        DexPool.writeTo(args[2], new ImmutableDexFile(opcodes, classes.values()));
        if (DexFileFactory.loadDexFile(new File(args[2]), opcodes).getClasses().size() != classes.size())
            throw new IllegalStateException("Missing provider classes");
    }
}

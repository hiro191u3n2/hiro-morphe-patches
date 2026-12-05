import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.BufferedInputStream;
import java.util.*;
import java.util.zip.ZipFile;

/** Compare code and metadata independently of the order of the global DEX index. */
class CheckBundleDex {
    private static final String PROVIDER = "Lapp/hiro/volumeace/patches/VolumeAcePatch";
    private static final Opcodes API = Opcodes.forApi(26);
    static Map<String, ClassDef> unrelated(String path) throws Exception {
        Map<String, ClassDef> classes = new TreeMap<>();
        try (ZipFile zip = new ZipFile(path);
             var input = new BufferedInputStream(zip.getInputStream(zip.getEntry("classes.dex")))) {
            for (var c : DexBackedDexFile.fromInputStream(API, input).getClasses()) {
                if (c.getType().equals(PROVIDER + ";") || c.getType().startsWith(PROVIDER + "$")) continue;
                if (classes.put(c.getType(), c) != null) throw new AssertionError(c.getType());
            }
        }
        return classes;
    }
    static byte[] canonical(ClassDef cls) throws Exception {
        MemoryDataStore store = new MemoryDataStore();
        try {
            DexPool.writeTo(store, new ImmutableDexFile(API, Collections.singleton(cls)));
            return Arrays.copyOf(store.getBuffer(), store.getSize());
        } finally {
            store.close();
        }
    }
    public static void main(String[] args) throws Exception {
        var old = unrelated(args[0]); var fresh = unrelated(args[1]);
        if (!old.keySet().equals(fresh.keySet())) throw new AssertionError("Unrelated class set changed");
        for (String type : old.keySet()) {
            if (!Arrays.equals(canonical(old.get(type)), canonical(fresh.get(type))))
                throw new AssertionError("Unrelated class changed: " + type);
        }
        System.out.println("Verified identical code and metadata for " + old.size() + " other bundle classes.");
    }
}

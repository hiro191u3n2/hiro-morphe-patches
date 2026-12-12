import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.util.*;

/** Keep all code except the WebView startup timer from the verified previous bundle. */
public final class MergeBerry {
    static final Opcodes API = Opcodes.forApi(26);


    static Map<String, ClassDef> read(String path) throws Exception {
        Map<String, ClassDef> all = new TreeMap<>();
        for (ClassDef c : DexFileFactory.loadDexFile(new File(path), API).getClasses()) {
            if (all.put(c.getType(), c) != null) throw new IllegalStateException("Duplicate class");
        }
        return all;
    }

    static byte[] serialize(Map<String, ClassDef> classes) throws Exception {
        MemoryDataStore bytes = new MemoryDataStore();
        DexPool.writeTo(bytes, new ImmutableDexFile(API, classes.values()));
        return bytes.getData();
    }

    public static void main(String[] args) throws Exception {
        Map<String,ClassDef> base = read(args[0]), fresh = read(args[1]);
        String task = "Lhiro/berry/TabPriority$WebViewDeadline;";
        if (!base.containsKey(task) || !base.keySet().equals(fresh.keySet()))
            throw new IllegalStateException("Unexpected classes in the tab extension");
        byte[] old = serialize(base);
        ClassDef previous = base.put(task, fresh.get(task));
        DexPool.writeTo(args[2], new ImmutableDexFile(API, base.values()));
        Map<String,ClassDef> actual = read(args[2]);
        if (!Arrays.equals(serialize(base), serialize(actual))) throw new IllegalStateException("Runtime DEX round trip");
        actual.put(task, previous);
        if (!Arrays.equals(old, serialize(actual))) throw new IllegalStateException("Unrelated DEX changes");
    }
}

import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.util.*;

/** Preserve the released Android provider classes, including existing lambda implementations. */
public final class MergeQueue {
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
        Map<String, ClassDef> base = read(args[0]), add = read(args[1]);
        String prefix="Lapp/hiro/mxplay/patches/";
        Set<String> replacements = Set.of(prefix+"MxPlaybackPatch;", prefix+"Payload;",
                prefix+"MxPlaybackPatch$Stream;", "Lapp/hiro/lockfree/patches/MxListInsetsPatch;");
        Set<String> expected=new TreeSet<>(add.keySet());
        if(!base.keySet().containsAll(replacements) || !expected.containsAll(replacements))
            throw new IllegalStateException("missing MX providers");
        for (String name:expected) {
            if (replacements.contains(name)) base.remove(name);
            else if (name.equals("Lapp/hiro/lockfree/patches/MxListInsetsPatch$Extension;") && !base.containsKey(name)) continue;
            else if (base.containsKey(name) || !name.startsWith(prefix) || !name.endsWith("Hooks;"))
                throw new IllegalStateException("Unexpected provider "+name);
        }
        Map<String,ClassDef> merged = new TreeMap<>(base);
        merged.putAll(add);
        DexPool.writeTo(args[2], new ImmutableDexFile(API, merged.values()));
        Map<String,ClassDef> actual = read(args[2]), fresh = new TreeMap<>();
        for (String entry : expected) fresh.put(entry, actual.remove(entry));
        if (!Arrays.equals(serialize(base), serialize(actual)) || !Arrays.equals(serialize(add), serialize(fresh)))
            throw new IllegalStateException("Provider DEX verification failed");
        System.out.println("Existing classes verified: " + base.size() + ", compiled: " + fresh.size());
    }
}

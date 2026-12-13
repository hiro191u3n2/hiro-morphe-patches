import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.util.*;

/** Replace the TikTok feed provider only. Verify all other provider classes. */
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
        Set<String> expected = add.keySet();
        String provider = "Lapp/hiro/tiktok4813/patches/TikTok4813LegacyPatches";
        Set<String> old = new HashSet<>();
        for (String name : base.keySet())
            if (name.equals(provider + ";") || name.startsWith(provider + "$")) old.add(name);
        Set<String> removed = new HashSet<>(old);
        removed.removeAll(expected);
        if (old.size()!=12 || !old.containsAll(expected) ||
            !removed.equals(Set.of(provider + "$8;")))
            throw new IllegalStateException("Unexpected providers " + old + " vs " + expected);
        base.keySet().removeAll(old);
        Map<String,ClassDef> merged = new TreeMap<>(base);
        merged.putAll(add);
        DexPool.writeTo(args[2], new ImmutableDexFile(API, merged.values()));
        Map<String,ClassDef> actual = read(args[2]), fresh = new TreeMap<>();
        for (String entry : expected) fresh.put(entry, actual.remove(entry));
        if (!Arrays.equals(serialize(base), serialize(actual)) || !Arrays.equals(serialize(add), serialize(fresh)))
            throw new IllegalStateException("Provider DEX verification failed");
        System.out.println("Existing classes verified: " + base.size() + ", replaced: " + fresh.size());
    }
}

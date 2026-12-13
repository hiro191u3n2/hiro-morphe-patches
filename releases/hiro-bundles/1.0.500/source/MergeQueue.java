import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.util.*;

/** Replace the two TikTok providers and remove one unused method from the shared display extension. */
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
            if (name.equals("Lapp/hiro/tiktok4813/manifest/TikTokManifest4813;") ||
                name.equals(provider + ";") || name.startsWith(provider + "$")) old.add(name);
        Set<String> removed = new HashSet<>(old);
        removed.removeAll(expected);
        if (old.size()!=15 || !old.containsAll(expected) ||
            !removed.equals(Set.of(provider + "$9;",provider + "$10;")))
            throw new IllegalStateException("Unexpected providers " + old + " vs " + expected);
        base.keySet().removeAll(old);
        Map<String,ClassDef> merged = new TreeMap<>(base);
        merged.putAll(add);
        DexPool.writeTo(args[2], new ImmutableDexFile(API, merged.values()));
        Map<String,ClassDef> actual = read(args[2]), fresh = new TreeMap<>();
        for (String entry : expected) fresh.put(entry, actual.remove(entry));
        if (!Arrays.equals(serialize(base), serialize(actual)) || !Arrays.equals(serialize(add), serialize(fresh)))
            throw new IllegalStateException("Provider DEX verification failed");
        Map<String,ClassDef> runtime = read(args[3]);
        String type = "Lapp/hiro/tiktok4753/runtime/LegacyHooks;";
        ClassDef main = runtime.get(type);
        List<Method> methods = new ArrayList<>();
        int count=0;
        for (Method m : main.getMethods()) {
            if (m.getName().equals("seekbarType")) count++;
            else methods.add(m);
        }
        if (count!=1) throw new IllegalStateException("Unexpected runtime");
        runtime.put(type, new ImmutableClassDef(type, main.getAccessFlags(), main.getSuperclass(),
            main.getInterfaces(), main.getSourceFile(), main.getAnnotations(), main.getFields(), methods));
        DexPool.writeTo(args[4],new ImmutableDexFile(API,runtime.values()));
        if (!Arrays.equals(serialize(runtime),serialize(read(args[4]))))
            throw new IllegalStateException("Display runtime mismatch");
        System.out.println("Existing classes verified: " + base.size() + ", replaced: " + fresh.size());
    }
}

import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.util.*;

/** Retire only the listed legacy providers and update the two shared registrations. */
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
        if (!expected.equals(Set.of("Lapp/hiro/x1248/LegacySelection;", "Lapp/hiro/lockfree/patches/MediaQueuePatch;")))
            throw new IllegalStateException("Unexpected replacement " + expected);
        Set<String> retired = new HashSet<>();
        for (String name : java.nio.file.Files.readAllLines(java.nio.file.Path.of("retired-classes.txt"))) {
            String type = "L" + name.substring(0, name.length() - 6) + ";";
            if (base.remove(type) == null || !retired.add(type)) throw new IllegalStateException(type);
        }
        if (retired.size() != 52) throw new IllegalStateException("Wrong retired provider count");
        for (String name : expected) if (base.remove(name) == null) throw new IllegalStateException(name);
        for (ClassDef c : base.values()) for (Method m : c.getMethods()) {
            if (m.getImplementation() == null) continue;
            for (var op : m.getImplementation().getInstructions()) {
                if (!(op instanceof com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)) continue;
                var ref = ((com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction) op).getReference();
                String text = ref.toString();
                if (retired.contains(text.split("->",2)[0]) || text.startsWith("Lapp/hiro/lockfree/patches/MediaQueuePatch;->TIKTOK:"))
                    throw new IllegalStateException("Dangling reference " + text);
            }
        }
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

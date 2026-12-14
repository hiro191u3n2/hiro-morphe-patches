import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.util.*;

/** Preserve the released Android provider classes, including existing lambda implementations. */
public final class Merge458 {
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
        String one="Lapp/hiro/oneback/patches/";
        String links="Lapp/hiro/instagram/links/patches/IncomingMediaLinks";
        Set<String> replacements = Set.of(one+"OneBackPatch;", one+"OneBackPatch$3;", links+";",
            links+"$$ExternalSyntheticLambda0;",links+"$$ExternalSyntheticLambda1;");
        Set<String> expected = Set.of(one+"Instagram458Patch;");
        if (!base.keySet().containsAll(replacements) || !add.keySet().containsAll(replacements)
                || !add.keySet().containsAll(expected) || !Collections.disjoint(base.keySet(),expected)
                || add.size() != expected.size()+replacements.size())
            throw new IllegalStateException("Unexpected provider classes "+add.keySet());
        for (String name : replacements) base.remove(name);
        Map<String,ClassDef> merged = new TreeMap<>(base);
        merged.putAll(add);
        DexPool.writeTo(args[2], new ImmutableDexFile(API, merged.values()));
        Map<String,ClassDef> actual = read(args[2]), fresh = new TreeMap<>();
        for (String entry : add.keySet()) fresh.put(entry, actual.remove(entry));
        if (!Arrays.equals(serialize(base), serialize(actual)) || !Arrays.equals(serialize(add), serialize(fresh)))
            throw new IllegalStateException("Provider DEX verification failed");
        System.out.println("Existing classes verified: " + base.size() + ", compiled: " + fresh.size());
    }
}

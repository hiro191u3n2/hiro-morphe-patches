import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

class MergeKnot {
    private static final Opcodes API = Opcodes.forApi(26);
    private static final String KNOT = "Lapp/hiro/knot/patches/";
    private static Map<String, ClassDef> read(String path) throws Exception {
        var result = new TreeMap<String, ClassDef>();
        for (ClassDef definition : DexFileFactory.loadDexFile(new File(path), API).getClasses()) {
            if (result.put(definition.getType(), definition) != null)
                throw new IllegalArgumentException("Duplicate " + definition.getType());
        }
        return result;
    }

    private static byte[] encode(Collection<ClassDef> definitions) throws Exception {
        var store = new MemoryDataStore();
        DexPool.writeTo(store, new ImmutableDexFile(API, definitions));
        return store.getData();
    }

    public static void main(String[] args) throws Exception {
        var base = read(args[0]);
        if (!base.containsKey(KNOT+"CallAudioPatch;") || base.containsKey(KNOT+"BadgeSupport;")) throw new IllegalStateException("Wrong base");
        base.keySet().removeIf(k->k.startsWith(KNOT));
        var added = read(args[1]);
        if (added.keySet().stream().anyMatch(k->k.contains("CallRingPatch")) ||
                added.keySet().stream().filter(k->k.endsWith("Patch;")).count()!=13)
            throw new IllegalStateException("Wrong patch selection");
        if (!added.containsKey(KNOT+"BadgeSupport;") || !added.containsKey(KNOT + "ColdStartPatch;") || !added.keySet().stream().allMatch(s -> s.startsWith(KNOT))
                || !Collections.disjoint(base.keySet(), added.keySet()))
            throw new IllegalStateException("Unexpected provider collision or class set");
        var all = new TreeMap<>(base);
        all.putAll(added);
        DexPool.writeTo(args[2], new ImmutableDexFile(API, all.values()));
        var merged = read(args[2]);
        var newlyAdded = new TreeMap<>(merged);
        newlyAdded.keySet().retainAll(added.keySet());
        merged.keySet().removeAll(added.keySet());
        if (!Arrays.equals(encode(base.values()), encode(merged.values()))
                || !Arrays.equals(encode(added.values()), encode(newlyAdded.values())))
            throw new IllegalStateException("Round-trip DEX class verification failed");
        System.out.println(merged.size() + " existing provider classes plus " + newlyAdded.size() + " Knot classes verified");
    }
}

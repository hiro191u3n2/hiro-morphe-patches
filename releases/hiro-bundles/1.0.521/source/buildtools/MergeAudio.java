import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.util.*;

/** Preserve LINE version mappings, bridge hooks and the Knot options registrar. */
public final class MergeAudio {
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
        String prefix="Lapp/zipper/knot/";
        Map<String,ClassDef> kept=new TreeMap<>();
        for(String n:base.keySet()) {
            if(!n.startsWith(prefix)) throw new IllegalStateException(n);
            if(n.startsWith(prefix+"CallAudioBridge") || n.equals(prefix+"CallAudioOptions;"))
                kept.put(n,base.get(n));
            else if (!n.contains("$") && !add.containsKey(n))
                throw new IllegalStateException("Lost existing class: "+n);
        }
        for(String n:add.keySet()) if (!n.startsWith(prefix)||kept.containsKey(n)||n.equals(prefix+"Knot;"))
            throw new IllegalStateException(n);
        if(kept.size()!=11 || !add.containsKey(prefix+"VoiceStudio;")) throw new AssertionError();
        base=kept;
        Set<String> expected = add.keySet();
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

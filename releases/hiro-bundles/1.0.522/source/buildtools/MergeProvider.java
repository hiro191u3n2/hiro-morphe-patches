import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.util.*;

/** Compare normalized DEX contents before and after adding the new provider. */
public final class MergeProvider {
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
        Map<String,ClassDef> base=read(args[0]), add=read(args[1]), all=new TreeMap<>(base);
        if(!add.containsKey("Lapp/hiro/knot/patches/RecallPatch;") || !add.containsKey("Lapp/hiro/knot/patches/RecallInjection;")) throw new AssertionError();
        for (String key : add.keySet()) {
            if (!key.startsWith("Lapp/hiro/knot/patches/Recall")||all.put(key,add.get(key))!=null)
                throw new IllegalStateException(key);
        }
        DexPool.writeTo(args[2], new ImmutableDexFile(API, all.values()));
        Map<String,ClassDef> actual=read(args[2]),fresh=new TreeMap<>();
        for (String n : add.keySet()) fresh.put(n,actual.remove(n));
        if (!Arrays.equals(serialize(base),serialize(actual)) || !Arrays.equals(serialize(add),serialize(fresh)))
            throw new IllegalStateException("Existing DEX changed");
        System.out.println("Unchanged providers "+base.size()+", added "+add.size());
    }
}

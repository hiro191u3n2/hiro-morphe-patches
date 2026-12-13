import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction21c;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction31c;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference;
import java.io.File;
import java.util.*;

/** Preserve the released Android provider classes, including existing lambda implementations. */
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
        String prefix = "Lapp/hiro/berry/patches/StartPageBackPatch";
        if (!fresh.containsKey(prefix + ";")) throw new IllegalStateException("No patch");
        Map<String,ClassDef> merged = new TreeMap<>(base);
        for (String name : fresh.keySet()) {
            if (!name.startsWith(prefix) || merged.put(name, fresh.get(name)) == null)
                throw new IllegalStateException("Unexpected DEX class " + name);
        }
        DexPool.writeTo(args[2], new ImmutableDexFile(API, merged.values()));
        Map<String,ClassDef> actual = read(args[2]);
        if (!Arrays.equals(serialize(merged), serialize(actual))) throw new IllegalStateException("DEX round trip");
        for (String name : fresh.keySet()) actual.put(name, base.get(name));
        if (!Arrays.equals(serialize(base), serialize(actual))) throw new IllegalStateException("Unrelated DEX changes");
        System.out.println("Verified " + (base.size() - fresh.size()) + " intact provider classes and " + fresh.size() + " replacements");
    }
}

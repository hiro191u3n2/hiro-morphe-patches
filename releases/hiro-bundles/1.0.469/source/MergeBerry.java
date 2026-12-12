import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.util.*;

/** Only the Instagram provider's static target declaration is updated on Android. */
public final class MergeBerry {
    static final Opcodes API = Opcodes.forApi(26);
    static final String TARGET = "Lapp/hiro/berry/links/patches/InstagramPostLinkPatch;";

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

    static Method initializer(ClassDef def) {
        for (Method m : def.getDirectMethods()) if ("<clinit>".equals(m.getName())) return m;
        throw new IllegalStateException("Missing initializer");
    }

    static ClassDef replace(ClassDef def, Method init) {
        List<Method> methods = new ArrayList<>();
        for (Method m : def.getMethods()) methods.add("<clinit>".equals(m.getName()) ? init : m);
        return new ImmutableClassDef(def.getType(), def.getAccessFlags(), def.getSuperclass(), def.getInterfaces(),
                def.getSourceFile(), def.getAnnotations(), def.getFields(), methods);
    }

    static List<String> references(Method m, boolean versions) {
        List<String> refs = new ArrayList<>();
        for (Instruction op : m.getImplementation().getInstructions()) {
            if (!(op instanceof ReferenceInstruction)) continue;
            Reference ref = ((ReferenceInstruction) op).getReference();
            String raw = ref instanceof StringReference ? ((StringReference)ref).getString() : ref.toString();
            if (versions == raw.startsWith("3.84.")) refs.add(raw);
        }
        return refs;
    }

    public static void main(String[] args) throws Exception {
        Map<String, ClassDef> base = read(args[0]);
        Method before = initializer(base.get(TARGET));
        Method after = initializer(read(args[1]).get(TARGET));
        List<String> versions = references(before, true);
        versions.add(0, "3.84.37");
        if (!references(after, true).equals(versions) || new HashSet<>(versions).size() != 6)
            throw new IllegalStateException("Unexpected target versions");
        List<String> expected = references(before, false);
        int first = expected.indexOf("Lapp/morphe/patcher/patch/AppTarget;");
        if (first < 0) throw new IllegalStateException("Unexpected target construction");
        expected.addAll(first, new ArrayList<>(expected.subList(first, first + 3)));
        if (!expected.equals(references(after, false)))
            throw new IllegalStateException("Unexpected initializer dependencies: " + references(after, false));
        Map<String, ClassDef> merged = new TreeMap<>(base);
        merged.put(TARGET, replace(base.get(TARGET), after));
        DexPool.writeTo(args[2], new ImmutableDexFile(API, merged.values()));
        Map<String, ClassDef> actual = read(args[2]);
        if (!Arrays.equals(serialize(merged), serialize(actual)))
            throw new IllegalStateException("Inconsistent merged DEX");
        actual.put(TARGET, replace(actual.get(TARGET), before));
        if (!Arrays.equals(serialize(base), serialize(actual)))
            throw new IllegalStateException("Unexpected changes outside the provider initializer");
        System.out.println("Verified " + (base.size() - 1) + " intact classes and one changed initializer: " + versions);
    }
}

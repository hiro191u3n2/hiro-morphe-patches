import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import java.util.TreeMap;

class MergeCategory {
    static final Opcodes API = Opcodes.forApi(26);
    static final String PROVIDER = "Lapp/hiro/newx/patches/NewXKeepCategoriesPatch";
    static final String RESOLVER = "Lapp/hiro/newx/patches/CategoryRetention1248";

    static boolean isCategory(String name) {
        return name.equals(PROVIDER + ";") || name.startsWith(PROVIDER + "$")
                || name.equals(RESOLVER + ";") || name.startsWith(RESOLVER + "$");
    }

    static Map<String, ClassDef> read(String file) throws Exception {
        var classes = new TreeMap<String, ClassDef>();
        for (var definition : DexFileFactory.loadDexFile(new File(file), API).getClasses()) {
            if (classes.put(definition.getType(), definition) != null) {
                throw new IllegalArgumentException("Duplicate descriptor " + definition.getType());
            }
        }
        return classes;
    }

    static byte[] encode(Collection<ClassDef> classes) throws Exception {
        var store = new MemoryDataStore();
        DexPool.writeTo(store, new ImmutableDexFile(API, classes));
        return store.getData();
    }

    public static void main(String[] args) throws Exception {
        var base = read(args[0]);
        var replacement = read(args[1]);
        if (!base.containsKey(PROVIDER + ";") || !replacement.containsKey(PROVIDER + ";")
                || !replacement.containsKey(RESOLVER + ";") || !replacement.keySet().stream().allMatch(MergeCategory::isCategory)) {
            throw new IllegalArgumentException("Unexpected NewX provider class set");
        }
        for (String name : base.keySet()) {
            if (isCategory(name) && !replacement.containsKey(name)) {
                throw new IllegalArgumentException("Replacement omitted existing provider class " + name);
            }
        }
        base.keySet().removeIf(MergeCategory::isCategory);
        var aggregate = new TreeMap<>(base);
        aggregate.putAll(replacement);
        DexPool.writeTo(args[2], new ImmutableDexFile(API, aggregate.values()));
        var result = read(args[2]);
        var resultCategory = new TreeMap<>(result);
        resultCategory.keySet().removeIf(n -> !isCategory(n));
        result.keySet().removeIf(MergeCategory::isCategory);
        if (!Arrays.equals(encode(replacement.values()), encode(resultCategory.values()))
                || !Arrays.equals(encode(base.values()), encode(result.values()))) {
            throw new IllegalStateException("Aggregate DEX verification failed");
        }
        System.out.println("Verified " + replacement.size() + " category and " + base.size() + " unchanged provider DEX classes");
    }
}

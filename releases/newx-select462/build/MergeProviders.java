import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.nio.file.*;
import java.util.*;

public final class MergeProviders {
    private static final Opcodes API = Opcodes.forApi(26);
    private static final List<String> REMOVED = List.of(
            "Lapp/hiro/newx/patches/NewXJapanesePatch", "Lapp/hiro/newx/patches/NewXJapaneseData",
            "Lapp/hiro/twitter/patches/XAbsoluteTimePatch");

    private static Map<String, ClassDef> read(String path) throws Exception {
        Map<String, ClassDef> result = new TreeMap<>();
        for (ClassDef type : DexFileFactory.loadDexFile(new File(path), API).getClasses()) {
            if (result.put(type.getType(), type) != null) throw new IllegalStateException("Duplicate class");
        }
        return result;
    }

    private static boolean belongs(String name, String owner) {
        return name.equals(owner + ";") || name.startsWith(owner + "$");
    }

    private static byte[] canonical(Collection<ClassDef> classes) throws Exception {
        MemoryDataStore result = new MemoryDataStore();
        DexPool.writeTo(result, new ImmutableDexFile(API, classes));
        return result.getData();
    }

    public static void main(String[] args) throws Exception {
        Map<String, ClassDef> original = read(args[0]);
        Map<String, ClassDef> fresh = read(args[1]);
        Set<String> owners = new HashSet<>(REMOVED);
        for (String name : fresh.keySet()) {
            if (!name.contains("$") && !name.equals("Lapp/hiro/oneback/patches/OneBackPatch;")) {
                owners.add(name.substring(0, name.length() - 1));
            }
        }
        Map<String, ClassDef> retained = new TreeMap<>(original);
        retained.keySet().removeIf(name -> owners.stream().anyMatch(owner -> belongs(name, owner)));
        retained.keySet().removeAll(fresh.keySet());
        Map<String, ClassDef> combined = new TreeMap<>(retained);
        combined.putAll(fresh);
        DexPool.writeTo(args[2], new ImmutableDexFile(API, combined.values()));
        Map<String, ClassDef> actual = read(args[2]);
        if (!actual.keySet().equals(combined.keySet())) throw new IllegalStateException("Class inventory changed");
        Map<String, ClassDef> actualRetained = new TreeMap<>(actual);
        actualRetained.keySet().retainAll(retained.keySet());
        Map<String, ClassDef> actualFresh = new TreeMap<>(actual);
        actualFresh.keySet().retainAll(fresh.keySet());
        if (!Arrays.equals(canonical(retained.values()), canonical(actualRetained.values()))
                || !Arrays.equals(canonical(fresh.values()), canonical(actualFresh.values()))) {
            throw new IllegalStateException("Merged class content changed");
        }
        System.out.println("Verified " + retained.size() + " retained and " + fresh.size() + " replacement provider classes");
    }
}

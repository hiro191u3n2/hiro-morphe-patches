import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.util.TreeMap;

class ReplaceProvider {
    private static final String PREFIX = "Lapp/hiro/yahooweathercard/patches/";
    private static final String ENTRY = PREFIX + "YahooLiveWeatherCardPatch;";
    public static void main(String[] args) throws Exception {
        var ops = Opcodes.forApi(26);
        var retained = new TreeMap<String, ClassDef>();
        int replaced = 0;
        boolean foundEntry = false;
        for (ClassDef definition : DexFileFactory.loadDexFile(new File(args[0]), ops).getClasses()) {
            String name = definition.getType();
            if (name.startsWith(PREFIX)) {
                replaced++;
                foundEntry |= ENTRY.equals(name);
            } else {
                retained.put(name, definition);
            }
        }
        if (!foundEntry) throw new IllegalStateException("Expected existing live weather display patch");
        int unchanged = retained.size();
        for (ClassDef definition : DexFileFactory.loadDexFile(new File(args[1]), ops).getClasses()) {
            if (!definition.getType().startsWith(PREFIX) || retained.putIfAbsent(definition.getType(), definition) != null) {
                throw new IllegalStateException("Unexpected replacement " + definition.getType());
            }
        }
        if (!retained.containsKey(ENTRY)) throw new IllegalStateException("Display patch entry point missing");
        DexPool.writeTo(args[2], new ImmutableDexFile(ops, retained.values()));
        var restored = DexFileFactory.loadDexFile(new File(args[2]), ops).getClasses();
        if (restored.size() != retained.size()) throw new IllegalStateException("Provider mismatch after DEX merge");
        System.out.println("unchanged=" + unchanged + " replaced=" + replaced + " updated=" + (retained.size()-unchanged));
    }
}

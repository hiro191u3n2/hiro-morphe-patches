import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.util.*;

class CombineProviders {
    public static void main(String[] args) throws Exception {
        var ops = Opcodes.forApi(26);
        var all = new TreeMap<String,ClassDef>();
        for (var c : DexFileFactory.loadDexFile(new File(args[0]), ops).getClasses())
            all.put(c.getType(), c);
        var packs = Map.of("card", "Lapp/hiro/yahooweathercard/patches/", "schedule", "Lapp/hiro/yahoorefresh/patches/", "sizes", "Lapp/hiro/yahooweather/patches/");
        int replaced = 0;
        for (var pack : packs.entrySet()) {
            String prefix = pack.getValue();
            Set<String> prior = new HashSet<>();
            for (String name : all.keySet()) if (name.startsWith(prefix)) prior.add(name);
            if (prior.isEmpty()) throw new IllegalStateException("Missing accepted provider " + prefix);
            for (String name : prior) all.remove(name);
            var fresh = DexFileFactory.loadDexFile(new File(args[1], pack.getKey()+"/pdex/classes.dex"), ops).getClasses();
            for (var c : fresh) {
                String name = c.getType();
                if (!name.startsWith(prefix) || all.putIfAbsent(name,c) != null) throw new IllegalStateException(name);
            }
            for (String name : prior) {
                if (!name.contains("$$ExternalSynthetic") && !all.containsKey(name))
                    throw new IllegalStateException("Lost source-defined provider class " + name);
            }
            replaced += prior.size();
        }
        DexPool.writeTo(args[2], new ImmutableDexFile(ops,all.values()));
        System.out.println("Original weather provider classes replaced: "+replaced+"; aggregate now "+all.size()+" classes");
    }
}

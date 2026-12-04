import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.util.TreeMap;

class ReplaceRenderer {
    private static boolean isRenderer(String name) {
        String type = "Lapp/hiro/yahooweather/card/WeatherCard";
        return name.equals(type+";") || name.startsWith(type+"$");
    }
    public static void main(String[] args) throws Exception {
        var ops = Opcodes.forApi(32);
        var all = new TreeMap<String, ClassDef>();
        boolean existingRenderer = false;
        for (var cl : DexFileFactory.loadDexFile(new File(args[0]), ops).getClasses()) {
            if (isRenderer(cl.getType())) { existingRenderer = true; continue; }
            all.put(cl.getType(), cl);
        }
        if (!existingRenderer || !all.containsKey("LHiroSunset;") || !all.containsKey("LHiroLiveWeatherCard;")) {
            throw new IllegalArgumentException("Expected the existing Yahoo live weather and sunset runtime");
        }
        int untouched = all.size();
        var newRenderer = DexFileFactory.loadDexFile(new File(args[1]), ops).getClasses();
        for (var cl : newRenderer) {
            if (!isRenderer(cl.getType()) || all.putIfAbsent(cl.getType(), cl) != null) {
                throw new IllegalArgumentException("Unexpected class " + cl.getType());
            }
        }
        if (!all.containsKey("Lapp/hiro/yahooweather/card/WeatherCard;")) throw new IllegalStateException("Missing card");
        DexPool.writeTo(args[2], new ImmutableDexFile(ops, all.values()));
        System.out.println("Card classes replaced: " + newRenderer.size() + ", other runtime classes retained: " + untouched);
    }
}

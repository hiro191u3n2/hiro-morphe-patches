import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import java.io.File;
import java.util.Map;
import java.util.TreeMap;

class CheckRendererCalls {
    private static final String FACE = "Lapp/hiro/yahooweather/card/WeatherCard$Face;";

    static Map<String,Map<String,Integer>> calls(String apk) throws Exception {
        var output = new TreeMap<String,Map<String,Integer>>();
        var zip = DexFileFactory.loadDexContainer(new File(apk), Opcodes.forApi(36));
        for (String entry : zip.getDexEntryNames()) {
            for (ClassDef c : zip.getEntry(entry).getDexFile().getClasses()) {
                if (!c.getType().equals(FACE)) continue;
                for (var method : c.getMethods()) {
                    var targets = new TreeMap<String,Integer>();
                    for (var ins : method.getImplementation().getInstructions()) {
                        if (ins instanceof ReferenceInstruction r && r.getReference() instanceof MethodReference m) {
                            // Ignore changed private descriptors; exact old/new ones are checked by check_scope.py.
                            targets.merge(m.getDefiningClass() + "->" + m.getName(), 1, Integer::sum);
                        }
                    }
                    if (output.put(method.getName(), targets) != null) throw new AssertionError("Unexpected overload");
                }
            }
        }
        return output;
    }

    public static void main(String[] args) throws Exception {
        var old = calls(args[0]);
        var current = calls(args[1]);
        if (!old.get("draw").equals(current.get("draw")) || current.get("draw").get(FACE+"->grid") != 2)
            throw new AssertionError("Temperature, city and weather drawing dispatch changed.");
        var originalGrid = new TreeMap<>(old.get("grid"));
        originalGrid.merge("Ljava/lang/Math;->max", 2, Integer::sum);
        if (!originalGrid.equals(current.get("grid")) || current.get("grid").get(FACE+"->metric") != 1)
            throw new AssertionError("Unexpected metric layout dispatch " + current.get("grid"));
        int expectedEdges = 0;
        for (var method : current.entrySet()) {
            int count = method.getValue().getOrDefault(FACE+"->detailScaleToWidth", 0);
            if (method.getKey().equals("header") || method.getKey().equals("metric")) {
                if (count != 1) throw new AssertionError(method);
                expectedEdges++;
            } else if (count != 0) throw new AssertionError(method);
        }
        if (expectedEdges != 2) throw new AssertionError("Missing time or label width fit");
        System.out.println("Both actual grid calls and metric dispatch preserved; new width fitting used only by header and lower label.");
    }
}

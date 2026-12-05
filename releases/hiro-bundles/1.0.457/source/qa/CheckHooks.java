import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

class CheckHooks {
    public static void main(String[] args) throws Exception {
        final String prefix = "Lapp/hiro/copysms/";
        var container = DexFileFactory.loadDexContainer(new File(args[0]), Opcodes.forApi(37));
        Map<String,Method> targets = new HashMap<>();
        Map<String,Boolean> staticCall = new HashMap<>();
        var callers = new TreeMap<String,TreeSet<String>>();
        for (String dex : container.getDexEntryNames()) {
            for (var klass : container.getEntry(dex).getDexFile().getClasses()) {
                for (var method : klass.getMethods()) {
                    boolean extension = klass.getType().startsWith(prefix);
                    if (extension && targets.put(method.toString(),method) != null)
                        throw new IllegalStateException("Duplicate " + method);
                    if (method.getImplementation() == null) continue;
                    for (var op : method.getImplementation().getInstructions()) {
                        if (op instanceof ReferenceInstruction ref &&
                            ref.getReference() instanceof MethodReference call &&
                            call.getDefiningClass().startsWith(prefix)) {
                            boolean needsStatic = op.getOpcode().name().startsWith("INVOKE_STATIC");
                            Boolean previous = staticCall.put(call.toString(), needsStatic);
                            if (previous != null && previous != needsStatic) throw new IllegalStateException("Conflicting invocation kinds " + call);
                            callers.computeIfAbsent(call.toString(), key -> new TreeSet<>()).add(method.toString());
                        }
                    }
                }
            }
        }
        if (targets.isEmpty() || callers.isEmpty()) throw new IllegalStateException("No injected helpers/calls");
        for (var item : callers.entrySet()) {
            Method target = targets.get(item.getKey());
            if (target == null) throw new IllegalStateException("Missing " + item.getKey());
            for (var site : item.getValue()) {
                if (!site.startsWith(prefix) && (target.getAccessFlags() & 1) == 0)
                    throw new IllegalStateException("App entry must be public: " + target);
                if (staticCall.get(item.getKey()) != ((target.getAccessFlags() & 8) != 0))
                    throw new IllegalStateException("Wrong invocation kind: " + target);
                System.out.println(site + " => " + item.getKey());
            }
        }
    }
}

import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import java.io.*;
import java.util.*;
import java.util.zip.*;

class CheckDex {
    static final String RUNTIME = "Lapp/hiro/yahooweather/runtime/";
    static class State {
        final Set<String> classes = new HashSet<>();
        final Set<String> originalCalls = new TreeSet<>();
        final Set<String> bridgeCalls = new TreeSet<>();
        final Set<String> runtimeCalls = new TreeSet<>();
        int totalCalls;
    }

    public static void main(String[] args) throws Exception {
        State before = read(args[0], true), after = read(args[1], true);
        var removed = new TreeSet<>(before.classes);
        removed.removeAll(after.classes);
        if (!removed.isEmpty()) throw new IllegalStateException("Input classes lost: " + removed);
        var added = new TreeSet<>(after.classes);
        added.removeAll(before.classes);
        if (added.isEmpty() || added.stream().anyMatch(t -> !t.startsWith(RUNTIME))) {
            throw new IllegalStateException("Unexpected additional classes: " + added);
        }
        if (before.originalCalls.size() != 5 || !before.bridgeCalls.isEmpty()
                || !before.originalCalls.equals(after.bridgeCalls) || after.originalCalls.size() != 1
                || !after.originalCalls.iterator().next().contains("->hiroLiveWidgetSizes(")
                || after.totalCalls != 1) throw new IllegalStateException("Unexpected call graph: "
                     + before.originalCalls + " -> " + after.bridgeCalls + "; fallback=" + after.originalCalls);
        System.out.println("Verified all five original update paths now use the provider-specific bridge.");
        if (after.totalCalls == 0) throw new IllegalStateException("No runtime entry calls");
        System.out.println("APK retained " + before.classes.size() + " original classes and added: " + added);
        System.out.println("Runtime call sites: " + after.totalCalls + " " + after.runtimeCalls);
    }

    static State read(String path, boolean calls) throws Exception {
        var state = new State();
        var dex = DexFileFactory.loadDexContainer(new File(path), Opcodes.forApi(36));
        for (String file : dex.getDexEntryNames()) {
            var content = dex.getEntry(file);
            for (var clazz : content.getDexFile().getClasses()) {
                if (!state.classes.add(clazz.getType())) throw new IllegalStateException("Duplicate class: " + clazz);
                if (!calls || clazz.getType().startsWith(RUNTIME)) continue;
                for (var method : clazz.getMethods()) {
                    if (method.getImplementation() == null) continue;
                    for (var ins : method.getImplementation().getInstructions()) {
                        if (!(ins instanceof ReferenceInstruction)) continue;
                        var ref = ((ReferenceInstruction)ins).getReference();
                        if (!(ref instanceof MethodReference)) continue;
                        var call = (MethodReference)ref;
                        if (call.getDefiningClass().equals("Lji1;")) {
                            if (call.getName().equals("hiroLiveWidgetSizes")) state.bridgeCalls.add(method.toString());
                            if (call.toString().equals("Lji1;->T(Landroid/content/Context;Landroid/os/Bundle;)V")) {
                                state.originalCalls.add(method.toString());
                            }
                        }
                        if (!call.getDefiningClass().startsWith(RUNTIME)) continue;
                        state.totalCalls++;
                        state.runtimeCalls.add(method.toString() + " => " + call);
                    }
                }
            }
        }
        return state;
    }
}

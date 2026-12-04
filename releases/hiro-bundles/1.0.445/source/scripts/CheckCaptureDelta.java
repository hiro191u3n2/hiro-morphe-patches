import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

public final class CheckCaptureDelta {
    private static Method find(String path) throws Exception {
        var dex = DexFileFactory.loadDexContainer(new File(path), Opcodes.forApi(36));
        for (String entry : dex.getDexEntryNames())
            for (var c : dex.getEntry(entry).getDexFile().getClasses())
                if (c.getType().equals("Lq66;"))
                    for (var m : c.getMethods())
                        if (m.toString().equals("Lq66;->d(Lny;Lcu1;)Ljava/lang/Object;")) return m;
        throw new AssertionError("missing stock live observation method");
    }
    public static void main(String[] args) throws Exception {
        var expected = find(args[0]);
        var modified = new MutableMethod(find(args[1]));
        var code = modified.getImplementation();
        var sites = new ArrayList<Integer>();
        var found = new HashSet<String>();
        for (int i=0; i<code.getInstructions().size(); i++) {
            var insn = code.getInstructions().get(i);
            if (!(insn instanceof ReferenceInstruction ref)) continue;
            String target = ref.getReference().toString();
            if (!target.startsWith("LHiroSunset;->")) continue;
            String name = target.substring(target.indexOf("->")+2, target.indexOf('('));
            if (insn.getOpcode() != Opcode.INVOKE_STATIC || !found.add(name))
                throw new AssertionError("Unexpected duplicate or nonstatic sunset hook");
            var regs = (FiveRegisterInstruction)insn;
            boolean correct = name.equals("capture") && regs.getRegisterCount()==3 &&
                    regs.getRegisterC()==5 && regs.getRegisterD()==4 && regs.getRegisterE()==2;
            correct |= name.equals("select") && regs.getRegisterCount()==2 &&
                    regs.getRegisterC()==5 && regs.getRegisterD()==2;
            if (!correct) throw new AssertionError("Unexpected sunset call or live registers " + target);
            sites.add(i);
        }
        if (!found.equals(Set.of("select", "capture"))) throw new AssertionError("Missing observation hooks " + found);
        for (int i=sites.size()-1; i>=0; i--) code.removeInstruction(sites.get(i));
        if (CheckMethods.hash(expected) != CheckMethods.hash(modified)) {
            throw new AssertionError("Removing the two sunset calls did not restore every original instruction/branch");
        }
        System.out.println("Removing the selection and capture calls reproduces all live-data method opcodes, operands and branch destinations in " + args[0]);
    }
}

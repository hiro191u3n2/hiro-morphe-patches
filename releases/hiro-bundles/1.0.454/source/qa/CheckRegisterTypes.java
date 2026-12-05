import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.analysis.*;
import com.android.tools.smali.dexlib2.analysis.reflection.ReflectionClassDef;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import java.io.*;
import java.net.URLClassLoader;
import java.nio.file.*;
import java.util.*;

class CheckRegisterTypes {
    private static boolean inherits(ClassPath cp, String have, String want, Set<String> visited) {
        if (have.equals(want) || want.equals("Ljava/lang/Object;")) return true;
        if (!visited.add(have)) return false;
        try {
            var def = cp.getClassDef(have);
            if (def == null) return false;
            if (def.getSuperclass() != null && inherits(cp,def.getSuperclass(),want,visited)) return true;
            for (String itf : def.getInterfaces()) if (inherits(cp,itf,want,visited)) return true;
        } catch (UnresolvedClassException missing) { return false; }
        return false;
    }
    public static void main(String[] args) throws Exception {
        var methods = new HashSet<>(Files.readAllLines(Path.of(args[1])));
        var providers = new ArrayList<ClassProvider>();
        var container = DexFileFactory.loadDexContainer(new File(args[0]), Opcodes.forApi(37));
        for (String dex : container.getDexEntryNames()) {
            providers.add(new DexClassProvider(container.getEntry(dex).getDexFile()));
        }
        var sdk = new URLClassLoader(new java.net.URL[]{new File(args[2]).toURI().toURL()}, ClassLoader.getPlatformClassLoader());
        providers.add(type -> {
            if (!type.startsWith("L") || !type.endsWith(";")) return null;
            String name = type.substring(1,type.length()-1).replace('/','.');
            try { return new ReflectionClassDef(Class.forName(name,false,sdk)); }
            catch (ClassNotFoundException | LinkageError e) { return null; }
        });
        var cp = new ClassPath(providers);
        int count = 0, calls = 0;
        for (String dex : container.getDexEntryNames()) {
            for (var klass : container.getEntry(dex).getDexFile().getClasses()) {
                for (var method : klass.getMethods()) {
                    if (!methods.contains(method.toString())) continue;
                    var check = new MethodAnalyzer(cp, method, null, false);
                    if (check.getAnalysisException() != null)
                        throw new AssertionError(method.toString(), check.getAnalysisException());
                    count++;
                    for (var ins : check.getAnalyzedInstructions()) {
                        var op = ins.getOriginalInstruction();
                        if (!(op instanceof ReferenceInstruction ref) || !(ref.getReference() instanceof MethodReference call)
                                || !call.getDefiningClass().startsWith("Lapp/hiro/copysms/")) continue;
                        var params = new java.util.ArrayList<CharSequence>();
                        if (!op.getOpcode().name().startsWith("INVOKE_STATIC")) params.add(call.getDefiningClass());
                        params.addAll(call.getParameterTypes());
                        int[] regs;
                        if (op instanceof FiveRegisterInstruction f)
                            regs = new int[]{f.getRegisterC(),f.getRegisterD(),f.getRegisterE(),f.getRegisterF(),f.getRegisterG()};
                        else if (op instanceof RegisterRangeInstruction range) {
                            regs = new int[range.getRegisterCount()];
                            for (int i=0; i<regs.length; i++) regs[i]=range.getStartRegister()+i;
                        } else throw new AssertionError(op);
                        int offset = 0;
                        for (var param : params) {
                            var want=param.toString();
                            var have=ins.getPreInstructionRegisterType(regs[offset]);
                            boolean ok;
                            if (want.startsWith("L") || want.startsWith("[")) {
                                ok=have.category==RegisterType.NULL || (have.type!=null &&
                                    inherits(cp, have.type.getType(), want, new HashSet<>()));
                            } else {
                                ok = switch(want){
                                    case "J" -> have.category == RegisterType.LONG_LO;
                                    case "D" -> have.category == RegisterType.DOUBLE_LO;
                                    default -> have.category >= RegisterType.NULL && have.category <= RegisterType.INTEGER;
                                };
                            }
                            if (!ok) throw new AssertionError(method+" @"+check.getInstructionAddress(ins)+" -> "+call+": v"+regs[offset]+" "+have+" expected "+want);
                            offset += want.equals("J")||want.equals("D") ? 2 : 1;
                        }
                        calls++;
                    }
                }
            }
        }
        if (count != methods.size() || calls==0) throw new AssertionError(count+" / "+methods.size()+" / "+calls);
        System.out.println(count+" modified DEX methods passed register analysis; "+calls+" calls into helpers type-checked.");
    }
}

import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import java.io.File;
import java.util.regex.Pattern;

/** Print the operands needed by the narrow DEX replay, directly from an input APK. */
class Scan {
    static String operands(Instruction i) {
        if (i instanceof FiveRegisterInstruction r) {
            return r.getRegisterC()+","+r.getRegisterD()+","+r.getRegisterE()+","+r.getRegisterF()+","+r.getRegisterG();
        }
        if (i instanceof RegisterRangeInstruction r) return "v"+r.getStartRegister()+"+"+r.getRegisterCount();
        if (i instanceof ThreeRegisterInstruction r) return r.getRegisterA()+","+r.getRegisterB()+","+r.getRegisterC();
        if (i instanceof TwoRegisterInstruction r) return r.getRegisterA()+","+r.getRegisterB();
        if (i instanceof OneRegisterInstruction r) return String.valueOf(r.getRegisterA());
        return "";
    }
    public static void main(String[] args) throws Exception {
        var apk=DexFileFactory.loadDexContainer(new File(args[0]),Opcodes.forApi(37));
        var className=Pattern.compile(args[1]);
        var methodName=Pattern.compile(args[2]);
        for(String dex:apk.getDexEntryNames()) {
            for(var type:apk.getEntry(dex).getDexFile().getClasses()) {
                if(!className.matcher(type.getType()).matches()) continue;
                for(var method:type.getMethods()) {
                    if(!methodName.matcher(method.getName()).matches() || method.getImplementation()==null) continue;
                    int address=0;
                    for(var i:method.getImplementation().getInstructions()) {
                        String reference=i instanceof ReferenceInstruction r?r.getReference().toString():"";
                        String value=i instanceof WideLiteralInstruction r?" "+r.getWideLiteral():"";
                        String jump=i instanceof OffsetInstruction r?" j="+(address+r.getCodeOffset()):"";
                        System.out.println(address+" "+i.getOpcode()+" "+operands(i)+" "+reference+value+jump);
                        address+=i.getCodeUnits();
                    }
                }
            }
        }
    }
}

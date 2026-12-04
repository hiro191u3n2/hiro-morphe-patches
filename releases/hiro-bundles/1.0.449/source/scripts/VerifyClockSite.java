import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import java.io.File;
import java.util.List;

/** Restrict the Glance adapter to the value offered to LocalState, including branch/switch targets. */
class VerifyClockSite {
    static final String OWNER = "Loy;";
    static Method site(String apk) throws Exception {
        var zip = DexFileFactory.loadDexContainer(new File(apk),Opcodes.forApi(36));
        for (String entry : zip.getDexEntryNames()) {
            for (var c : zip.getEntry(entry).getDexFile().getClasses()) {
                if (!c.getType().equals(OWNER)) continue;
                for (Method m : c.getMethods()) {
                    if (m.getName().equals("invoke") && m.getParameterTypes().equals(List.of("Ljava/lang/Object;","Ljava/lang/Object;"))) return m;
                }
            }
        }
        throw new AssertionError("Missing actual local-state composition");
    }
    static String ref(Instruction op) {
        return op instanceof ReferenceInstruction r ? r.getReference().toString() : "";
    }
    static void check(boolean test) { if (!test) throw new AssertionError("Unexpected local-state instructions"); }
    public static void main(String[] args) throws Exception {
        var before = site(args[0]);
        var after = site(args[1]);
        var body = new MutableMethodImplementation(after.getImplementation());
        var ops = body.getInstructions();
        int site = -1;
        for (int i=0;i<ops.size();i++) if (ref(ops.get(i)).equals("LHiroLiveGlanceClock;->state(Lxy;Ljava/lang/Object;Landroid/content/Context;)Ljava/lang/Object;")) {
            check(site < 0); site=i;
        }
        check(site >= 4);
        var call = (FiveRegisterInstruction)ops.get(site);
        check(call.getOpcode()==Opcode.INVOKE_STATIC && call.getRegisterCount()==3);
        check(ref(ops.get(site-4)).equals("Lwn1;->c:Lnx2;") && ref(ops.get(site-3)).equals("Lxy;->j:Ln48;"));
        check(ref(ops.get(site-2)).equals("Ln48;->getValue()Ljava/lang/Object;") && ops.get(site-1).getOpcode()==Opcode.MOVE_RESULT_OBJECT);
        int context = -1;
        for (int i=0; i<site; i++) if (ref(ops.get(i)).equals("Loy;->c:Landroid/content/Context;")) {
            check(context < 0);
            context = ((TwoRegisterInstruction)ops.get(i)).getRegisterA();
        }
        check(context == 3 && context == call.getRegisterE());
        check(call.getRegisterC()==((TwoRegisterInstruction)ops.get(site-3)).getRegisterB());
        check(call.getRegisterD()==((OneRegisterInstruction)ops.get(site-1)).getRegisterA() && call.getRegisterC()!=call.getRegisterD());
        check(ops.get(site+1).getOpcode()==Opcode.MOVE_RESULT_OBJECT && ((OneRegisterInstruction)ops.get(site+1)).getRegisterA()==call.getRegisterD());
        check(ref(ops.get(site+2)).equals("Lnx2;->a(Ljava/lang/Object;)Lro8;") && ((FiveRegisterInstruction)ops.get(site+2)).getRegisterD()==call.getRegisterD());
        body.removeInstruction(site+1);
        body.removeInstruction(site);
        var restored = new ImmutableMethod(after.getDefiningClass(),after.getName(),after.getParameters(),after.getReturnType(),
                after.getAccessFlags(),after.getAnnotations(),after.getHiddenApiRestrictions(),body);
        check(CheckMethods.hash(restored)==CheckMethods.hash(before));
        System.out.println("Exactly one two-instruction local-state transformation, all original instructions and branches restored.");
    }
}

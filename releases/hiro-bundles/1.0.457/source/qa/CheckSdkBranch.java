import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import java.io.File;
import java.util.*;

/** Check the final encoded destinations, after all other phases have shifted offsets. */
class CheckSdkBranch {
    static String ref(Instruction op) { return op instanceof ReferenceInstruction r ? r.getReference().toString() : ""; }
    public static void main(String[] args) throws Exception {
        var dexes = DexFileFactory.loadDexContainer(new File(args[0]), Opcodes.forApi(37));
        for (String dex : dexes.getDexEntryNames()) for (var type : dexes.getEntry(dex).getDexFile().getClasses()) {
            if (!type.getType().equals("Lio/github/jd1378/otphelper/NotificationListener;")) continue;
            for (var method : type.getMethods()) {
                if (!method.getName().equals("onNotificationPosted") || method.getParameterTypes().size()!=1) continue;
                var code = new TreeMap<Integer,Instruction>();
                int off=0; int target=-1;
                for (var op : method.getImplementation().getInstructions()) {
                    code.put(off,op);
                    if (ref(op).startsWith("Lapp/hiro/copysms/SmsEvents;->match(")) target=off;
                    off+=op.getCodeUnits();
                }
                if (target<0) throw new AssertionError("Missing matcher");
                for (var pair : code.entrySet()) {
                    int at=pair.getKey(); Instruction op=pair.getValue();
                    if (op.getOpcode()!=Opcode.IF_GE || at+((OffsetInstruction)op).getCodeOffset()!=target) continue;
                    var min=code.lowerEntry(at);
                    if (min.getValue().getOpcode()!=Opcode.CONST_16 || ((NarrowLiteralInstruction)min.getValue()).getNarrowLiteral()!=37)
                        throw new AssertionError("SDK threshold");
                    var sdk=code.lowerEntry(min.getKey());
                    if (!ref(sdk.getValue()).equals("Landroid/os/Build$VERSION;->SDK_INT:I")) throw new AssertionError("SDK read");
                    var a=code.higherEntry(at);
                    if (!ref(a.getValue()).equals("Lh7/e;->a:Ljava/lang/Object;")) throw new AssertionError("Legacy notification lock");
                    var b=code.higherEntry(a.getKey());
                    if (b.getValue().getOpcode()!=Opcode.GOTO_32 ||
                            code.get(b.getKey()+((OffsetInstruction)b.getValue()).getCodeOffset()).getOpcode()!=Opcode.MONITOR_ENTER)
                        throw new AssertionError("Legacy lock target");
                    var c=code.higherEntry(target);
                    var origin=code.higherEntry(c.getKey());
                    var d=code.higherEntry(origin.getKey());
                    if(c.getValue().getOpcode()!=Opcode.MOVE_RESULT || ((OneRegisterInstruction)c.getValue()).getRegisterA()!=3 ||
                            origin.getValue().getOpcode()!=Opcode.SHL_INT_LIT8 ||
                            ((TwoRegisterInstruction)origin.getValue()).getRegisterA()!=3 ||
                            ((TwoRegisterInstruction)origin.getValue()).getRegisterB()!=3 ||
                            ((NarrowLiteralInstruction)origin.getValue()).getNarrowLiteral()!=1 ||
                            d.getValue().getOpcode()!=Opcode.GOTO_32)
                        throw new AssertionError("Missing SMS origin and match result");
                    int decision = d.getKey()+((OffsetInstruction)d.getValue()).getCodeOffset();
                    var saved=code.higherEntry(decision);
                    if(code.get(decision).getOpcode()!=Opcode.IF_EQZ || saved.getValue().getOpcode()!=Opcode.MOVE ||
                            ((TwoRegisterInstruction)saved.getValue()).getRegisterA()!=15 ||
                            ((TwoRegisterInstruction)saved.getValue()).getRegisterB()!=3 ||
                            !ref(code.higherEntry(saved.getKey()).getValue()).equals("La7/v;"))
                        throw new AssertionError("Missing exclusion check");
                    System.out.println("API 24–36 enters stock synchronized path, API 37+ enters matcher; the matched path checks ignored targets.");
                    return;
                }
            }
        }
        throw new AssertionError("Missing SDK guard");
    }
}

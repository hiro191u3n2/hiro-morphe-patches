import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.formats.ArrayPayload;
import java.io.*;
import java.util.*;

class CheckMethods {
    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("Pass APK input and output TSV");
        var result = new TreeMap<String, Long>();
        var container = DexFileFactory.loadDexContainer(new File(args[0]), Opcodes.forApi(36));
        int classes = 0;
        for (String entryName : container.getDexEntryNames()) {
            for (var type : container.getEntry(entryName).getDexFile().getClasses()) {
                if (result.put(type.getType(), 0L) != null) throw new IllegalStateException("Duplicate class " + type);
                classes++;
                for (var method : type.getMethods()) {
                    String name = method.toString();
                    if (result.put(name, hash(method)) != null) throw new IllegalStateException("Duplicate method " + name);
                }
            }
        }
        try (var writer = new BufferedWriter(new FileWriter(args[1]))) {
            for (var entry : result.entrySet()) {
                writer.write(entry.getKey() + "\t" + Long.toHexString(entry.getValue()) + "\n");
            }
        }
        System.out.println(classes + " classes, " + (result.size() - classes) + " methods recorded");
    }

    static long add(long hash, long value) { return (hash ^ value) * 0x100000001b3L; }

    static long add(long hash, String value) {
        hash = add(hash, value.length());
        for (int i = 0; i < value.length(); i++) hash = add(hash, value.charAt(i));
        return hash;
    }

    static long hash(Method method) {
        var impl = method.getImplementation();
        long h = add(0xcbf29ce484222325L, method.getAccessFlags());
        if (impl == null) return h;
        h = add(h, impl.getRegisterCount());
        for (var ins : impl.getInstructions()) {
            var opcode = ins.getOpcode() == Opcode.CONST_STRING_JUMBO ? Opcode.CONST_STRING : ins.getOpcode();
            h = add(h, opcode.ordinal());
            if (ins instanceof ReferenceInstruction x) h = add(h, x.getReference().toString());
            if (ins instanceof DualReferenceInstruction x) h = add(h, x.getReference2().toString());
            if (ins instanceof OneRegisterInstruction x) h = add(h, x.getRegisterA());
            if (ins instanceof TwoRegisterInstruction x) h = add(h, x.getRegisterB());
            if (ins instanceof ThreeRegisterInstruction x) h = add(h, x.getRegisterC());
            if (ins instanceof VariableRegisterInstruction x) h = add(h, x.getRegisterCount());
            if (ins instanceof RegisterRangeInstruction x) h = add(h, x.getStartRegister());
            if (ins instanceof FiveRegisterInstruction x) {
                int[] registers = {x.getRegisterC(), x.getRegisterD(), x.getRegisterE(), x.getRegisterF(), x.getRegisterG()};
                for (int i = 0; i < x.getRegisterCount(); i++) h = add(h, registers[i]);
            }
            if (ins instanceof WideLiteralInstruction x) h = add(h, x.getWideLiteral());
            if (ins instanceof OffsetInstruction x) h = add(h, x.getCodeOffset());
            if (ins instanceof SwitchPayload x) for (var e : x.getSwitchElements()) {
                h = add(h, e.getKey()); h = add(h, e.getOffset());
            }
            if (ins instanceof ArrayPayload x) {
                h = add(h, x.getElementWidth());
                for (var value : x.getArrayElements()) h = add(h, value.longValue());
            }
        }
        return h;
    }
}

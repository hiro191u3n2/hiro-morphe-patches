import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import java.io.File;
import java.util.*;

public class VerifyRuntimeBack {
    static Map<String, ClassDef> app = new HashMap<>();
    static boolean method(MethodReference ref, String type) {
        ClassDef owner = app.get(type);
        if (owner == null) return type.startsWith("Landroid/");
        for (Method method : owner.getMethods()) {
            if (method.getName().equals(ref.getName()) && method.getReturnType().equals(ref.getReturnType())
                    && method.getParameterTypes().equals(ref.getParameterTypes())) return true;
        }
        if (owner.getSuperclass() != null && method(ref, owner.getSuperclass())) return true;
        for (String implemented : owner.getInterfaces()) if (method(ref, implemented)) return true;
        return false;
    }
    static boolean field(FieldReference ref, String type) {
        ClassDef owner = app.get(type);
        if (owner == null) return false;
        for (Field field : owner.getFields()) {
            if (field.getName().equals(ref.getName()) && field.getType().equals(ref.getType())) return true;
        }
        return owner.getSuperclass() != null && field(ref, owner.getSuperclass());
    }
    public static void main(String[] args) throws Exception {
        var source = DexFileFactory.loadDexContainer(new File(args[0]), Opcodes.getDefault());
        for (String entry : source.getDexEntryNames()) for (ClassDef c : source.getEntry(entry).getDexFile().getClasses()) app.put(c.getType(), c);
        var runtime = DexFileFactory.loadDexFile(new File(args[1]), Opcodes.getDefault());
        int count = 0;
        for (ClassDef c : runtime.getClasses()) for (Method m : c.getMethods()) if (m.getImplementation() != null)
            for (Instruction i : m.getImplementation().getInstructions()) if (i instanceof ReferenceInstruction) {
                Reference ref = ((ReferenceInstruction) i).getReference();
                String owner = ref instanceof MethodReference ? ((MethodReference) ref).getDefiningClass()
                        : ref instanceof FieldReference ? ((FieldReference) ref).getDefiningClass() : "";
                if (!owner.startsWith("Lcom/x/") && !owner.startsWith("Landroidx/") && !owner.startsWith("Lcom/arkivanov/")) continue;
                boolean exists = ref instanceof MethodReference ? method((MethodReference) ref, owner) : field((FieldReference) ref, owner);
                if (!exists) throw new AssertionError("Unresolved runtime reference " + ref);
                count++;
            }
        System.out.println("Verified " + count + " runtime member references against X 12.48.1");
    }
}

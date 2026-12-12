import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import java.io.File;
import java.lang.reflect.Modifier;
import java.util.*;

public class VerifyRuntimeBack {
    static Map<String, ClassDef> app = new HashMap<>();
    static final Set<String> platform = Set.of(
        "getIntent", "getCurrentCaller", "getInitialCaller", "getTaskId", "getCallingPackage",
        "getReferrer", "getSystemService", "isTaskRoot", "isFinishing", "isDestroyed", "hasWindowFocus",
        "getPackageName", "finishAndRemoveTask", "finish", "startActivity");
    static void check(int flags, boolean isStatic, Object ref) {
        if (!Modifier.isPublic(flags) || Modifier.isStatic(flags) != isStatic)
            throw new AssertionError("Inaccessible member or static mismatch " + ref);
    }
    static boolean method(MethodReference ref, String type, boolean isStatic) {
        ClassDef owner = app.get(type);
        if (owner == null) return type.startsWith("Landroid/") && !isStatic && platform.contains(ref.getName());
        for (Method method : owner.getMethods()) {
            if (method.getName().equals(ref.getName()) && method.getReturnType().equals(ref.getReturnType())
                    && method.getParameterTypes().equals(ref.getParameterTypes())) {
                check(method.getAccessFlags(), isStatic, ref);
                return true;
            }
        }
        if (owner.getSuperclass() != null && method(ref, owner.getSuperclass(), isStatic)) return true;
        for (String implemented : owner.getInterfaces()) if (method(ref, implemented, isStatic)) return true;
        return false;
    }
    static boolean field(FieldReference ref, String type, boolean isStatic) {
        ClassDef owner = app.get(type);
        if (owner == null) return false;
        for (Field field : owner.getFields()) {
            if (field.getName().equals(ref.getName()) && field.getType().equals(ref.getType())) {
                check(field.getAccessFlags(), isStatic, ref);
                return true;
            }
        }
        return owner.getSuperclass() != null && field(ref, owner.getSuperclass(), isStatic);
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
                        : ref instanceof FieldReference ? ((FieldReference) ref).getDefiningClass()
                        : ref instanceof TypeReference ? ((TypeReference) ref).getType() : "";
                if (!owner.startsWith("Lcom/x/") && !owner.startsWith("Landroidx/") && !owner.startsWith("Lcom/arkivanov/")) continue;
                if (app.get(owner) == null || !Modifier.isPublic(app.get(owner).getAccessFlags()))
                    throw new AssertionError("Missing or inaccessible runtime type " + owner);
                if (ref instanceof TypeReference) continue;
                String op = i.getOpcode().name;
                if (ref instanceof MethodReference && (op.startsWith("invoke-interface") != Modifier.isInterface(app.get(owner).getAccessFlags())))
                    throw new AssertionError("Interface mismatch " + ref);
                boolean exists = ref instanceof MethodReference ? method((MethodReference) ref, owner, op.startsWith("invoke-static"))
                                                               : field((FieldReference) ref, owner, op.startsWith("sget"));
                if (!exists) throw new AssertionError("Unresolved runtime reference " + ref);
                count++;
            }
        if (count == 0) throw new AssertionError("No NewX references found");
        System.out.println("Verified " + count + " runtime member references against X 12.50.0");
    }
}

import app.hiro.newx.patches.NewXBackPatch;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.BuilderInstruction;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.util.*;

public class VerifyAppliedBack {
    static Map<String, ClassDef> load(String apk) throws Exception {
        Map<String, ClassDef> result = new HashMap<>();
        var dex = DexFileFactory.loadDexContainer(new File(apk), Opcodes.getDefault());
        Set<String> targets = Set.of("Lcom/x/android/main/MainActivity;", "Lcom/x/android/main/ab;",
                "Lcom/x/deeplink/f;", "Landroidx/navigationevent/h;");
        for (String entry : dex.getDexEntryNames()) for (ClassDef c : dex.getEntry(entry).getDexFile().getClasses()) {
            String name = c.getType();
            if (!targets.contains(name) && !name.startsWith("Lapp/hiro/newx/back/")) continue;
            if (result.put(name, ImmutableClassDef.of(c)) != null) throw new AssertionError("Duplicate class " + name);
        }
        if (!result.keySet().containsAll(targets)) throw new AssertionError("Missing back hook target");
        return result;
    }
    static Method method(Map<String, ClassDef> map, String owner, String name) {
        Method found = null;
        for (Method m : map.get(owner).getMethods()) if (m.getName().equals(name) && m.getImplementation() != null) {
            if (found != null) throw new AssertionError("Ambiguous method " + owner + name);
            found = m;
        }
        if (found == null) throw new AssertionError("Missing method " + owner + name);
        return found;
    }
    static ImmutableMethodReference call(String name, String... args) {
        return new ImmutableMethodReference("Lapp/hiro/newx/back/BrowserReturn1250;", name, Arrays.asList(args), "V");
    }
    static void compare(Map<String, ClassDef> original, Map<String, ClassDef> patched, String owner, String name, int index, BuilderInstruction instruction) {
        Method before = method(original, owner, name), after = method(patched, owner, name);
        var body = new MutableMethodImplementation(before.getImplementation());
        body.addInstruction(index, instruction);
        Method expected = new ImmutableMethod(before.getDefiningClass(), before.getName(), before.getParameters(), before.getReturnType(), before.getAccessFlags(), before.getAnnotations(), before.getHiddenApiRestrictions(), body);
        if (!NewXBackPatch.fingerprint(NewXBackPatch.code(expected)).equals(NewXBackPatch.fingerprint(NewXBackPatch.code(after)))
                || body.getRegisterCount() != after.getImplementation().getRegisterCount()) throw new AssertionError("Unexpected method change " + owner + name);
    }
    static byte[] encode(ClassDef c) throws Exception {
        var data = new MemoryDataStore();
        DexPool.writeTo(data, new ImmutableDexFile(Opcodes.forApi(28), Collections.singleton(c)));
        return data.getData();
    }
    static void adjacent(Method method, String previous, String hook) {
        var code = NewXBackPatch.code(method);
        int found = 0;
        for (int i = 1; i < code.size(); i++) if (code.get(i) instanceof ReferenceInstruction
                && ((ReferenceInstruction) code.get(i)).getReference().toString().equals(hook)) {
            found++;
            if (!(code.get(i - 1) instanceof ReferenceInstruction) || !((ReferenceInstruction) code.get(i - 1)).getReference().toString().equals(previous)) throw new AssertionError("Hook order changed " + hook);
        }
        if (found != 1) throw new AssertionError("Missing/duplicate " + hook);
    }
    public static void main(String[] args) throws Exception {
        var original = load(args[0]);
        var patched = load(args[1]);
        compare(original, patched, "Lcom/x/android/main/ab;", "invoke", 2,
                new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, 9, 3, call("changed", "Lcom/x/android/main/lb;", "Ljava/lang/Object;", "Ljava/lang/Object;")));
        compare(original, patched, "Lcom/x/deeplink/f;", "a", 83,
                new BuilderInstruction35c(Opcode.INVOKE_STATIC, 2, 7, 3, 0, 0, 0, call("resolved", "Landroid/content/Intent;", "Ljava/util/List;")));
        compare(original, patched, "Landroidx/navigationevent/h;", "b", 0,
                new BuilderInstruction35c(Opcode.INVOKE_STATIC, 0, 0, 0, 0, 0, 0, call("committed")));
        adjacent(method(patched, "Lcom/x/android/main/MainActivity;", "onCreate"), "Landroidx/fragment/app/m0;->onCreate(Landroid/os/Bundle;)V",
                "Lapp/hiro/newx/back/RootExit1250;->install(Lcom/x/android/main/MainActivity;)V");
        adjacent(method(patched, "Lcom/x/android/main/MainActivity;", "onNewIntent"), "Landroid/app/Activity;->setIntent(Landroid/content/Intent;)V",
                "Lapp/hiro/newx/back/BrowserReturn1250;->redelivered(Lcom/x/android/main/MainActivity;)V");
        for (ClassDef c : DexFileFactory.loadDexFile(new File(args[2]), Opcodes.getDefault()).getClasses()) {
            if (!Arrays.equals(encode(c), encode(patched.get(c.getType())))) throw new AssertionError("Runtime changed " + c.getType());
        }
        System.out.println("Verified 3 complete changed hook bodies, 2 lifecycle insertion boundaries and complete runtime definitions in output APK");
    }
}

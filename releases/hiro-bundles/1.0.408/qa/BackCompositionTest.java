import java.io.*;
import java.util.*;
import java.util.zip.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;

/** Compare MainActivity.onCreate in two rebuilt APKs using the same Piko selection. */
public final class BackCompositionTest {
    static final String SUPER = "Landroidx/fragment/app/m0;->onCreate(Landroid/os/Bundle;)V";
    static final String INSTALL = "Lapp/hiro/newx/back/RootExit1246;->install(Lcom/x/android/main/MainActivity;)V";

    static List<Instruction> onCreate(String file) throws IOException {
        try (ZipFile apk = new ZipFile(file)) {
            for (ZipEntry entry : Collections.list(apk.entries())) {
                if (!entry.getName().matches("classes[0-9]*[.]dex")) continue;
                try (BufferedInputStream stream = new BufferedInputStream(apk.getInputStream(entry))) {
                    DexBackedDexFile dex = DexBackedDexFile.fromInputStream(Opcodes.getDefault(), stream);
                    for (ClassDef type : dex.getClasses()) {
                        if (!type.getType().equals("Lcom/x/android/main/MainActivity;")) continue;
                        for (Method m : type.getMethods()) {
                            if (!m.getName().equals("onCreate") || !m.getParameterTypes().equals(Collections.singletonList("Landroid/os/Bundle;"))) continue;
                            List<Instruction> code = new ArrayList<>();
                            m.getImplementation().getInstructions().forEach(code::add);
                            return code;
                        }
                    }
                }
            }
        }
        throw new AssertionError("MainActivity.onCreate(Bundle) missing");
    }

    static String ref(Instruction i) {
        return i instanceof ReferenceInstruction ? ((ReferenceInstruction)i).getReference().toString() : "";
    }
    static int receiver(Instruction i) {
        return i instanceof FiveRegisterInstruction ? ((FiveRegisterInstruction)i).getRegisterC() :
            ((RegisterRangeInstruction)i).getStartRegister();
    }
    static String describe(Instruction i) {
        return i.getOpcode().name() + " " + ref(i);
    }
    public static void main(String[] args) throws Exception {
        List<Instruction> control = onCreate(args[0]), actual = onCreate(args[1]);
        int calls = 0;
        List<String> expected = new ArrayList<>(), observed = new ArrayList<>();
        for (Instruction i : control) expected.add(describe(i));
        for (int n=0; n<actual.size(); n++) {
            Instruction i=actual.get(n);
            if (!INSTALL.equals(ref(i))) { observed.add(describe(i)); continue; }
            if (n == 0 || !SUPER.equals(ref(actual.get(n-1))) || receiver(i) != receiver(actual.get(n-1)))
                throw new AssertionError("incorrect lifecycle insertion");
            calls++;
        }
        if (calls!=1 || !expected.equals(observed)) throw new AssertionError("unexpected onCreate difference");
        System.out.println("PASS: same " + expected.size() + " original instructions and references, one callback directly after super with the same receiver");
        for (String ins : observed) if (ins.toLowerCase(Locale.ROOT).contains("crimera") || ins.contains("extension/")) System.out.println(ins);
    }
}

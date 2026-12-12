import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction21c;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction31c;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference;
import java.io.File;
import java.util.*;

/** Preserve the released Android provider classes, including existing lambda implementations. */
public final class MergeBerry {
    static final Opcodes API = Opcodes.forApi(26);


    static Map<String, ClassDef> read(String path) throws Exception {
        Map<String, ClassDef> all = new TreeMap<>();
        for (ClassDef c : DexFileFactory.loadDexFile(new File(path), API).getClasses()) {
            if (all.put(c.getType(), c) != null) throw new IllegalStateException("Duplicate class");
        }
        return all;
    }

    static byte[] serialize(Map<String, ClassDef> classes) throws Exception {
        MemoryDataStore bytes = new MemoryDataStore();
        DexPool.writeTo(bytes, new ImmutableDexFile(API, classes.values()));
        return bytes.getData();
    }

    static List<String> lambdas(ClassDef target, Set<String> names) {
        List<String> refs = new ArrayList<>();
        for (Method m : target.getMethods()) {
            if (!names.contains(m.getName())) continue;
            for (Instruction op : m.getImplementation().getInstructions()) {
                if (!(op instanceof ReferenceInstruction)) continue;
                String ref = ((ReferenceInstruction)op).getReference().toString();
                if (ref.contains("$$ExternalSyntheticLambda")) refs.add(ref);
            }
        }
        return refs;
    }

    static ClassDef replace(ClassDef base, ClassDef fresh, String... names) {
        Set<String> changes = new HashSet<>(Arrays.asList(names));
        Set<String> found = new HashSet<>();
        Set<String> replaced = new HashSet<>();
        List<Method> methods = new ArrayList<>();
        List<String> existingLambdas = lambdas(base, changes);
        if (!existingLambdas.equals(lambdas(fresh, changes))) throw new IllegalStateException("Changed lambda dependencies " + base);
        for (Method m : fresh.getMethods()) {
            if (!changes.contains(m.getName())) continue;
            methods.add(m);
            found.add(m.getName());
            replaced.add(m.toString());
        }
        for (Method m : base.getMethods()) {
            if (!changes.contains(m.getName())) methods.add(m);
            else if (!replaced.contains(m.toString())) throw new IllegalStateException("Missing original " + m);
        }
        if (!found.equals(changes)) throw new IllegalStateException("Missing changes " + found);
        return new ImmutableClassDef(base.getType(), base.getAccessFlags(), base.getSuperclass(), base.getInterfaces(),
                base.getSourceFile(), base.getAnnotations(), base.getFields(), methods);
    }

    static ClassDef queueDescription(ClassDef base) {
        int updated = 0;
        List<Method> methods = new ArrayList<>();
        for (Method m : base.getMethods()) {
            if (!m.getName().equals("<clinit>")) { methods.add(m); continue; }
            MethodImplementation impl = m.getImplementation();
            List<Instruction> ops = new ArrayList<>();
            for (Instruction op : impl.getInstructions()) {
                if (op.getOpcode() == Opcode.CONST_STRING || op.getOpcode() == Opcode.CONST_STRING_JUMBO) {
                    String before = ((StringReference)((ReferenceInstruction)op).getReference()).getString();
                    String after = before.replace("Android 17以降でOS標準のロックフリーMessageQueueを使用する対象SDK37以上へ設定。既に37以上なら維持。起動時のキュー診断は行わず、LAN権限を初回のみ要求。Android16以前への移植ではありません。実機での採用・高速化は未確認。", "Berry 3.84.37では起動の互換性を優先して対象SDKと権限を元のまま維持し、ロックフリーMessageQueueを強制しません。その他の版では対象SDKを37以上に設定し、Android 17以降でLAN権限を初回のみ要求します。");
                    if (!before.equals(after)) {
                        int reg = ((OneRegisterInstruction)op).getRegisterA();
                        ImmutableStringReference ref = new ImmutableStringReference(after);
                        op = op.getOpcode() == Opcode.CONST_STRING
                                ? new ImmutableInstruction21c(op.getOpcode(), reg, ref)
                                : new ImmutableInstruction31c(op.getOpcode(), reg, ref);
                        updated++;
                    }
                }
                ops.add(op);
            }
            methods.add(new ImmutableMethod(m.getDefiningClass(), m.getName(), m.getParameters(),
                    m.getReturnType(), m.getAccessFlags(), m.getAnnotations(), m.getHiddenApiRestrictions(),
                    new ImmutableMethodImplementation(impl.getRegisterCount(), ops, impl.getTryBlocks(), impl.getDebugItems())));
        }
        if (updated != 1) throw new IllegalStateException("Queue descriptions");
        return new ImmutableClassDef(base.getType(), base.getAccessFlags(), base.getSuperclass(), base.getInterfaces(),
                base.getSourceFile(), base.getAnnotations(), base.getFields(), methods);
    }

    public static void main(String[] args) throws Exception {
        Map<String,ClassDef> base = read(args[0]), fresh = read(args[1]);
        String tabs = "Lapp/hiro/berry/patches/ForegroundTabsPatch;";
        String queue = "Lapp/hiro/berryqueue/patches/BerryMessageQueuePatch;";
        String q2 = "Lapp/hiro/berryqueue/patches/BerryMessageQueuePatch$2;";
        String q3 = "Lapp/hiro/berryqueue/patches/BerryMessageQueuePatch$3;";
        Map<String,ClassDef> merged = new TreeMap<>(base);
        merged.put(queue, queueDescription(base.get(queue)));
        merged.put(tabs, replace(base.get(tabs), fresh.get(tabs), "apply", "boundWebViewWait"));
        for (String guard : Arrays.asList(q2, q3)) {
            merged.put(guard, replace(base.get(guard), fresh.get(guard), "invoke"));
        }
        DexPool.writeTo(args[2], new ImmutableDexFile(API, merged.values()));
        Map<String,ClassDef> actual = read(args[2]);
        if (!Arrays.equals(serialize(merged), serialize(actual))) throw new IllegalStateException("DEX round trip");
        actual.put(q2, base.get(q2));
        actual.put(queue, base.get(queue));
        actual.put(tabs, base.get(tabs));
        actual.put(q3, base.get(q3));
        if (!Arrays.equals(serialize(base), serialize(actual))) throw new IllegalStateException("Unrelated DEX changes");
        System.out.println("Verified " + (base.size()-4) + " intact provider classes");
        Map<String,ClassDef> runtime = read(args[3]), rebuilt = read(args[4]);
        String signal = "Lhiro/berry/StartupSignal;", task = "Lhiro/berry/TabPriority$WebViewDeadline;";
        Set<String> names = new HashSet<>(runtime.keySet());
        names.add(signal);
        names.add(task);
        if (!names.equals(rebuilt.keySet())) throw new IllegalStateException("Unexpected classes in the tab extension");
        runtime.put(signal, rebuilt.get(signal));
        runtime.put(task, rebuilt.get(task));
        String tabRuntime = "Lhiro/berry/TabPriority;";
        runtime.put(tabRuntime, replace(runtime.get(tabRuntime), rebuilt.get(tabRuntime), "watchWebViewWait", "prepareWebView"));
        DexPool.writeTo(args[5], new ImmutableDexFile(API, runtime.values()));
    }
}

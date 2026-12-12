import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import java.io.File;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.ZipFile;

/** Independent serialized output check for X 12.50.0-prod.01. No provider classes required. */
class VerifyPatchedApk {
    static final Opcodes API = Opcodes.forApi(28);
    static final String TIMELINE = "Lcom/x/home/foryou/a0;";
    static final String PREFS = "Lcom/x/http/t;";
    static final String REPO = "Lcom/x/repositories/home/k;";
    static final String CLEAR = PREFS + "->a()V";
    static final Set<String> TARGETS = Set.of(TIMELINE, PREFS, REPO);
    static final Set<String> FOCUS = Set.of(TIMELINE + "->Q(Lcom/x/models/d4;)V", CLEAR, REPO + "->a()Ljava/util/List;");

    static Map<String,ClassDef> load(String apk) throws Exception {
        var container = DexFileFactory.loadDexContainer(new File(apk), API);
        var result = new TreeMap<String,ClassDef>();
        var entries = new ArrayList<>(container.getDexEntryNames());
        entries.sort(Comparator.comparing(n -> !n.equals("classes7.dex")));
        for (var name : entries) {
            var dex = container.getEntry(name).getDexFile();
            for (var cls : dex.getClasses()) {
                if (TARGETS.contains(cls.getType()) && result.put(cls.getType(),cls) != null) {
                    throw new AssertionError("Duplicate target owner " + cls.getType());
                }
            }
            if (result.keySet().equals(TARGETS)) return result;
        }
        throw new AssertionError("Missing owners " + result.keySet());
    }

    static boolean ctor(Method method) {
        return method.getName().equals("<init>") && method.getDefiningClass().equals(TIMELINE)
                && method.getParameterTypes().size() == 20;
    }

    static void replace(MutableMethod method, int position, Opcode opcode, int width) {
        var impl = method.getImplementation();
        var instruction = impl.getInstructions().get(position);
        if (instruction.getOpcode() != opcode || instruction.getCodeUnits() != width
                || (opcode == Opcode.INVOKE_VIRTUAL && !((ReferenceInstruction) instruction).getReference().toString().equals(CLEAR))) {
            throw new AssertionError("Incorrect original instruction in " + method + " at " + position);
        }
        impl.replaceInstruction(position, new BuilderInstruction10x(Opcode.NOP));
        for (int offset = 1; offset < width; offset++) {
            impl.addInstruction(position + offset, new BuilderInstruction10x(Opcode.NOP));
        }
    }

    static byte[] fingerprint(Collection<? extends ClassDef> classes, boolean limited) throws Exception {
        var subset = new ArrayList<ClassDef>();
        int focused = 0;
        for (var c : classes) {
            var methods = new ArrayList<Method>();
            for (var m : c.getMethods()) {
                if (ctor(m) || FOCUS.contains(m.toString())) {
                    focused++;
                    methods.add(m);
                }
            }
            subset.add(limited ? new ImmutableClassDef(c.getType(),c.getAccessFlags(),c.getSuperclass(),
                   c.getInterfaces(),c.getSourceFile(),Set.of(),List.of(),methods) : c);
        }
        if (focused != 4) throw new AssertionError("Missing the four original category methods");
        var store = new MemoryDataStore();
        DexPool.writeTo(store, new ImmutableDexFile(API, subset));
        return MessageDigest.getInstance("SHA-256").digest(store.getData());
    }

    // Morphe moves modified classes to an additional DEX. Verify every remaining class
    // in rewritten DEX files by canonicalizing bounded groups to keep memory usage low.
    static Map<String,ClassDef> remaining(String file, Set<String> names) throws Exception {
        var container = DexFileFactory.loadDexContainer(new File(file), API);
        var classes = new TreeMap<String,ClassDef>();
        for (String name : names) {
            for (ClassDef cls : container.getEntry(name).getDexFile().getClasses()) {
                if (!TARGETS.contains(cls.getType()) && classes.putIfAbsent(cls.getType(), cls) != null) {
                    throw new AssertionError("Duplicate relocated class " + cls.getType());
                }
            }
        }
        return classes;
    }

    static byte[] bucket(Collection<? extends ClassDef> classes) throws Exception {
        var store = new MemoryDataStore();
        DexPool.writeTo(store, new ImmutableDexFile(API, classes));
        return store.getData();
    }

    static void checkWholeApk(String before, String after) throws Exception {
        var baseChanged = new TreeSet<String>();
        var newChanged = new TreeSet<String>();
        int same = 0;
        try (var src = new ZipFile(before); var dst = new ZipFile(after)) {
            var names = new TreeSet<String>();
            src.stream().map(e -> e.getName()).filter(n -> n.matches("classes[0-9]*\\.dex")).forEach(names::add);
            dst.stream().map(e -> e.getName()).filter(n -> n.matches("classes[0-9]*\\.dex")).forEach(names::add);
            for (String name : names) {
                var a = src.getEntry(name); var b = dst.getEntry(name);
                if (a != null && b != null && a.getSize() == b.getSize() && a.getCrc() == b.getCrc()) {
                    try (var l = src.getInputStream(a); var r = dst.getInputStream(b)) {
                        var lb = new byte[65536]; var rb = new byte[65536];
                        for (;;) {
                            int len=l.readNBytes(lb,0,lb.length);
                            if (len != r.readNBytes(rb,0,rb.length) || !Arrays.equals(lb,0,len,rb,0,len)) {
                                throw new AssertionError("Nonidentical DEX with matching CRC " + name);
                            }
                            if (len == 0) break;
                        }
                    }
                    same++;
                    continue;
                }
                if (a != null) baseChanged.add(name);
                if (b != null) newChanged.add(name);
            }
        }
        var beforeClasses = remaining(before, baseChanged);
        var afterClasses = remaining(after, newChanged);
        if (!beforeClasses.keySet().equals(afterClasses.keySet())) throw new AssertionError("Unexpected class set changes");
        var names = new ArrayList<>(beforeClasses.keySet());
        for (int i=0; i<names.size(); i+=128) {
            var group = names.subList(i,Math.min(i+128,names.size()));
            var original = group.stream().map(beforeClasses::get).toList();
            var patched = group.stream().map(afterClasses::get).toList();
            if (!Arrays.equals(bucket(original),bucket(patched))) throw new AssertionError("Different DEX classes near " + names.get(i));
        }
        System.out.println("PASS: " + same + " DEX files are byte-identical; other " + names.size()
                + " classes in rewritten/relocated DEX files have identical canonical bytes.");
    }

    public static void main(String[] args) throws Exception {
        var expected = load(args[0]);
        int edits = 0;
        for (String name : List.of(TIMELINE, REPO)) {
            var mutable = new MutableClass(expected.get(name));
            for (MutableMethod m : mutable.getMethods()) {
                if (ctor(m)) {
                    replace(m,242,Opcode.INVOKE_VIRTUAL,3);
                    edits++;
                } else if (m.toString().equals(REPO + "->a()Ljava/util/List;")) {
                    replace(m,16,Opcode.IF_GEZ,2);
                    edits++;
                }
            }
            expected.put(name,mutable);
        }
        if (edits != 2) throw new AssertionError("Missing source methods");
        var actual = load(args[1]);
        boolean limited = args.length > 2 && args[2].equals("focus");
        byte[] expectedHash = fingerprint(expected.values(), limited);
        byte[] actualHash = fingerprint(actual.values(), limited);
        System.out.println("Canonical DEX expected " + HexFormat.of().formatHex(expectedHash));
        System.out.println("Canonical DEX actual   " + HexFormat.of().formatHex(actualHash));
        if (!Arrays.equals(actualHash,expectedHash)) throw new AssertionError("Serialized output differs from expected");
        if (args.length > 2 && args[2].equals("whole")) checkWholeApk(args[0], args[1]);
        System.out.println("PASS: startup reset invoke @242 -> NOP x3; expiration IF_GEZ @16 -> NOP x2; original save and manual reset bodies preserved ("
            + (limited ? "four complete methods compared" : "three complete classes compared") + ")");
    }
}

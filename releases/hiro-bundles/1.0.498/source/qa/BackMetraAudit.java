package app.hiro.oneback.patches;

import app.morphe.patcher.util.proxy.mutableTypes.MutableClass;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import app.morphe.patches.tiktok.misc.navigation.FeedTabNavigationPatchKt;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import static app.hiro.oneback.patches.TikTokBack4813Patch.*;
import static app.hiro.oneback.patches.TikTokNativeContract.*;

/**
 * TikTok global 48.1.3, version code 2024801030, with Metra TikTok 0.11.0.
 * Run against the release MPP. The fixture reads the original APK, applies only
 * the Back edits in memory and round-trips the affected classes through DEX.
 * The output modes read an APK independently produced by Morphe CLI.
 */
public final class BackMetraAudit {
    private static final Opcodes API = Opcodes.forApi(30);
    private static final String NAV = "Lapp/morphe/extension/tiktok/navigation/";
    private static final List<String> METRA_INPUT = List.of(
        "054834b28d0728f7bba5c4618155387b33dc780d8d574955d64eb4c54ce15efa",
        "030c056f1d6cb99408c14537e36ae3dcc461739a5faafcb6c569094056560ed3");
    private static final List<String> HIRO_OUTPUT = List.of(
        "3c234478f37daf0d211f03fc459948b58a73d1d8d79744c991c5e14275f9e49b",
        "e29d6c9cb54f0c70b9dc313c9cb79b068d9744641352255d60dd3d433ec80b53");
    private static final List<String> COMBINED_OUTPUT = List.of(
        "e30023274d96f0817eacc3f202b41b2607200744fa10f0409c410e38fe1517b0",
        "5d4b712fbf9d38a13468ec6b3ba58a66e27a78429e7b3b2fb9b0afb399d9c95b");

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static DexBackedDexFile dex(byte[] data) {
        return new DexBackedDexFile(API, ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN));
    }

    private static Map<String,ClassDef> load(String path, boolean output) throws Exception {
        Set<String> keep = new HashSet<>(List.of(HELPER, STRATEGY, SAF));
        if (!output) {
            Collections.addAll(keep, ABILITY, ASSEM, HOX, MAIN, STATE, STATE_BASE, PAGE,
                PAGER_ITEM, OUTER, OUTER_ASSEM, BASE, "LX/07sS;", "LX/038j;", "LX/02oD;",
                "LX/02LF;", "LX/01Yt;", "Lcom/bytedance/ies/foundation/activity/BaseActivity;",
                "Landroidx/activity/ComponentActivity;");
            for (String[] row : METHODS) keep.add(row[0]);
        }
        Map<String,ClassDef> classes = new HashMap<>();
        try (ZipFile apk = new ZipFile(path)) {
            Enumeration<? extends ZipEntry> entries = apk.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (!entry.getName().matches("classes[0-9]*\\.dex")) continue;
                try (InputStream in = apk.getInputStream(entry)) {
                    for (ClassDef c : dex(in.readAllBytes()).getClasses()) {
                        if (keep.remove(c.getType())) classes.put(c.getType(), ImmutableClassDef.of(c));
                    }
                }
                if (keep.isEmpty()) break;
            }
        }
        require(keep.isEmpty(), "Missing Back classes " + keep);
        return classes;
    }

    private static Method back(ClassDef owner) {
        if (STRATEGY.equals(owner.getType())) return method(owner, "onBackPress", "", "V");
        return method(owner, "onBackPressed", "", HELPER.equals(owner.getType()) ? "Z" : "V");
    }

    private static List<String> hashes(Map<String,? extends ClassDef> classes) {
        return List.of(digest(back(classes.get(HELPER))), digest(back(classes.get(STRATEGY))));
    }

    // Use the two actual Feed tab navigation transformations from the dependency.
    private static void metra(MutableClass helper, MutableClass strategy) {
        FeedTabNavigationPatchKt.answerBackWithStartPage((MutableMethod) back(strategy));
        FeedTabNavigationPatchKt.leaveOnFirstBack((MutableMethod) back(helper));
    }

    private static Map<String,ClassDef> metraInput(Map<String,ClassDef> stock) {
        MutableClass helper = new MutableClass(stock.get(HELPER));
        MutableClass strategy = new MutableClass(stock.get(STRATEGY));
        metra(helper, strategy);
        Map<String,ClassDef> result = new HashMap<>(stock);
        result.put(HELPER, ImmutableClassDef.of(helper));
        result.put(STRATEGY, ImmutableClassDef.of(strategy));
        require(hashes(result).equals(METRA_INPUT), "Unexpected Metra input " + hashes(result));
        return result;
    }

    private static Map<String,ClassDef> patch(Map<String,ClassDef> input, boolean metraLast) throws Exception {
        Map<String,MutableClass> edits = new HashMap<>();
        apply(input, type -> edits.computeIfAbsent(type, t -> new MutableClass(input.get(t))));
        if (metraLast) metra(edits.get(HELPER), edits.get(STRATEGY));
        MemoryDataStore bytes = new MemoryDataStore();
        DexPool.writeTo(bytes, new ImmutableDexFile(API, edits.values()));
        Map<String,ClassDef> result = new HashMap<>();
        for (ClassDef c : dex(bytes.getData()).getClasses()) result.put(c.getType(), c);
        return result;
    }

    private static void reject(String example, String reason, Runnable action) {
        try {
            action.run();
            throw new AssertionError("Unexpectedly accepted " + example);
        } catch (IllegalStateException expected) {
            require(expected.getMessage().contains(reason), "Unexpected rejection " + expected);
            System.out.println("PASS refused " + example + " (" + expected.getMessage() + ")");
        }
    }

    private static void rejectEdits(Map<String,ClassDef> source, String type, int... indices) {
        for (int index : indices) {
            Map<String,ClassDef> bad = new HashMap<>(source);
            MutableClass owner = new MutableClass(source.get(type));
            MutableMethod changed = (MutableMethod) back(owner);
            changed.getImplementation().replaceInstruction(index, new BuilderInstruction10x(Opcode.NOP));
            bad.put(type, ImmutableClassDef.of(owner));
            reject(type + " edited at #" + index, "native code changed " + type, () -> verify(bad));
        }
    }

    private static List<Instruction> code(ClassDef owner) {
        List<Instruction> result = new ArrayList<>();
        back(owner).getImplementation().getInstructions().forEach(result::add);
        return result;
    }

    private static boolean register(Instruction i, Opcode op, int reg) {
        return i.getOpcode() == op && ((OneRegisterInstruction) i).getRegisterA() == reg;
    }

    private static void branch(List<Instruction> ins, int from, int to, Opcode op) {
        int units = 0;
        for (int i = Math.min(from,to); i < Math.max(from,to); i++) units += ins.get(i).getCodeUnits();
        Instruction branch = ins.get(from);
        require(register(branch, op, 0) && ((OffsetInstruction) branch).getCodeOffset() ==
                (from < to ? units : -units), "Incorrect branch #" + from + " to #" + to);
    }

    private static boolean hiro(Instruction i, String name, int arg, String result) {
        return i.getOpcode() == Opcode.INVOKE_STATIC && i instanceof FiveRegisterInstruction call
            && call.getRegisterCount() == 1 && (arg < 0 || call.getRegisterC() == arg)
            && (RUNTIME + "->" + name + "(" + ACTIVITY + ")" + result)
                .equals(((ReferenceInstruction) i).getReference().toString());
    }

    private static void navigation(List<Instruction> ins, int index, String signature, int reg, Opcode move) {
        Instruction i = ins.get(index);
        require(i.getOpcode() == Opcode.INVOKE_STATIC_RANGE && i instanceof RegisterRangeInstruction call
            && call.getRegisterCount() == 1 && call.getStartRegister() == reg
            && (NAV + signature).equals(((ReferenceInstruction) i).getReference().toString())
            && (move == null || register(ins.get(index + 1), move, reg)), "Incorrect " + signature);
    }

    private static void audit(Map<String,ClassDef> out, boolean paired) {
        List<Instruction> h = code(out.get(HELPER));
        branch(h, 24, paired ? 113 : 111, Opcode.IF_NEZ);
        require(register(h.get(25), Opcode.IGET_OBJECT, 0)
            && ((TwoRegisterInstruction) h.get(25)).getRegisterB() == 5
            && (BASE + "->LIZ:" + ACTIVITY).equals(((ReferenceInstruction) h.get(25)).getReference().toString())
            && hiro(h.get(26), "skipTikTokDoubleBack", 0, "Z")
            && register(h.get(27), Opcode.MOVE_RESULT, 0), "Incorrect interceptor boundary");
        branch(h, 28, 30, Opcode.IF_EQZ);
        require(register(h.get(29), Opcode.RETURN, 14), "Incorrect false return");

        List<Instruction> s = code(out.get(STRATEGY));
        int gate = paired ? 49 : 46;
        branch(s, gate - 5, gate, Opcode.IF_EQZ);
        branch(s, gate - 2, gate, Opcode.IF_EQZ);
        require(hiro(s.get(gate), "tryTikTokRootBack", 4, "Z")
            && register(s.get(gate + 1), Opcode.MOVE_RESULT, 0), "Incorrect root decision");
        branch(s, gate + 2, paired ? 30 : 27, Opcode.IF_NEZ);
        require(code(out.get(SAF)).stream().filter(i -> hiro(i, "enterTikTokBack", -1, "V")).count() == 1,
            "Expected exactly one SAF entry");
        if (paired) {
            navigation(h, 88, "BackExit;->pastTheGap(I)I", 10, Opcode.MOVE_RESULT);
            navigation(h, 137, "BackExit;->skipAgainToast(I)I", 0, Opcode.MOVE_RESULT);
            navigation(s, 23, "StartPage;->backPressedOn(Ljava/lang/String;)V", 0, null);
            navigation(s, 26, "StartPage;->leaveOnBack(I)I", 0, Opcode.MOVE_RESULT);
            navigation(s, 61, "StartPage;->backTab(Ljava/lang/String;)Ljava/lang/String;", 0, Opcode.MOVE_RESULT_OBJECT);
        }
        List<String> actual = hashes(out);
        require(actual.equals(paired ? COMBINED_OUTPUT : HIRO_OUTPUT), "Unexpected Back output " + actual);
        System.out.println("PASS " + (paired ? "combined" : "OneBack only") + " DEX " + actual);
    }

    private static void test(Map<String,ClassDef> stock) throws Exception {
        require(!verify(stock), "Expected stock profile");
        Map<String,ClassDef> paired = metraInput(stock);
        require(verify(paired), "Expected both Metra edits");
        for (String type : List.of(HELPER, STRATEGY)) {
            Map<String,ClassDef> partial = new HashMap<>(stock);
            partial.put(type, paired.get(type));
            reject("only " + type + " modified by Metra", "incomplete Feed tab navigation edits",
                () -> verify(partial));
        }
        rejectEdits(stock, HELPER, 24);
        rejectEdits(stock, STRATEGY, 41);
        rejectEdits(paired, HELPER, 84, 133);
        rejectEdits(paired, STRATEGY, 23, 27, 47, 58);
        reject("47.4.3", "expected original global 48.1.3", () -> target(PKG, "47.4.3"));

        audit(patch(stock, false), false);
        Map<String,ClassDef> metraFirst = patch(paired, false);
        Map<String,ClassDef> hiroFirst = patch(stock, true);
        audit(metraFirst, true);
        audit(hiroFirst, true);
        require(hashes(metraFirst).equals(hashes(hiroFirst)), "Back methods vary with patch order");
        require(digest(back(metraFirst.get(SAF))).equals(digest(back(hiroFirst.get(SAF)))),
            "SAF entry varies with patch order");
        System.out.println("PASS " + METHODS.length + " original fingerprints and both navigation orders");
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("Expected mode and APK path");
        switch (args[0]) {
            case "test" -> test(load(args[1], false));
            case "output" -> audit(load(args[1], true), true);
            case "stock-output" -> audit(load(args[1], true), false);
            default -> throw new IllegalArgumentException("Unknown mode " + args[0]);
        }
    }
}

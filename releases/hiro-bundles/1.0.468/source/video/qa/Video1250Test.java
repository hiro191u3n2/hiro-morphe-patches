package app.hiro.newx.video;

import static app.hiro.newx.video.Video1250.*;
import static app.hiro.newx.video.SharedVideoPatch.LIST_OF;
import app.hiro.newxui.patches.ChatRecommendationsHook;
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import java.io.File;
import java.nio.file.Files;
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile;
import java.util.*;

/** Give an unpatched APK as first argument. Optional remaining arguments are rebuilt APKs. */
public final class Video1250Test {
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    static String ref(Instruction i) { return ChatRecommendationsHook.ref(i); }
    static MutableMethod get(MutableClass type, String name) {
        MutableMethod out = null;
        for (MutableMethod m : type.getMethods())
            if (name.equals(m.getName()) && SharedVideoPatch.LIST.equals(m.getReturnType())) {
                check(out == null, "Multiple handlers");
                out = m;
            }
        check(out != null, "Missing handler");
        return out;
    }

    static void verify(MutableMethod m, int p, int idRegister) {
        var c = ChatRecommendationsHook.code(m);
        check(c.get(p - 1).getOpcode() == Opcode.MOVE_RESULT_WIDE &&
              ((OneRegisterInstruction)c.get(p - 1)).getRegisterA() == idRegister, "Parsed post ID");
        check("postId".equals(ref(c.get(p - 11))), "Native post route");
        int at = 0;
        int[] address = new int[c.size()];
        for (int i = 0; i < c.size(); i++) { address[i] = at; at += c.get(i).getCodeUnits(); }
        for (int i : new int[] {p - 7, p - 3}) {
            check(c.get(i).getOpcode() == Opcode.IF_EQZ, "Missing or invalid post guard");
            int target = address[i] + ((OffsetInstruction)c.get(i)).getCodeOffset();
            check(target > address[p + 10] && Arrays.binarySearch(address, target) >= 0,
                "Missing and invalid IDs skip the new route");
        }
        Opcode[] sequence = {Opcode.MOVE_WIDE_FROM16, Opcode.NEW_INSTANCE, Opcode.CONST_4, Opcode.CONST_4,
                Opcode.CONST_4, Opcode.CONST_4, Opcode.CONST_16, Opcode.INVOKE_DIRECT_RANGE, Opcode.INVOKE_STATIC,
                Opcode.MOVE_RESULT_OBJECT, Opcode.RETURN_OBJECT};
        for (int i = 0; i < sequence.length; i++) check(c.get(p + i).getOpcode() == sequence[i], "Route opcode " + i);
        check(DETAIL.equals(ref(c.get(p + 1))), "Post destination");
        check(CONSTRUCTOR.toString().equals(ref(c.get(p + 7))), "Constructor");
        check(LIST_OF.toString().equals(ref(c.get(p + 8))), "List constructor");
        var init = (RegisterRangeInstruction)c.get(p + 7);
        check(init.getStartRegister() == 0 && init.getRegisterCount() == 8, "Native constructor registers");
        for (int i = 2; i <= 6; ++i) {
            check(((OneRegisterInstruction)c.get(p + i)).getRegisterA() == i + 1, "Constructor argument register");
            check(((NarrowLiteralInstruction)c.get(p + i)).getNarrowLiteral() == (i == 6 ? 28 : 0), "Default values");
        }
        for (int i : new int[]{1, 9, 10}) check(((OneRegisterInstruction)c.get(p + i)).getRegisterA() == 0, "Result register");
        var list = (FiveRegisterInstruction)c.get(p + 8);
        check(list.getRegisterCount() == 1 && list.getRegisterC() == 0, "Returns a singleton post");
        for (long id : new long[]{1L, 4294967297L, 2012345678901234567L, Long.MAX_VALUE}) {
            int[] regs = new int[m.getImplementation().getRegisterCount()];
            regs[idRegister] = (int)id;
            regs[idRegister + 1] = (int)(id >>> 32);
            var move = (TwoRegisterInstruction)c.get(p);
            System.arraycopy(regs, move.getRegisterB(), regs, move.getRegisterA(), 2);
            regs[0] = -1;
            check((Integer.toUnsignedLong(regs[1]) | ((long)regs[2] << 32)) == id, "64-bit post ID");
        }
    }

    static void test(String apk, boolean applied) throws Exception {
        var wanted = Set.of(DETAIL, TAB, CALLBACK);
        Map<String,ClassDef> classes = new HashMap<>();
        var dex = DexFileFactory.loadDexContainer(new File(apk), Opcodes.forApi(28));
        for (String name : dex.getDexEntryNames())
            for (ClassDef c : dex.getEntry(name).getDexFile().getClasses())
                if (wanted.contains(c.getType())) check(classes.put(c.getType(), c) == null, "Duplicate target");
        check(classes.keySet().equals(wanted), "All X classes found");
        var constructors = classes.get(DETAIL).getDirectMethods();
        MutableClass tabClass = new MutableClass(classes.get(TAB)), callbackClass = new MutableClass(classes.get(CALLBACK));
        MutableMethod tab = get(tabClass, "d"), callback = get(callbackClass, "a");
        if (!applied) {
            int t = ChatRecommendationsHook.code(tab).size(), b = ChatRecommendationsHook.code(callback).size();
            edit(constructors, tab, callback);
            check(ChatRecommendationsHook.code(tab).size() == t + 11 &&
                  ChatRecommendationsHook.code(callback).size() == b + 11, "Two edits only");
            MutableMethod untouched = get(new MutableClass(classes.get(TAB)), "d");
            try {
                edit(constructors, untouched, callback);
                throw new AssertionError("Already edited input accepted");
            } catch (IllegalStateException expected) {
                check(TAB_HASH.equals(ChatRecommendationsHook.fingerprint(ChatRecommendationsHook.code(untouched))),
                    "Do not edit either route if a guard fails");
            }
        }
        verify(tab, 33, 0);
        verify(callback, 81, 9);
        System.out.println("PASS " + (applied ? "rebuilt" : "source") + " X 12.50 video routes, ID guards, 64-bit copy and post defaults");
        if (!applied) {
            var dexPath = Files.createTempFile("video1250-", ".dex");
            try {
                var rewritten = new ImmutableDexFile(Opcodes.forApi(28), List.of(tabClass, callbackClass, classes.get(DETAIL)));
                DexFileFactory.writeDexFile(dexPath.toString(), rewritten);
                test(dexPath.toString(), true);
            } finally {
                Files.deleteIfExists(dexPath);
            }
        }
    }
    public static void main(String[] args) throws Exception {
        test(args[0], false);
        for (int i = 1; i < args.length; i++) test(args[i], true);
    }
}

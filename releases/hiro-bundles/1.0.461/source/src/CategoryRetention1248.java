package app.hiro.newx.patches;

import app.morphe.patcher.StringComparisonType;
import app.morphe.patcher.patch.BytecodePatchContext;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import java.util.*;
import kotlin.Unit;

/** Resolve the linked startup, apply, clear and read methods by their native preference operations. */
final class CategoryRetention1248 {
    static final String VERSION = "12.48.1-prod.01";
    static final String SAVED = "for_you_snoozed_topic_ids";
    private static final String EXPIRY = "for_you_snoozed_topic_ids_expiration";
    private static final String PERIOD = "co_timeline_reset_period_minutes";
    private static final String MODE = "co_timeline_snooze_mode_enabled";
    private static final String STRING = "Ljava/lang/String;";
    private static final String PREF = "Lcom/x/common/api/q;";
    private static final String EDITOR = "Lcom/x/common/api/p;";
    private static final String INSTANT = "Lkotlin/time/Instant;";
    private static final String REMOVE = EDITOR + "->remove(" + STRING + ")V";
    private static final String SAVE = EDITOR + "->putString(" + STRING + STRING + ")V";
    private static final String SAVE_EXPIRY = EDITOR + "->w(J" + STRING + ")V";
    private static final String GET_EXPIRY = PREF + "->getLong(" + STRING + "J)J";

    private static final String EDIT = PREF + "->e()" + EDITOR;
    private static final String READ = PREF + "->b(" + STRING + ")" + STRING;

    static Unit apply(BytecodePatchContext context) {
        List<ClassDef> current = new ArrayList<>();
        for (ClassDef cls : context.classDefByStrings(SAVED, StringComparisonType.EQUALS)) {
            current.add(context.mutableClassDefBy(cls.getType()));
        }
        Plan plan = resolve(current);
        NewXKeepCategoriesPatch.nop((MutableMethod) plan.startup, plan.startIndex, 3);
        NewXKeepCategoriesPatch.nop((MutableMethod) plan.reader, plan.expiryIndex, 2);
        return Unit.INSTANCE;
    }

    static final class Plan {
        final Method startup, reader;
        final int startIndex, expiryIndex;
        Plan(Method startup, Method reader, int startIndex, int expiryIndex) {
            this.startup = startup;
            this.reader = reader;
            this.startIndex = startIndex;
            this.expiryIndex = expiryIndex;
        }
    }

    static Plan resolve(Iterable<? extends ClassDef> classes) {
        Method apply = null, clear = null, reader = null;
        ClassDef timeline = null;
        for (ClassDef cls : classes) {
            for (Method method : cls.getMethods()) {
                if (method.getImplementation() == null) continue;
                List<Instruction> code = NewXKeepCategoriesPatch.code(method);
                if (stringIndex(code, SAVED) < 0 || stringIndex(code, EXPIRY) < 0) continue;
                if (isSignature(method, "V", 1) && stringIndex(code, PERIOD) >= 0
                        && count(code, SAVE) == 1 && count(code, SAVE_EXPIRY) == 1) {
                    validateSave(code);
                    require(apply == null, "ambiguous category saver");
                    apply = method;
                    timeline = cls;
                } else if (isSignature(method, "V", 0) && count(code, REMOVE) == 2) {
                    validateClear(code);
                    require(clear == null, "ambiguous category reset");
                    clear = method;
                } else if (isSignature(method, "Ljava/util/List;", 0) && count(code, GET_EXPIRY) == 1
                        && count(code, REMOVE) == 2) {
                    require(reader == null, "ambiguous category reader");
                    reader = method;
                }
            }
        }
        require(apply != null && clear != null && reader != null, "native category save/reset/read paths changed");
        require(count(NewXKeepCategoriesPatch.code(apply), clear.toString()) == 2, "manual reset calls changed");
        List<Instruction> readCode = NewXKeepCategoriesPatch.code(reader);
        String field = null;
        for (int i = 1; i < readCode.size(); i++) {
            Instruction load = readCode.get(i - 1), cast = readCode.get(i);
            if (load.getOpcode() == Opcode.IGET_OBJECT && cast.getOpcode() == Opcode.CHECK_CAST
                    && reg(load) == reg(cast) && reference(cast).equals(clear.getDefiningClass())
                    && ref(load) instanceof FieldReference
                    && ((FieldReference) ref(load)).getDefiningClass().equals(reader.getDefiningClass())) {
                require(field == null, "ambiguous category repository field");
                field = reference(load);
            }
        }
        require(field != null, "reader does not use the reset preferences");
        Method startup = null;
        for (Method method : timeline.getMethods()) {
            if (!method.getName().equals("<init>") || method.getImplementation() == null) continue;
            List<Instruction> code = NewXKeepCategoriesPatch.code(method);
            if (stringIndex(code, PERIOD) >= 0 && stringIndex(code, MODE) >= 0) {
                require(startup == null, "ambiguous timeline constructor");
                startup = method;
            }
        }
        require(startup != null, "missing timeline constructor");
        List<Instruction> startCode = NewXKeepCategoriesPatch.code(startup);
        int start = index(startCode, clear.toString());
        require(count(startCode, clear.toString()) == 1 && start >= 3 && start + 1 < startCode.size(),
                "startup does not uniquely call the native reset");
        Instruction load = startCode.get(start - 2), cast = startCode.get(start - 1), invoke = startCode.get(start);
        require(startCode.get(start - 3).getOpcode() == Opcode.IF_EQZ
                && target(startCode, start - 3) == start + 1
                && startCode.get(start + 1).getOpcode() == Opcode.IF_EQZ
                && load.getOpcode() == Opcode.IGET_OBJECT && reference(load).equals(field)
                && cast.getOpcode() == Opcode.CHECK_CAST && reference(cast).equals(clear.getDefiningClass())
                && invoke.getOpcode() == Opcode.INVOKE_VIRTUAL && invoke.getCodeUnits() == 3
                && reg(load) == reg(cast) && reg(cast) == arg(invoke, 0), "startup reset branch changed");
        return new Plan(startup, reader, start, expiryBranch(readCode));
    }

    private static void validateSave(List<Instruction> code) {
        int key = stringIndex(code, SAVED), expiry = stringIndex(code, EXPIRY);
        int save = index(code, SAVE), saveExpiry = index(code, SAVE_EXPIRY);
        require(save == key + 1 && saveExpiry > expiry && save < expiry
                && arg(code.get(save), 1) == reg(code.get(key))
                && arg(code.get(saveExpiry), 3) == reg(code.get(expiry))
                && saveExpiry + 1 < code.size() && reference(code.get(saveExpiry + 1)).equals(EDITOR + "->apply()V")
                && arg(code.get(save), 0) == arg(code.get(saveExpiry), 0),
                "category saver no longer writes both keys to the same editor");
    }

    private static void validateClear(List<Instruction> code) {
        require(code.size() == 9 && reference(code.get(1)).equals(EDIT)
                && reference(code.get(7)).equals(EDITOR + "->commit()V")
                && code.get(8).getOpcode() == Opcode.RETURN_VOID, "manual reset editor changed");
        for (String key : Arrays.asList(SAVED, EXPIRY)) {
            int keyIndex = stringIndex(code, key);
            require(keyIndex + 1 < code.size() && reference(code.get(keyIndex + 1)).equals(REMOVE)
                    && arg(code.get(keyIndex + 1), 1) == reg(code.get(keyIndex)),
                    "native reset no longer removes the expected keys");
        }
    }

    private static int expiryBranch(List<Instruction> code) {
        int key = stringIndex(code, SAVED), expiry = stringIndex(code, EXPIRY);
        int get = index(code, GET_EXPIRY), branch = key + 1;
        int now = -1;
        for (int i = 0; i + 1 < expiry; i++) {
            if (reference(code.get(i)).endsWith("->now()" + INSTANT)) {
                require(now < 0, "ambiguous clock read");
                now = i;
            }
        }
        require(now >= 0 && code.get(now + 1).getOpcode() == Opcode.MOVE_RESULT_OBJECT
                && expiry < get && get + 6 == key
                && branch + 5 < code.size(), "changed category expiry calculation");
        Instruction getLong = code.get(get), compare = code.get(key - 2);
        require(getLong.getOpcode() == Opcode.INVOKE_INTERFACE && arg(getLong, 1) == reg(code.get(expiry))
                && code.get(get + 1).getOpcode() == Opcode.MOVE_RESULT_WIDE
                && hasPrototype(code.get(get + 2), "Lkotlin/time/Instant$Companion;", "(J)" + INSTANT)
                && arg(code.get(get + 2), 0) == reg(code.get(get + 1))
                && code.get(get + 3).getOpcode() == Opcode.MOVE_RESULT_OBJECT
                && hasPrototype(compare, INSTANT, "(" + INSTANT + ")I")
                && arg(compare, 0) == reg(code.get(now + 1))
                && arg(compare, 1) == reg(code.get(get + 3))
                && code.get(key - 1).getOpcode() == Opcode.MOVE_RESULT
                && code.get(branch).getOpcode() == Opcode.IF_GEZ
                && reg(code.get(branch)) == reg(code.get(key - 1)) && code.get(branch).getCodeUnits() == 2,
                "changed expiry comparison");
        int oldClear = branch + 4;
        Instruction read = code.get(branch + 1), jump = code.get(branch + 3), editor = code.get(oldClear);
        require(target(code, branch) == oldClear
                && read.getOpcode() == Opcode.INVOKE_INTERFACE && reference(read).equals(READ)
                && arg(read, 1) == reg(code.get(key)) && code.get(branch + 2).getOpcode() == Opcode.MOVE_RESULT_OBJECT
                && (jump.getOpcode() == Opcode.GOTO || jump.getOpcode() == Opcode.GOTO_16)
                && editor.getOpcode() == Opcode.INVOKE_INTERFACE && reference(editor).equals(EDIT)
                && arg(editor, 0) == arg(read, 0), "changed saved value / clear branch");
        int join = target(code, branch + 3);
        int removeSaved = index(code, REMOVE), removeExpiry = removeSaved + 1;
        require(removeSaved > oldClear && removeExpiry < join && join < code.size()
                && reference(code.get(removeExpiry)).equals(REMOVE)
                && removeExpiry + 3 == join && reference(code.get(removeExpiry + 1)).equals(EDITOR + "->apply()V")
                && arg(code.get(removeSaved), 1) == reg(code.get(key))
                && arg(code.get(removeExpiry), 1) == reg(code.get(expiry))
                && arg(code.get(removeExpiry), 0) == arg(code.get(removeSaved), 0)
                && code.get(join).getOpcode() == Opcode.IF_NEZ
                && reg(code.get(join)) == reg(code.get(branch + 2)), "expiry no longer clears the two saved keys");
        return branch;
    }

    private static boolean isSignature(Method method, String result, int arguments) {
        return result.equals(method.getReturnType()) && arguments == method.getParameterTypes().size();
    }
    private static int stringIndex(List<Instruction> code, String literal) {
        for (int i = 0; i < code.size(); i++) {
            Reference ref = ref(code.get(i));
            if (ref instanceof StringReference && literal.equals(((StringReference) ref).getString())) return i;
        }
        return -1;
    }
    private static int index(List<Instruction> code, String signature) {
        for (int i = 0; i < code.size(); i++) if (reference(code.get(i)).equals(signature)) return i;
        return -1;
    }
    private static int count(List<Instruction> code, String signature) {
        int count = 0;
        for (Instruction i : code) if (reference(i).equals(signature)) count++;
        return count;
    }
    private static int target(List<Instruction> code, int branch) {
        int delta = ((OffsetInstruction) code.get(branch)).getCodeOffset();
        for (int i = branch; i < code.size() && delta >= 0; i++) {
            if (delta == 0) return i;
            delta -= code.get(i).getCodeUnits();
        }
        return -1;
    }
    private static Reference ref(Instruction i) {
        return i instanceof ReferenceInstruction ? ((ReferenceInstruction) i).getReference() : null;
    }
    private static String reference(Instruction i) {
        Reference ref = ref(i);
        return ref == null ? "" : ref.toString();
    }
    private static boolean hasPrototype(Instruction i, String owner, String descriptor) {
        if (!(ref(i) instanceof MethodReference)) return false;
        MethodReference method = (MethodReference) ref(i);
        return method.getDefiningClass().equals(owner) && method.toString().endsWith(descriptor);
    }
    private static int reg(Instruction i) {
        return ((OneRegisterInstruction) i).getRegisterA();
    }
    private static int arg(Instruction i, int n) {
        if (!(i instanceof FiveRegisterInstruction)) return -1;
        FiveRegisterInstruction invoke = (FiveRegisterInstruction) i;
        if (n >= invoke.getRegisterCount()) return -1;
        switch (n) {
            case 0: return invoke.getRegisterC();
            case 1: return invoke.getRegisterD();
            case 3: return invoke.getRegisterF();
            default: throw new IllegalArgumentException("unsupported argument position");
        }
    }
    private static void require(boolean passed, String error) {
        if (!passed) throw new IllegalStateException("NewX category retention: " + error);
    }
}

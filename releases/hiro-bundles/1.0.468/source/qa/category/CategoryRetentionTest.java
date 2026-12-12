package app.hiro.newx.patches;

import app.morphe.patcher.util.proxy.mutableTypes.MutableClass;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import app.hiro.newxui.patches.ChatRecommendationsHook;
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.StringReference;
import java.io.File;
import java.util.*;

/** Run on an unmodified base APK. Check exact matched instruction changes and adverse inputs. */
public final class CategoryRetentionTest {
    private static List<ClassDef> classes(String apk) throws Exception {
        List<ClassDef> matches = new ArrayList<>();
        var container = DexFileFactory.loadDexContainer(new File(apk), Opcodes.forApi(37));
        for (String name : container.getDexEntryNames()) {
            var dex = container.getEntry(name).getDexFile();
            if (dex.getStringReferences().stream().noneMatch(s -> s.getString().equals(CategoryRetention1250.SAVED))) continue;
            for (var cls : dex.getClasses()) {
                boolean matched = false;
                for (var method : cls.getMethods()) {
                    if (method.getImplementation() == null) continue;
                    for (var insn : method.getImplementation().getInstructions()) {
                        if (insn instanceof ReferenceInstruction ref && ref.getReference() instanceof StringReference s
                                && s.getString().equals(CategoryRetention1250.SAVED)) {
                            matched = true;
                            break;
                        }
                    }
                    if (matched) break;
                }
                if (matched) matches.add(cls);
            }
        }
        return matches;
    }
    private static void expectFailure(List<ClassDef> inputs) {
        try { CategoryRetention1250.resolve(inputs); }
        catch (IllegalStateException expected) { return; }
        throw new AssertionError("accepted an unsafe or partial input");
    }
    private static void verifyEdit(Method method, int index, int width) {
        MutableMethod target = new MutableMethod(method);
        var before = NewXKeepCategoriesPatch.code(target);
        NewXKeepCategoriesPatch.nop(target, index, width);
        var after = NewXKeepCategoriesPatch.code(target);
        if (after.size() != before.size() + width - 1) throw new AssertionError("edit width");
        for (int i = index; i < index + width; i++)
            if (after.get(i).getOpcode() != Opcode.NOP) throw new AssertionError("unexpected mutation");
        if (!ChatRecommendationsHook.fingerprint(before.subList(0, index))
                    .equals(ChatRecommendationsHook.fingerprint(after.subList(0, index)))
                || !ChatRecommendationsHook.fingerprint(before.subList(index + 1, before.size()))
                    .equals(ChatRecommendationsHook.fingerprint(after.subList(index + width, after.size()))))
            throw new AssertionError("neighbor or branch changed");
    }
    public static void main(String[] args) throws Exception {
        List<ClassDef> current = classes(args[0]);
        var plan = CategoryRetention1250.resolve(current);
        verifyEdit(plan.startup, plan.startIndex, 3);
        verifyEdit(plan.reader, plan.expiryIndex, 2);
        if (args.length > 1 && (plan.startIndex != Integer.parseInt(args[1]) || plan.expiryIndex != Integer.parseInt(args[2])))
            throw new AssertionError("resolved edit differs from original validated edit");
        List<ClassDef> extra = new ArrayList<>(current);
        extra.addAll(current);
        expectFailure(extra);
        for (var c : current) {
            List<ClassDef> partial = new ArrayList<>(current);
            partial.remove(c);
            if (c.getType().equals(plan.startup.getDefiningClass()) || c.getType().equals(plan.reader.getDefiningClass())) {
                expectFailure(partial);
                MutableClass altered = new MutableClass(c);
                boolean startup = c.getType().equals(plan.startup.getDefiningClass());
                Method chosen = startup ? plan.startup : plan.reader;
                int index = startup ? plan.startIndex : plan.expiryIndex;
                for (MutableMethod m : altered.getMethods()) if (m.equals(chosen)) {
                    NewXKeepCategoriesPatch.nop(m, index, startup ? 3 : 2);
                }
                partial.add(altered);
                expectFailure(partial);
            } else {
                expectFailure(partial);
            }
        }
        System.out.println("PASS " + plan.startup.getDefiningClass() + " startup @" + plan.startIndex
                + " / " + plan.reader + " expiry branch @" + plan.expiryIndex
                + "; equal-width edits, all other instructions and branch offsets checked; ambiguity, missing and altered targets rejected");
    }
}

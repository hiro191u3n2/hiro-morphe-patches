package app.hiro.knot.patches;

import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.List;
import kotlin.Unit;

/** One anonymous dependency for the ten options providers. No extra Manager selection. */
final class BadgeSupport {
    private static final String ROOT = "Lapp/zipper/knot/";
    private static final String UI = ROOT + "ui/settings/";
    private static final String ITEM = ROOT + "KnotConfig$Item;";
    private static final String VIEW = "Landroid/view/View;";
    private static final String CLICK = "Landroid/view/View$OnClickListener;";
    private static final String BADGE = UI + "HiroBadge;";
    static final BytecodePatch SHARED = PatchKt.bytecodePatch(null, null, false, builder -> {
        builder.extendWith(() -> BadgeSupport.class.getResourceAsStream("/extensions/knot_hiro_badge.mpe"));
        builder.execute(ctx -> {
            String version = ctx.getPackageMetadata().getVersionName();
            if (!"app.zipper.knot".equals(ctx.getPackageMetadata().getPackageName()) ||
                !("3.3.0".equals(version) || "3.2.0".equals(version))) throw unexpected();
            int matched = 0;
            for (Method method : ctx.mutableClassDefBy(UI + "SettingsPage;").getMethods()) {
                if (method.getName().equals("addToggleRow") && method.getParameterTypes().equals(List.of(ITEM))) {
                    toggle(((MutableMethod) method).getImplementation());
                    matched++;
                } else if (method.getName().equals("addPickerRow") &&
                        method.getParameterTypes().equals(List.of(ITEM, "Ljava/lang/CharSequence;", CLICK))) {
                    picker(((MutableMethod) method).getImplementation());
                    matched++;
                }
            }
            if (matched != 2) throw unexpected();
            return Unit.INSTANCE;
        });
        return Unit.INSTANCE;
    });

    private static IllegalStateException unexpected() {
        return new IllegalStateException("Knot: unsupported or already modified settings rows");
    }

    private static String target(Instruction ins) {
        return ins instanceof ReferenceInstruction ? ((ReferenceInstruction) ins).getReference().toString() : "";
    }

    private static int unique(MutableMethodImplementation method, String marker) {
        int found = -1;
        for (int i=0; i<method.getInstructions().size(); ++i) {
            Instruction ins = method.getInstructions().get(i);
            String ref = target(ins);
            if (ref.startsWith(BADGE)) throw unexpected();
            if (ref.equals(marker)) {
                if (found >= 0 || ins.getOpcode() != Opcode.INVOKE_VIRTUAL) throw unexpected();
                found = i;
            }
        }
        if (found < 0) throw unexpected();
        return found;
    }

    private static void bind(MutableMethodImplementation method, int at, int view, int item) {
        if (view == item || item < 0 || item > 15 || view < 0 || view > 15) throw unexpected();
        method.addInstruction(at, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 2, view, item, 0, 0, 0,
                new ImmutableMethodReference(BADGE, "bind", List.of(VIEW, ITEM), "V")));
    }

    private static void toggle(MutableMethodImplementation method) {
        // Bind immediately after listener setup. The following search tag reuses the item register.
        int at = unique(method, VIEW + "->setOnClickListener(" + CLICK + ")V");
        FiveRegisterInstruction setter = (FiveRegisterInstruction) method.getInstructions().get(at);
        Instruction next = method.getInstructions().get(at + 1);
        int item = method.getRegisterCount()-1;
        if (!target(next).equals(ITEM + "->label()Ljava/lang/String;") ||
            next.getOpcode() != Opcode.INVOKE_VIRTUAL || ((FiveRegisterInstruction)next).getRegisterC()!=item) throw unexpected();
        bind(method, at+1, setter.getRegisterC(), item);
    }

    private static void picker(MutableMethodImplementation method) {
        // Row.add() has already saved the search tag computed from the original label.
        int at = unique(method, UI + "SettingsViews$Row;->add()" + VIEW);
        Instruction result = method.getInstructions().get(at + 1);
        if (result.getOpcode()!=Opcode.MOVE_RESULT_OBJECT) throw unexpected();
        int view = ((OneRegisterInstruction)result).getRegisterA(), item = method.getRegisterCount()-3;
        Instruction check = method.getInstructions().get(at + 2);
        if (check.getOpcode()!=Opcode.IF_EQZ || ((OneRegisterInstruction)check).getRegisterA()!=view) throw unexpected();
        Instruction dependency = method.getInstructions().get(at+3);
        if (!target(dependency).equals(UI+"SettingsPage;->hasDependency("+ITEM+")Z") ||
            dependency.getOpcode()!=Opcode.INVOKE_STATIC || ((FiveRegisterInstruction)dependency).getRegisterC()!=item) throw unexpected();
        bind(method, at+2, view, item);
    }
}

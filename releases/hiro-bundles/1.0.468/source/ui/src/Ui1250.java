package app.hiro.newxui.patches;

import app.morphe.patcher.patch.BytecodePatchContext;
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.Label;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.Collections;

/** Verified 12.50.0 rendering boundaries for the existing four saved UI controls. */
public final class Ui1250 {
    public static final String CHAT = "Lcom/x/dm/convlist/t0;";
    public static final String TOP = "Lcom/x/ui/common/y3;";
    public static final String BOTTOM = "Lcom/x/main/tabs/n0;";
    public static final String CHAT_SHA = "416096b9777f751a89c8f25b18c85aa15fcd74c28a2fe9e6dccb88d561c0dab4";
    public static final String TOP_SHA = "af07b6ec965fdc732632f27d5aaa4426b40cb456da05ea5cc90209eade1e7e3f";
    public static final String BOTTOM_SHA = "fc81fe30f7bf084529921e6acd9f349ba409bea552145656cd875b4737a32768";
    public static final String VIEWS_SHA = "bf11e8ef077416387907dd3400e311351b7350f57c083ef38f2dad7a6ba920af";
    public static final String RESUME_SHA = "2e3784574ca55a53914b95bb8c3b513d7386eb3db381b26e18dc9f23cf7d8f67";
    private Ui1250() {}

    public static Method verified(ClassDef type, String name, String fingerprint) {
        UiOptionsPatch.require(type != null, "X 12.50.0の表示処理がありません: " + name);
        Method found = null;
        for (Method method : type.getMethods()) {
            if (name.equals(method.getName()) && method.getImplementation() != null
                    && fingerprint.equals(ChatRecommendationsHook.fingerprint(ChatRecommendationsHook.code(method)))) {
                if (found != null) throw new IllegalStateException("X 12.50.0の表示処理が重複しています");
                found = method;
            }
        }
        if (found == null) throw new IllegalStateException("X 12.50.0の表示処理が一致しません: " + type.getType() + "->" + name);
        return found;
    }

    static MutableMethod checked(MutableClass type, String name, String fingerprint) {
        return (MutableMethod) verified(type, name, fingerprint);
    }

    public static void verify(BytecodePatchContext context) {
        verifyActivity(context.classDefBy(UiOptionsPatch.MAIN));
        verified(context.classDefBy(CHAT), "invoke", CHAT_SHA);
        verified(context.classDefBy(TOP), "s", TOP_SHA);
        verified(context.classDefBy(BOTTOM), "v", BOTTOM_SHA);
        verified(context.classDefBy(View1250.TYPE), "c", VIEWS_SHA);
    }

    static Method verifyActivity(ClassDef type) {
        UiOptionsPatch.require(type != null && UiOptionsPatch.MAIN.equals(type.getType())
            && "Landroidx/appcompat/app/p;".equals(type.getSuperclass()), "MainActivityの継承が異なります");
        Method resume = verified(type, "onResume", RESUME_SHA);
        UiOptionsPatch.require(resume.getParameterTypes().isEmpty() && "V".equals(resume.getReturnType())
            && (resume.getAccessFlags() & 8) == 0 && resume.getImplementation().getRegisterCount() == 1,
            "MainActivity.onResumeが一致しません");
        return resume;
    }

    static void applyActivity(MutableClass type) {
        // 12.50 now implements onResume itself. Keep its super and j0 calls and bind
        // on the existing instance (p0 = v0) just before the original return.
        MutableMethod resume = (MutableMethod) verifyActivity(type);
        resume.getImplementation().addInstruction(2, new BuilderInstruction35c(
            Opcode.INVOKE_STATIC, 1, 0, 0, 0, 0, 0,
            new ImmutableMethodReference(UiOptionsPatch.REFRESH, "bind",
                Collections.singletonList("Landroid/app/Activity;"), "V")));
    }

    private static ImmutableMethodReference toggle(String key) {
        return new ImmutableMethodReference(UiOptionsPatch.OPTIONS, key, Collections.emptyList(), "Z");
    }

    public static void apply(BytecodePatchContext context) {
        applyActivity(context.mutableClassDefBy(UiOptionsPatch.MAIN));
        apply(context.mutableClassDefBy(CHAT), context.mutableClassDefBy(TOP),
                context.mutableClassDefBy(BOTTOM), context.mutableClassDefBy(View1250.TYPE));
    }

    static void apply(MutableClass chatClass, MutableClass topClass, MutableClass bottomClass, MutableClass viewsClass) {
        MutableMethodImplementation chat = checked(chatClass, "invoke", CHAT_SHA).getImplementation();
        MutableMethodImplementation top = checked(topClass, "s", TOP_SHA).getImplementation();
        MutableMethodImplementation bottom = checked(bottomClass, "v", BOTTOM_SHA).getImplementation();
        View1250.apply(viewsClass);

        // v5 and v6 hold lists. Use v14, assigned by the native block before any read.
        Label done = chat.newLabelForIndex(242);
        chat.addInstruction(146, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 0, 0, 0, 0, 0, 0, toggle("hideChatRecommendations")));
        chat.addInstruction(147, new BuilderInstruction11x(Opcode.MOVE_RESULT, 14));
        chat.addInstruction(148, new BuilderInstruction21t(Opcode.IF_NEZ, 14, done));

        // Compose groups have already closed here. v8 and v4 are dead on both return paths.
        Label normal = top.newLabelForIndex(43);
        top.addInstruction(43, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 0, 0, 0, 0, 0, 0, toggle("pinBars")));
        top.addInstruction(44, new BuilderInstruction11x(Opcode.MOVE_RESULT, 8));
        top.addInstruction(45, new BuilderInstruction21t(Opcode.IF_EQZ, 8, normal));
        String state = "Landroidx/compose/material3/te;";
        top.addInstruction(46, new BuilderInstruction35c(Opcode.INVOKE_INTERFACE, 1, 6, 0, 0, 0, 0,
                new ImmutableMethodReference("Landroidx/compose/material3/se;", "d", Collections.emptyList(), state)));
        top.addInstruction(47, new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 8));
        top.addInstruction(48, new BuilderInstruction11n(Opcode.CONST_4, 4, 0));
        top.addInstruction(49, new BuilderInstruction35c(Opcode.INVOKE_VIRTUAL, 2, 8, 4, 0, 0, 0,
                new ImmutableMethodReference(state, "b", Collections.singletonList("F"), "V")));
        top.addInstruction(50, new BuilderInstruction11x(Opcode.RETURN_OBJECT, 5));

        // The native false argument is dead after this visibility request.
        bottom.addInstruction(34, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 0, 0, 0, 0, 0, 0, toggle("pinBars")));
        bottom.addInstruction(35, new BuilderInstruction11x(Opcode.MOVE_RESULT, 3));
    }
}

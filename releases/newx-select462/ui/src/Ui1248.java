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

/** Verified 12.48.1 rendering boundaries for the existing four saved UI controls. */
public final class Ui1248 {
    public static final String CHAT = "Lcom/x/dm/convlist/p0;";
    public static final String TOP = "Lcom/x/ui/common/j5;";
    public static final String BOTTOM = "Lcom/x/main/tabs/n0;";
    public static final String CHAT_SHA = "30281c4959154b1729a16d1f2ce3a71b925181a9b006e172370ab4629a305f4c";
    public static final String TOP_SHA = "9e66034faba5f0d5047e8ffb47435321f076fc8b83918d01d1703231d3d53b32";
    public static final String BOTTOM_SHA = "cc06ce2a06772f8f8f7aeccca8522e57461f7f66b957fcd1fb3c0fd9045adcb0";
    public static final String VIEWS_SHA = "1c23a48081ce9292ddb3dd611a260c64446bcc3ebf3e29664a93cc2ae5e1ec63";
    private Ui1248() {}

    public static Method verified(ClassDef type, String name, String fingerprint) {
        Method found = null;
        for (Method method : type.getMethods()) {
            if (name.equals(method.getName()) && method.getImplementation() != null
                    && fingerprint.equals(ChatRecommendationsHook.fingerprint(ChatRecommendationsHook.code(method)))) {
                if (found != null) throw new IllegalStateException("X 12.48.1の表示処理が重複しています");
                found = method;
            }
        }
        if (found == null) throw new IllegalStateException("X 12.48.1の表示処理が一致しません: " + type.getType() + "->" + name);
        return found;
    }

    static MutableMethod checked(MutableClass type, String name, String fingerprint) {
        return (MutableMethod) verified(type, name, fingerprint);
    }

    public static void verify(BytecodePatchContext context) {
        verified(context.classDefBy(CHAT), "invoke", CHAT_SHA);
        verified(context.classDefBy(TOP), "s", TOP_SHA);
        verified(context.classDefBy(BOTTOM), "w", BOTTOM_SHA);
        verified(context.classDefBy(View1248.TYPE), "c", VIEWS_SHA);
    }

    private static ImmutableMethodReference toggle(String key) {
        return new ImmutableMethodReference(UiOptionsPatch.OPTIONS, key, Collections.emptyList(), "Z");
    }

    public static void apply(BytecodePatchContext context) {
        apply(context.mutableClassDefBy(CHAT), context.mutableClassDefBy(TOP),
                context.mutableClassDefBy(BOTTOM), context.mutableClassDefBy(View1248.TYPE));
    }

    static void apply(MutableClass chatClass, MutableClass topClass, MutableClass bottomClass, MutableClass viewsClass) {
        MutableMethodImplementation chat = checked(chatClass, "invoke", CHAT_SHA).getImplementation();
        MutableMethodImplementation top = checked(topClass, "s", TOP_SHA).getImplementation();
        MutableMethodImplementation bottom = checked(bottomClass, "w", BOTTOM_SHA).getImplementation();
        View1248.apply(viewsClass);

        // v5 is overwritten at the start of the native recommendation block.
        Label done = chat.newLabelForIndex(244);
        chat.addInstruction(146, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 0, 0, 0, 0, 0, 0, toggle("hideChatRecommendations")));
        chat.addInstruction(147, new BuilderInstruction11x(Opcode.MOVE_RESULT, 5));
        chat.addInstruction(148, new BuilderInstruction21t(Opcode.IF_NEZ, 5, done));

        // Compose groups have already closed here. v8 and v4 are dead on both return paths.
        Label normal = top.newLabelForIndex(43);
        top.addInstruction(43, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 0, 0, 0, 0, 0, 0, toggle("pinBars")));
        top.addInstruction(44, new BuilderInstruction11x(Opcode.MOVE_RESULT, 8));
        top.addInstruction(45, new BuilderInstruction21t(Opcode.IF_EQZ, 8, normal));
        String state = "Landroidx/compose/material3/ze;";
        top.addInstruction(46, new BuilderInstruction35c(Opcode.INVOKE_INTERFACE, 1, 6, 0, 0, 0, 0,
                new ImmutableMethodReference("Landroidx/compose/material3/ye;", "d", Collections.emptyList(), state)));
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

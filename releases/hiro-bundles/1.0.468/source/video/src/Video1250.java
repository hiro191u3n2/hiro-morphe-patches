package app.hiro.newx.video;

import static app.hiro.newx.video.SharedVideoPatch.*;
import app.hiro.newxui.patches.ChatRecommendationsHook;
import app.hiro.x1248.Targets;
import app.morphe.patcher.patch.BytecodePatchContext;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.BuilderInstruction;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableTypeReference;
import java.util.Arrays;
import java.util.List;
import kotlin.Unit;

/** X 12.50.0 has a new FromId type, action type and nullable decimal parser. */
final class Video1250 {
    static final String DETAIL = "Lcom/x/navigation/yn;";
    static final String TAB = "Lcom/x/video/tab/deeplink/c;";
    static final String CALLBACK = "Lcom/x/calling/deeplink/a;";
    static final String TAB_HASH = "493427632e87dc15d2739bc5eddc0c053c81d5f8e9376f4b0ee62f419b135f6f";
    static final String CALLBACK_HASH = "ba0237bffebf818d1e44723d864b9f817d4b2452203e4512cd267359a90d6458";
    static final String CTOR_HASH = "5608927c88a11b1653620b4ee86a4e16e2b6a8061898d8410669b0eb0a1d191b";
    static final ImmutableMethodReference CONSTRUCTOR = new ImmutableMethodReference(
        DETAIL, "<init>", Arrays.asList("J", "Z", "Lcom/x/navigation/fo;", "Ljava/lang/String;", "Z", "I"), "V");

    private static boolean matches(Method method, String hash) {
        return method.getImplementation() != null &&
            hash.equals(ChatRecommendationsHook.fingerprint(ChatRecommendationsHook.code(method)));
    }

    static int insertion(MutableMethod m, String hash, String unbox, int key, int marker) {
        require(matches(m, hash), "X 12.50.0 video handler changed: " + m.getDefiningClass());
        List<? extends Instruction> code = m.getImplementation().getInstructions();
        // Retain the original route selection, missing-ID and parse-failure branches.
        require(m.getImplementation().getRegisterCount() >= 8 && marker < code.size()
                && "postId".equals(ref(code.get(key)))
                && code.get(key + 4).getOpcode() == Opcode.IF_EQZ
                && ((NarrowLiteralInstruction) code.get(key + 5)).getNarrowLiteral() == 10
                && "Lkotlin/text/j;->A(ILjava/lang/String;)Ljava/lang/Long;".equals(ref(code.get(key + 6)))
                && code.get(key + 7).getOpcode() == Opcode.MOVE_RESULT_OBJECT
                && code.get(key + 8).getOpcode() == Opcode.IF_EQZ
                && unbox.equals(ref(code.get(key + 9)))
                && code.get(key + 10).getOpcode() == Opcode.MOVE_RESULT_WIDE
                && "video_deeplink".equals(ref(code.get(marker))), "X 12.50.0 video postId lookup changed");
        return key + 11;
    }

    static void route(MutableMethod m, int offset) {
        int id = ((OneRegisterInstruction) m.getImplementation().getInstructions().get(offset - 1)).getRegisterA();
        // move-wide reads both halves before writing the destination, even when v0:v1 overlaps v1:v2.
        List<BuilderInstruction> body = Arrays.asList(
            new BuilderInstruction22x(Opcode.MOVE_WIDE_FROM16, 1, id),
            new BuilderInstruction21c(Opcode.NEW_INSTANCE, 0, new ImmutableTypeReference(DETAIL)),
            new BuilderInstruction11n(Opcode.CONST_4, 3, 0),
            new BuilderInstruction11n(Opcode.CONST_4, 4, 0),
            new BuilderInstruction11n(Opcode.CONST_4, 5, 0),
            new BuilderInstruction11n(Opcode.CONST_4, 6, 0),
            // showBoostNux = false, default intentAction, replyScribePage and adsEnabled.
            new BuilderInstruction21s(Opcode.CONST_16, 7, 28),
            new BuilderInstruction3rc(Opcode.INVOKE_DIRECT_RANGE, 0, 8, CONSTRUCTOR),
            new BuilderInstruction35c(Opcode.INVOKE_STATIC, 1, 0, 0, 0, 0, 0, LIST_OF),
            new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
            new BuilderInstruction11x(Opcode.RETURN_OBJECT, 0));
        for (BuilderInstruction instruction : body) m.getImplementation().addInstruction(offset++, instruction);
    }

    static void edit(Iterable<? extends Method> constructors, MutableMethod tab, MutableMethod callback) {
        boolean valid = false;
        for (Method m : constructors) if (CONSTRUCTOR.equals(m) && matches(m, CTOR_HASH)) valid = true;
        require(valid, "X 12.50.0 post detail constructor changed");
        int a = insertion(tab, TAB_HASH, "Ljava/lang/Long;->longValue()J", 22, 67);
        int b = insertion(callback, CALLBACK_HASH, "Ljava/lang/Number;->longValue()J", 70, 143);
        route(tab, a);
        route(callback, b);
    }

    static Unit apply(BytecodePatchContext context) {
        require(Targets.is1250(context) && "com.twitter.android".equals(context.getPackageMetadata().getPackageName()),
            "X 12.50.0 required");
        edit(context.classDefBy(DETAIL).getDirectMethods(),
            method(context, TAB, "d", ROUTE, "Landroid/net/Uri;"), method(context, CALLBACK, "a", ROUTE));
        return Unit.INSTANCE;
    }
}

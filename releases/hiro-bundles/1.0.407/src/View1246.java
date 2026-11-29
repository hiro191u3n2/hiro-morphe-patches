package app.hiro.newxui.patches;

import java.util.*;
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.immutable.reference.*;
import com.android.tools.smali.dexlib2.builder.*;
import com.android.tools.smali.dexlib2.builder.instruction.*;

/** Guarded X 12.43.0-prod.01 inline ViewCount label hook. */
public final class View1246 {
    public static final String TYPE = "Lcom/x/inlineactionbar/y;";
    public static final String BRIDGE = "hiroFullViewCount";
    public static final String MODEL = "Lcom/x/models/m4;";
    public static final String ACTION = "Lcom/x/models/x5;";
    public static final String RESOURCES = "Landroid/content/res/Resources;";
    public static final String RUNTIME = "Lapp/hiro/newxui/ViewCountFormat;";
    /** Native null and abbreviated formatting path, with a ViewCount-only final override. */
    public static ImmutableMethod bridge() {
        MethodImplementationBuilder b = new MethodImplementationBuilder(6);
        // v4=model, v5=Resources, v0=raw boxed Long, v1/v2=wide raw count.
        b.addInstruction(new BuilderInstruction22c(Opcode.IGET_OBJECT, 0, 4, new ImmutableFieldReference(MODEL, "b", "Ljava/lang/Long;")));
        b.addInstruction(new BuilderInstruction21t(Opcode.IF_NEZ, 0, b.getLabel("nonNull")));
        b.addInstruction(new BuilderInstruction11n(Opcode.CONST_4, 0, 0));
        b.addInstruction(new BuilderInstruction11x(Opcode.RETURN_OBJECT, 0));
        b.addLabel("nonNull");
        b.addInstruction(new BuilderInstruction35c(Opcode.INVOKE_VIRTUAL, 1, 0, 0, 0, 0, 0,
            new ImmutableMethodReference("Ljava/lang/Number;", "longValue", Collections.<String>emptyList(), "J")));
        b.addInstruction(new BuilderInstruction11x(Opcode.MOVE_RESULT_WIDE, 1));
        b.addInstruction(new BuilderInstruction35c(Opcode.INVOKE_STATIC, 3, 1, 2, 5, 0, 0,
            new ImmutableMethodReference("Lcom/google/firebase/crashlytics/internal/model/t1;", "V", Arrays.asList("J", RESOURCES), "Ljava/lang/String;")));
        b.addInstruction(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 1));
        // Both halves of the wide temporary are overwritten before reference use.
        b.addInstruction(new BuilderInstruction22c(Opcode.IGET_OBJECT, 2, 4, new ImmutableFieldReference(MODEL, "a", ACTION)));
        b.addInstruction(new BuilderInstruction21c(Opcode.SGET_OBJECT, 3, new ImmutableFieldReference(ACTION, "ViewCount", ACTION)));
        b.addInstruction(new BuilderInstruction22t(Opcode.IF_NE, 2, 3, b.getLabel("result")));
        b.addInstruction(new BuilderInstruction35c(Opcode.INVOKE_STATIC, 2, 0, 1, 0, 0, 0,
            new ImmutableMethodReference(RUNTIME, "format", Arrays.asList("Ljava/lang/Long;", "Ljava/lang/String;"), "Ljava/lang/String;")));
        b.addInstruction(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 1));
        b.addLabel("result");
        b.addInstruction(new BuilderInstruction11x(Opcode.RETURN_OBJECT, 1));
        return new ImmutableMethod(TYPE, BRIDGE,
            Arrays.asList(new ImmutableMethodParameter(MODEL, Collections.emptySet(), null), new ImmutableMethodParameter(RESOURCES, Collections.emptySet(), null)),
            "Ljava/lang/String;", 0x100a, Collections.emptySet(), Collections.emptySet(), b.getMethodImplementation());
    }


    public static void apply(MutableClass c) {
        MutableMethodImplementation body=app.hiro.x1246.Port.checked(c,"c","d34c0ef77a857f223a101419e702d8728852161e739e548577c6b58543d046a4").getImplementation();
        // Preserve the live wide v10/v11 pair across the count formatting loop.
        body.replaceInstruction(471,new BuilderInstruction35c(Opcode.INVOKE_STATIC,2,7,1,0,0,0,
            new ImmutableMethodReference(TYPE,BRIDGE,Arrays.asList(MODEL,RESOURCES),"Ljava/lang/String;")));
        body.replaceInstruction(472,new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT,7));
        body.replaceInstruction(473,new BuilderInstruction22x(Opcode.MOVE_WIDE_FROM16,37,10));
        for(int n=474;n<480;n++) body.removeInstruction(474);
        c.getMethods().add(new MutableMethod(bridge()));
    }
}

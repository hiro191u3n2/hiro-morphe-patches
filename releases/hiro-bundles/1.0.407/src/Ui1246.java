package app.hiro.newxui.patches;

import app.hiro.x1246.Port;
import app.morphe.patcher.patch.BytecodePatchContext;
import app.morphe.patcher.util.proxy.mutableTypes.*;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.*;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.*;

final class Ui1246 {
    private static ImmutableMethodReference toggle(String key) {
        return new ImmutableMethodReference(UiOptionsPatch.OPTIONS,key,Collections.emptyList(),"Z");
    }
    static void apply(BytecodePatchContext c) {
        MutableMethodImplementation chat = Port.checked(c.mutableClassDefBy("Lcom/x/dm/convlist/k0;"),"invoke","1ea53dd5d49d4205e3b872df9bbd77f8168dbe8b46194917732bec09e1263dd5").getImplementation();
        MutableMethodImplementation top = Port.checked(c.mutableClassDefBy("Lcom/x/ui/common/g5;"),"t","352e1fea84740e6e9964e0326f03d88426e2404c8bcceabba318cc4d2fd019db").getImplementation();
        MutableMethodImplementation bottom = Port.checked(c.mutableClassDefBy("Lcom/x/main/tabs/h0;"),"v","67ff4492faf4676bbf5d6c2b48398608f926253e3db22bb1c8287d025d655422").getImplementation();
        View1246.apply(c.mutableClassDefBy(View1246.TYPE));
        Label done=chat.newLabelForIndex(225);
        chat.addInstruction(145,new BuilderInstruction35c(Opcode.INVOKE_STATIC,0,0,0,0,0,0,toggle("hideChatRecommendations")));
        chat.addInstruction(146,new BuilderInstruction11x(Opcode.MOVE_RESULT,5));
        chat.addInstruction(147,new BuilderInstruction21t(Opcode.IF_NEZ,5,done));

        // At the scroll attachment branch the normal modifier is v5, behavior is v6.
        Label normal=top.newLabelForIndex(43);
        top.addInstruction(43,new BuilderInstruction35c(Opcode.INVOKE_STATIC,0,0,0,0,0,0,toggle("pinBars")));
        top.addInstruction(44,new BuilderInstruction11x(Opcode.MOVE_RESULT,8));
        top.addInstruction(45,new BuilderInstruction21t(Opcode.IF_EQZ,8,normal));
        String state="Landroidx/compose/material3/hf;";
        top.addInstruction(46,new BuilderInstruction35c(Opcode.INVOKE_INTERFACE,1,6,0,0,0,0,
            new ImmutableMethodReference("Landroidx/compose/material3/gf;","d",Collections.emptyList(),state)));
        top.addInstruction(47,new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT,8));
        top.addInstruction(48,new BuilderInstruction11n(Opcode.CONST_4,4,0));
        top.addInstruction(49,new BuilderInstruction35c(Opcode.INVOKE_VIRTUAL,2,8,4,0,0,0,
            new ImmutableMethodReference(state,"b",Collections.singletonList("F"),"V")));
        top.addInstruction(50,new BuilderInstruction11x(Opcode.RETURN_OBJECT,5));

        bottom.addInstruction(34,new BuilderInstruction35c(Opcode.INVOKE_STATIC,0,0,0,0,0,0,toggle("pinBars")));
        bottom.addInstruction(35,new BuilderInstruction11x(Opcode.MOVE_RESULT,3));
    }
}

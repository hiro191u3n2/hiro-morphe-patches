package app.hiro.mxplay.patches;

import static app.hiro.mxplay.patches.MxPlaybackPatch.*;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.*;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.Arrays;
import java.util.List;

/** 1.93.4 uses v16 and v17 only at the end of <clinit>, for unrelated subtitle strings. */
final class CodecHooks {
    static void apply(MutableMethodImplementation init, String ext) {
        String map = "Ljava/util/HashMap;";
        List<BuilderInstruction> instructions = init.getInstructions();
        int list = unique(init,"Landroid/media/MediaCodecList;->getCodecInfos()[Landroid/media/MediaCodecInfo;");
        int get = unique(init,F+"->getCodec("+S+")J");
        check(init.getRegisterCount()==26 && list+2 < get && get<unique(init,F+"->registerCodecMime("+S+")V")
            && instructions.get(list+1).getOpcode()==Opcode.MOVE_RESULT_OBJECT
            && ((OneRegisterInstruction)instructions.get(list+1)).getRegisterA()==5
            && instructions.get(list+2).getOpcode()==Opcode.ARRAY_LENGTH
            && instructions.get(get).getOpcode()==Opcode.INVOKE_STATIC
            && ((Instruction35c)instructions.get(get)).getRegisterC()==4
            && instructions.get(get+1).getOpcode()==Opcode.MOVE_RESULT_WIDE
            && ((OneRegisterInstruction)instructions.get(get+1)).getRegisterA()==18, "codec MIME mapping");
        // The original call is a branch target for video/*, so replace that exact location.
        init.replaceInstruction(get, new BuilderInstruction22x(Opcode.MOVE_OBJECT_FROM16,17,4));
        init.addInstruction(get+1, new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE,16,2,
            new ImmutableMethodReference(ext,"codecId",Arrays.asList(map,S),"J")));
        init.addInstruction(list+2, call(ext,"codecScan",map,0,0));
        init.addInstruction(list+3, new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT,16));
    }
}

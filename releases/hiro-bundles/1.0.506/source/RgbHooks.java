package app.hiro.mxplay.patches;

import app.morphe.patcher.patch.BytecodePatchContext;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.BuilderInstruction;
import com.android.tools.smali.dexlib2.builder.Label;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.Arrays;
import java.util.List;
import static app.hiro.mxplay.patches.MxPlaybackPatch.*;

/** MX Player Pro 1.93.4. Keep both the renderer and the preference in agreement. */
public final class RgbHooks {
    private static final String LIST = "Lcom/mxtech/preference/AppCompatListPreference;";
    private static final String PREF = "Landroid/preference/Preference;";
    private static final String PREFS = "Landroid/content/SharedPreferences;";

    public static void apply(BytecodePatchContext ctx, String ext) {
        MutableMethodImplementation get = body(ctx,"LV90;","g()I");
        int read = unique(get,PREFS+"->getString("+S+S+")"+S);
        List<BuilderInstruction> op = get.getInstructions();
        check(get.getRegisterCount()==3 && unique(get,"color_format")==read-2 &&
              unique(get,"rgb565")==read-1 && unique(get,"rgbx8888")>read &&
              op.get(read).getOpcode()==Opcode.INVOKE_INTERFACE &&
              op.get(read+1).getOpcode()==Opcode.MOVE_RESULT_OBJECT &&
              ((OneRegisterInstruction)op.get(read+1)).getRegisterA()==0,"color preference reader");
        Instruction35c src = (Instruction35c)op.get(read);
        check(src.getRegisterCount()==3 && src.getRegisterC()==0 && src.getRegisterD()==1 &&
              src.getRegisterE()==2,"color preference arguments");
        // Keep v2 as "rgb565" for the comparison after this lookup. Only change its use as a fallback.
        get.replaceInstruction(read,new BuilderInstruction35c(Opcode.INVOKE_STATIC,3,0,1,2,0,0,
            new ImmutableMethodReference(ext,"read",Arrays.asList(PREFS,S,S),S)));

        MutableMethodImplementation init = body(ctx,LIST,"onSetInitialValue(ZLjava/lang/Object;)V");
        int save = unique(init,LIST+"->o("+S+")V");
        op = init.getInstructions();
        check(init.getRegisterCount()==3 && unique(init,PREF+"->getPersistedString("+S+")"+S)==2 &&
              save==7 && op.get(0).getOpcode()==Opcode.IF_EQZ && op.get(4).getOpcode()==Opcode.GOTO &&
              op.get(5).getOpcode()==Opcode.MOVE_OBJECT && op.get(6).getOpcode()==Opcode.CHECK_CAST &&
              ref(op.get(6)).equals(S) && ((OneRegisterInstruction)op.get(6)).getRegisterA()==1 &&
              op.get(save+1).getOpcode()==Opcode.RETURN_VOID,"initial preference branch");
        MutableMethodImplementation setter = body(ctx,LIST,"o("+S+")V");
        check(unique(setter,PREF+"->persistString("+S+")Z")>0 &&
              unique(init,LIST+"->E:"+S)==1,"list persistence");
        // The restored branch jumps directly to the original setter. On an absent preference,
        // initialize the selected row but leave H=false so an explicit click still persists it.
        Label original = init.newLabelForIndex(save);
        init.addInstruction(save++,call(ext,"initial",S,0,1,PREF,S));
        init.addInstruction(save++,new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT,2));
        init.addInstruction(save++,new BuilderInstruction21t(Opcode.IF_EQZ,2,original));
        init.addInstruction(save++,new BuilderInstruction22c(Opcode.IPUT_OBJECT,2,0,
            new ImmutableFieldReference(LIST,"E",S)));
        init.addInstruction(save++,new BuilderInstruction11n(Opcode.CONST_4,2,0));
        init.addInstruction(save++,new BuilderInstruction22c(Opcode.IPUT_BOOLEAN,2,0,
            new ImmutableFieldReference(LIST,"H","Z")));
        init.addInstruction(save,new BuilderInstruction10x(Opcode.RETURN_VOID));
    }
}

package app.hiro.yahoorefresh.patches;

import app.morphe.patcher.patch.BytecodePatchContext;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction12x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.List;

/** Preserve the stock Worker's suspension/resume path for cached-data redraws. */
final class OfflineDrawHook {
    static void install(BytecodePatchContext context) {
        String worker="Ljp/co/yahoo/android/weather/feature/widget/impl/live/LiveWorker;";
        var method=context.mutableClassDefBy(worker).getMethods().stream()
                .filter(m -> m.getName().equals("c") && m.getReturnType().equals("Ljava/lang/Object;")
                        && m.getParameterTypes().equals(List.of("Lau1;")))
                .findFirst().orElseThrow(OfflineDrawHook::unexpected);
        MutableMethodImplementation code=method.getImplementation();
        if(code==null || code.getRegisterCount()!=6) throw unexpected();
        int source=point(code,"Lx42;->e()[I"), dispatch=point(code,"Lq66;->c([ILcu1;)Ljava/lang/Object;");
        int success=point(code,"Lc56;->a()Lb56;");
        if(source>=dispatch || success<=dispatch || !ref(code,dispatch-1).equals(worker+"->g:Lq66;") ||
                !ref(code,dispatch+2).equals("Lcw1;->a:Lcw1;"))throw unexpected();
        var ids=(FiveRegisterInstruction)code.getInstructions().get(source);
        var incoming=(FiveRegisterInstruction)code.getInstructions().get(dispatch);
        if(ids.getRegisterCount()!=1 || ids.getRegisterC()!=5 || incoming.getRegisterCount()!=3 ||
                incoming.getRegisterC()!=4 || incoming.getRegisterD()!=5 || incoming.getRegisterE()!=0)throw unexpected();
        code.replaceInstruction(dispatch,new BuilderInstruction35c(Opcode.INVOKE_STATIC,4,4,5,0,3,0,
                new ImmutableMethodReference("LHiroLiveOfflineDraw;","dispatch",
                        List.of("Lq66;","[I","Lcu1;","Lx42;"),"Ljava/lang/Object;")));
        // v3 is dead on the initial worker path. Real resumes branch directly to completion.
        code.addInstruction(source,new BuilderInstruction12x(Opcode.MOVE_OBJECT,3,5));
    }
    private static int point(MutableMethodImplementation code,String target){
        int found=-1;
        for(int i=0;i<code.getInstructions().size();i++)if(ref(code,i).equals(target)){
            if(found>=0)throw unexpected();found=i;
        }
        if(found<0)throw unexpected();return found;
    }
    private static String ref(MutableMethodImplementation code,int i){
        var r=code.getInstructions().get(i);
        return r instanceof ReferenceInstruction?((ReferenceInstruction)r).getReference().toString():"";
    }
    private static IllegalStateException unexpected(){return new IllegalStateException("現在の天気の描画ワーカーを確認できません");}
}

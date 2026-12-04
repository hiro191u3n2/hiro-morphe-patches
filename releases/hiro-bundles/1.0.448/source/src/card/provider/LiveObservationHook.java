package app.hiro.yahooweathercard.patches;

import app.morphe.patcher.patch.BytecodePatchContext;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.List;

/** Adds transaction-scoped retention around the live branch of a shared generated coroutine. */
final class LiveObservationHook {
    private static final String SNAPSHOT = "LHiroLiveObservations;";
    private static final String OBJECT = "Ljava/lang/Object;";

    static void install(BytecodePatchContext context) {
        var method=context.mutableClassDefBy("Liu0;").getMethods().stream()
                .filter(m -> m.getName().equals("invokeSuspend") && m.getReturnType().equals(OBJECT)
                        && m.getParameterTypes().equals(List.of(OBJECT))).findFirst()
                .orElseThrow(LiveObservationHook::unexpected);
        MutableMethodImplementation code=method.getImplementation();
        if(code==null || code.getRegisterCount()!=18) throw unexpected();
        int live=unique(code,Opcode.CHECK_CAST,"Lja7;",0);
        int begin=unique(code,Opcode.CHECK_CAST,"Lb10;",8,live,live+6)+1;
        int stored=-1;
        for(int i=begin+2;i<Math.min(begin+85,code.getInstructions().size()-1);i++){
            if(opcode(code,i)==Opcode.IPUT_WIDE && ref(code,i).equals("Lja7;->j:J")
                    && register(code,i)==3 && ref(code,i-2).equals("Lz72;->s(Li86;)J")){
                if(stored>=0) throw unexpected();
                stored=i;
            }
        }
        // A separate error branch clears the same field. Only the successful write follows
        // z72.s(referenceTime) and has a goto to the observation block immediately after.
        if(stored<0 || opcode(code,stored+1)!=Opcode.GOTO)
            throw unexpected();
        int clear=unique(code,Opcode.IPUT_OBJECT,"Lja7;->g:Lvh;",1,stored+1,stored+80);
        int done=clear+1;
        if(opcode(code,done)!=Opcode.RETURN_OBJECT || register(code,done)!=2
                || !ref(code,begin).equals("Lb10;->b()Z")
                || !ref(code,live+1).equals("Lxmd;->B(Ljava/lang/Object;)V")
                || !ref(code,live-1).equals("Liu0;->b:Ljava/lang/Object;"))throw unexpected();
        // Preserve the target of the stock branches by replacing the actual return, rather
        // than inserting before it. v17 is the coroutine result, dead after throwOnFailure.
        code.replaceInstruction(done,new BuilderInstruction22x(Opcode.MOVE_OBJECT_FROM16,1,17));
        code.addInstruction(done+1,new BuilderInstruction35c(Opcode.INVOKE_VIRTUAL,2,1,0,0,0,0,
                new ImmutableMethodReference(SNAPSHOT,"finish",List.of("Lja7;"),"V")));
        code.addInstruction(done+2,new BuilderInstruction11x(Opcode.RETURN_OBJECT,2));

        code.addInstruction(stored+1,new BuilderInstruction22x(Opcode.MOVE_OBJECT_FROM16,1,17));
        code.addInstruction(stored+2,new BuilderInstruction35c(Opcode.INVOKE_VIRTUAL,1,1,0,0,0,0,
                new ImmutableMethodReference(SNAPSHOT,"conditionApplied",List.of(),"V")));

        var nativeMapping=code.newLabelForIndex(begin);
        code.addInstruction(begin++,new BuilderInstruction35c(Opcode.INVOKE_STATIC,4,0,7,8,5,0,
                new ImmutableMethodReference(SNAPSHOT,"begin",List.of("Lja7;",OBJECT,"Lb10;",OBJECT),SNAPSHOT)));
        code.addInstruction(begin++,new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT,1));
        code.addInstruction(begin++,new BuilderInstruction22x(Opcode.MOVE_OBJECT_FROM16,17,1));
        code.addInstruction(begin++,new BuilderInstruction21t(Opcode.IF_NEZ,1,nativeMapping));
        code.addInstruction(begin,new BuilderInstruction11x(Opcode.RETURN_OBJECT,2));
    }

    private static int unique(MutableMethodImplementation code,Opcode expected,String member,int reg){
        return unique(code,expected,member,reg,0,code.getInstructions().size());
    }
    private static int unique(MutableMethodImplementation code,Opcode expected,String member,int reg,int first,int last){
        int found=-1;
        for(int i=first;i<Math.min(last,code.getInstructions().size());i++){
            if(opcode(code,i)==expected && ref(code,i).equals(member) && register(code,i)==reg) {
                if(found>=0)throw unexpected();
                found=i;
            }
        }
        if(found<0)throw unexpected();
        return found;
    }
    private static Opcode opcode(MutableMethodImplementation code,int i){return code.getInstructions().get(i).getOpcode();}
    private static String ref(MutableMethodImplementation code,int i){
        var insn=code.getInstructions().get(i);
        return insn instanceof ReferenceInstruction?((ReferenceInstruction)insn).getReference().toString():"";
    }
    private static int register(MutableMethodImplementation code,int i){
        var insn=code.getInstructions().get(i);
        return insn instanceof OneRegisterInstruction?((OneRegisterInstruction)insn).getRegisterA():-1;
    }
    private static IllegalStateException unexpected(){
        return new IllegalStateException("現在の天気の取得前後にある状態更新処理を確認できません");
    }
}

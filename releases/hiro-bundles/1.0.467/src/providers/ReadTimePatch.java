package app.hiro.knot.patches;

import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.*;
import kotlin.Unit;

public final class ReadTimePatch {
    public static final String NAME="既読履歴を5日間保存・受信メッセージに既読時刻を表示";
    private static final String K="Lapp/zipper/knot/", MENU=K+"ReceiptMenu;", TTL=K+"ReceiptRetention;";
    private static final String JSON="Lorg/json/JSONObject;";
    private static final String READ=K+"SettingsStore;->loadReadHistory()"+JSON, STR="Ljava/lang/String;";
    public static final BytecodePatch PATCH=PatchKt.bytecodePatch(NAME,
        "既読履歴を直近120時間に整理し、自分の吹き出しの長押しメニューに、個別は既読時刻、グループは既読履歴を開く項目を表示します。",true,b -> {
            b.compatibleWith(new Compatibility("app.zipper.knot","Knot",null,ApkFileType.APK,"#232323",null,
                    List.of(new AppTarget("3.3.0", Collections.emptyMap(), false, null, null),
                        new AppTarget("3.2.0", Collections.emptyMap(), false, null, null)),FormFactor.MOBILE));
            b.extendWith(() -> ReadTimePatch.class.getResourceAsStream("/extensions/knot_read_time.mpe"));
            b.execute(ctx -> {
                if(!"app.zipper.knot".equals(ctx.getPackageMetadata().getPackageName()) ||
                        !("3.3.0".equals(ctx.getPackageMetadata().getVersionName()) || "3.2.0".equals(ctx.getPackageMetadata().getVersionName()))) throw new IllegalStateException("Knot 3.3.0 / 3.2.0 が必要です");
                MutableMethodImplementation boot=body(ctx,"Main","initializeModule");
                int start=unique(boot,K+"utils/ModuleResources;->invalidate()V")+1;
                boot.addInstruction(start,call(MENU,"install",List.of(K+"LoadParam;"),"V",boot.getRegisterCount()-1));

                String hook = "hooks/MessageReadHistoryHook";
                String owner = K + hook + ";";
                String object = "Ljava/lang/Object;";
                MutableMethodImplementation list = body(ctx,hook,"lambda$hookMenu$0");
                int eligible = unique(list,owner+"->shouldInject("+object+"Ljava/util/List;"+object+")Z");
                int data = ((FiveRegisterInstruction)list.getInstructions().get(eligible)).getRegisterC();
                int temp = 4; // The menu-context argument index is dead after getArg(2).
                if (data != 6 || list.getRegisterCount() != 7 ||
                    list.getInstructions().get(eligible+1).getOpcode()!=Opcode.MOVE_RESULT ||
                    list.getInstructions().get(eligible+2).getOpcode()!=Opcode.IF_EQZ)
                    throw new IllegalStateException("Knot menu eligibility changed");
                var skip = ((BuilderInstruction21t)list.getInstructions().get(eligible+2)).getTarget();
                list.replaceInstruction(eligible+1,new BuilderInstruction11x(Opcode.MOVE_RESULT,temp));
                list.replaceInstruction(eligible+2,new BuilderInstruction21t(Opcode.IF_EQZ,temp,skip));
                int pos=eligible+3;
                list.addInstruction(pos++,call(owner,"chatId",List.of(object),STR,data));
                list.addInstruction(pos++,new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT,temp));
                list.addInstruction(pos++,call(owner,"messageId",List.of(object),STR,data));
                list.addInstruction(pos++,new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT,data));
                list.addInstruction(pos,call(MENU,"select",List.of(STR,STR),"V",temp,data));
                list.addInstruction(0,call(MENU,"clear",List.of(),"V"));
                MutableMethodImplementation label = body(ctx,hook,"lambda$hookMenu$1");
                label.replaceInstruction(unique(label,K+"utils/ModuleResources;->get(I)"+STR),
                        call(MENU,"label",List.of(),STR));

                String handler="hooks/ReadReceiptHandler";
                MutableMethodImplementation op=body(ctx,handler,"recordReadEvent");
                MutableMethodImplementation clear=body(ctx,"ui/ReadHistoryViewer","clearChatHistory");
                for(MutableMethodImplementation m:List.of(op,clear,body(ctx,"ui/ReadHistoryViewer","loadEntries"),
                        body(ctx,"ui/MessageReadSheet","readStoredReaders"))) {
                    m.replaceInstruction(unique(m,READ),call(TTL,"read",List.of(),JSON));
                }
                int mark=unique(op,K+handler+";->markReaderOnMessagesUpTo("+JSON+STR+"JJ)Z");
                RegisterRangeInstruction markArgs=(RegisterRangeInstruction)op.getInstructions().get(mark);
                if(markArgs.getRegisterCount()!=7) throw new IllegalStateException("Group receipt arguments changed");
                op.replaceInstruction(mark,new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE,markArgs.getStartRegister()+1,6,
                        new ImmutableMethodReference(TTL,"mark",List.of(JSON,STR,"J","J"),"Z")));
                if(op.getRegisterCount()!=16) throw new IllegalStateException("read event layout changed");
                int saved=unique(op,K+"SettingsStore;->saveReadHistory("+JSON+")V");
                op.addInstruction(saved+1,call(TTL,"accept",List.of("J"),"Z",14,15));
                var original=op.newLabelForIndex(0);
                op.addInstruction(0,call(TTL,"accept",List.of("J"),"Z",14,15));
                op.addInstruction(1,new BuilderInstruction11x(Opcode.MOVE_RESULT,0));
                op.addInstruction(2,new BuilderInstruction21t(Opcode.IF_NEZ,0,original));
                op.addInstruction(3,new BuilderInstruction10x(Opcode.RETURN_VOID));
                return Unit.INSTANCE;
            });
            return Unit.INSTANCE;
        });
    private static MutableMethodImplementation body(BytecodePatchContext ctx,String cls,String name) {
        MutableMethodImplementation found=null;
        for(Method m:ctx.mutableClassDefBy(K+cls+";").getMethods()) if(name.equals(m.getName())) {
            if(found!=null) throw new IllegalStateException("Ambiguous Knot method "+name);
            found=((MutableMethod)m).getImplementation();
        }
        if(found==null) throw new IllegalStateException("Missing Knot method "+name);
        return found;
    }
    private static List<Integer> find(MutableMethodImplementation m,String ref) {
        List<Integer> positions=new ArrayList<>();
        for(int i=0;i<m.getInstructions().size();i++) {
            Instruction ins=m.getInstructions().get(i);
            if(ins instanceof ReferenceInstruction && ((ReferenceInstruction)ins).getReference().toString().equals(ref)) positions.add(i);
        }
        return positions;
    }
    private static int unique(MutableMethodImplementation m,String ref) {
        List<Integer> hits=find(m,ref);
        if(hits.size()!=1) throw new IllegalStateException("Expected one Knot call to "+ref+", found "+hits.size());
        return hits.get(0);
    }
    private static BuilderInstruction35c call(String owner,String name,List<String> types,String result,int... args) {
        int[] r=Arrays.copyOf(args,5);
        return new BuilderInstruction35c(Opcode.INVOKE_STATIC,args.length,r[0],r[1],r[2],r[3],r[4],
                new ImmutableMethodReference(owner,name,types,result));
    }
}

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
    private static final String K="Lapp/zipper/knot/", TAP=K+"ReceiptTap;", TTL=K+"ReceiptRetention;";
    private static final String CHAIN="Lio/github/libxposed/api/XposedInterface$Chain;", JSON="Lorg/json/JSONObject;";
    private static final String READ=K+"SettingsStore;->loadReadHistory()"+JSON, STR="Ljava/lang/String;";
    public static final BytecodePatch PATCH=PatchKt.bytecodePatch(NAME,
        "既読履歴を直近120時間に整理し、相手の吹き出しをタップするとこの端末から既読を送った時刻を表示します。",true,b -> {
            b.compatibleWith(new Compatibility("app.zipper.knot","Knot",null,ApkFileType.APK,"#232323",null,
                    List.of(new AppTarget("3.2.0",Collections.emptyMap(),false,null,null)),FormFactor.MOBILE));
            b.extendWith(() -> ReadTimePatch.class.getResourceAsStream("/extensions/knot_read_time.mpe"));
            b.execute(ctx -> {
                if(!"app.zipper.knot".equals(ctx.getPackageMetadata().getPackageName()) ||
                        !"3.2.0".equals(ctx.getPackageMetadata().getVersionName())) throw new IllegalStateException("Knot 3.2.0 が必要です");
                MutableMethodImplementation boot=body(ctx,"Main","initializeModule");
                int start=unique(boot,K+"utils/ModuleResources;->invalidate()V")+1;
                boot.addInstruction(start,call(TAP,"install",List.of(K+"LoadParam;"),"V",boot.getRegisterCount()-1));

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
                clear.addInstruction(0,call(TAP,"clear",List.of(STR),"V",clear.getRegisterCount()-1));

                // Only the original, unmodified synchronous RPC can create a local read record.
                MutableMethodImplementation thrift=body(ctx,handler,"lambda$hookThriftReadReceipt$0$app-zipper-knot-hooks-ReadReceiptHandler");
                unique(thrift,CHAIN+"->proceed([Ljava/lang/Object;)Ljava/lang/Object;");
                List<Integer> calls=find(thrift,CHAIN+"->proceed()Ljava/lang/Object;");
                if(calls.size()!=2) throw new IllegalStateException("read receipt RPC branches changed");
                Collections.reverse(calls);
                for(int i:calls) {
                    int arg=((FiveRegisterInstruction)thrift.getInstructions().get(i)).getRegisterC();
                    if(thrift.getInstructions().get(i+1).getOpcode()!=Opcode.MOVE_RESULT_OBJECT)
                        throw new IllegalStateException("read receipt result changed");
                    thrift.addInstruction(i+2,call(TAP,"sent",List.of(CHAIN),"V",arg));
                }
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

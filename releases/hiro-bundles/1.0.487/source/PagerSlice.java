import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.immutable.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.*;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.zip.*;

public class PagerSlice {
    static String pager="Lcom/ss/android/ugc/aweme/common/widget/VerticalViewPager;";
    static String field=pager+"->LLLJ:Z";
    static String delegate="Lcom/ss/android/ugc/aweme/feed/perf/hwlayer/ScrollHardwareLayerDelegateKt;";
    static List<Method> calls = new ArrayList<>();
    static Set<String> gateReads = new TreeSet<>();
    static void check(boolean ok) { if(!ok) throw new AssertionError(); }
    static void add(String name, List<ImmutableMethodParameter> args, String result, int flags, int count, List<? extends Instruction> ops) {
        calls.add(new ImmutableMethod(pager,name,args,result,flags,Set.of(),Set.of(),
                new ImmutableMethodImplementation(count,ops,List.of(),List.of())));
    }
    static void inspect(ClassDef c) {
        for (Method m:c.getMethods()){
            if(m.getImplementation()==null) continue;
            ArrayList<Instruction> ops=new ArrayList<>();
            m.getImplementation().getInstructions().forEach(ops::add);
            if(c.getType().equals(pager)) {
                if(m.getName().equals("setIsDownGradeViewOpt1Open")){
                    calls.add(m);
                    System.out.println("Original pager setter size "+ops.size());
                }
                for(int idx=0;idx<ops.size();idx++) {
                    var i=ops.get(idx);
                    if(!(i instanceof ReferenceInstruction ref)||!ref.getReference().toString().equals(field))continue;
                    if(i.getOpcode()==Opcode.IGET_BOOLEAN){
                        check(ops.get(idx+1).getOpcode()==Opcode.IF_EQZ);
                        var read=(TwoRegisterInstruction)i;
                        check(((OneRegisterInstruction)ops.get(idx+1)).getRegisterA()==read.getRegisterA());
                        gateReads.add(m.getName());
                        // Keep exactly the same field read as each branch. Expose the
                        // resulting condition instead of dispatching to Android.
                        add("gate"+m.getName(),List.of(),"Z",1,read.getRegisterB()+1,List.of(i,new ImmutableInstruction11x(Opcode.RETURN,read.getRegisterA())));
                        System.out.println(m.getName()+" gated at "+idx);
                    } else check(m.getName().equals("<init>") || m.getName().equals("setIsDownGradeViewOpt1Open"));
                }
            } else if (m.getName().equals("LIZ")&&m.getParameterTypes().size()==5){
                check(m.getImplementation().getRegisterCount()==13);
                var code=new ArrayList<Instruction>();
                // Supply the experiment mask as an argument in place of loading
                // settings. Preserve the exact filtering instructions.
                code.add(new ImmutableInstruction12x(Opcode.MOVE,0,11));
                int pos=6;
                check(ops.get(pos).getOpcode()==Opcode.AND_INT_2ADDR);
                code.add(ops.get(pos++));
                if(ops.get(pos).getOpcode()==Opcode.AND_INT_LIT16)code.add(ops.get(pos++));
                check(ops.get(pos).getOpcode()==Opcode.IF_EQZ);
                check(((OneRegisterInstruction)ops.get(pos)).getRegisterA()==12);
                int dst=pos,off=((OffsetInstruction)ops.get(pos)).getCodeOffset();
                while(off>0)off-=ops.get(dst++).getCodeUnits();
                check(off==0&&ops.get(dst).getOpcode()==Opcode.RETURN_VOID);
                code.add(new ImmutableInstruction11x(Opcode.RETURN,12));
                var param=new ImmutableMethodParameter("I",Set.of(),null);
                add("registrationMask",List.of(param,param),"I",9,13,code);
            }
        }
    }
    public static void main(String[] args) throws Exception {
        add("<init>",List.of(),"V",65537,1,List.of(new ImmutableInstruction35c(Opcode.INVOKE_DIRECT,1,0,0,0,0,0,
                new ImmutableMethodReference("Ljava/lang/Object;","<init>",List.of(),"V")),new ImmutableInstruction10x(Opcode.RETURN_VOID)));
        try(ZipFile zip=new ZipFile(args[0])){
            for(var e:Collections.list(zip.entries())){
                if(!e.getName().matches("classes[0-9]*.dex"))continue;
                var dex = new DexBackedDexFile(null,ByteBuffer.wrap(zip.getInputStream(e).readAllBytes()));
                for(var c:dex.getClasses())if(c.getType().equals(pager)||c.getType().equals(delegate)) inspect(c);
            }
        }
        check(calls.size()==5);
        check(gateReads.equals(Set.of("LJJIIJZLJL","onTouchEvent")));
        var f=new ImmutableField(pager,"LLLJ","Z",1,null,List.of(),Set.of());
        var c=new ImmutableClassDef(pager,1,"Ljava/lang/Object;",List.of(),null,List.of(),List.of(f),calls);
        DexPool.writeTo(args[1],new ImmutableDexFile(Opcodes.getDefault(),List.of(c)));
    }
}

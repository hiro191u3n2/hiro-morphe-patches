package app.hiro.newx.video;

import app.hiro.newxui.patches.ChatRecommendationsHook;
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import java.io.File;
import java.util.*;

public class Video1248Test {
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    static String ref(Instruction i){return ChatRecommendationsHook.ref(i);}
    static List<Instruction> code(Method m){return ChatRecommendationsHook.code(m);}
    static MutableMethod method(MutableClass owner,String name,String returns){
        MutableMethod result=null;
        for(MutableMethod m:owner.getMethods())if(name.equals(m.getName())&&returns.equals(m.getReturnType())){
            check(result==null,"Unique handler");result=m;
        }
        check(result!=null,"Handler exists");return result;
    }
    static void verify(MutableClass owner,String name,String unbox,String fingerprint,int expectedInsertion){
        MutableMethod method=method(owner,name,Video1248.LIST);
        check(fingerprint.equals(ChatRecommendationsHook.fingerprint(code(method))),"Verified native handler");
        int insertion=Video1248.insertion(method,unbox);
        check(insertion==expectedInsertion,"Insertion follows parsed post ID");
        int originalSize=code(method).size();
        Video1248.routeToPost(method,insertion);
        var c=code(method);
        check(c.size()==originalSize+11,"Only route instructions inserted");
        Opcode[] expected={Opcode.MOVE_WIDE_FROM16,Opcode.NEW_INSTANCE,Opcode.CONST_4,Opcode.CONST_4,Opcode.CONST_4,
            Opcode.CONST_4,Opcode.CONST_16,Opcode.INVOKE_DIRECT_RANGE,Opcode.INVOKE_STATIC,Opcode.MOVE_RESULT_OBJECT,Opcode.RETURN_OBJECT};
        for(int i=0;i<expected.length;i++)check(c.get(insertion+i).getOpcode()==expected[i],"Route opcode "+i);
        check(Video1248.DETAIL.equals(ref(c.get(insertion+1))),"FromId destination");
        check(Video1248.CONSTRUCTOR.toString().equals(ref(c.get(insertion+7))),"Constructor target");
        check(Video1248.LIST_OF.toString().equals(ref(c.get(insertion+8))),"Singleton destination");
        var init=(RegisterRangeInstruction)c.get(insertion+7);
        check(init.getStartRegister()==0&&init.getRegisterCount()==8,"Native constructor registers");
        check(((NarrowLiteralInstruction)c.get(insertion+6)).getNarrowLiteral()==28,"Native default mask");
        int raw=((OneRegisterInstruction)c.get(insertion-1)).getRegisterA();
        for(long id:new long[]{1L,4294967297L,2012345678901234567L,Long.MAX_VALUE}){
            long[] regs=new long[method.getImplementation().getRegisterCount()];regs[raw]=id;
            var move=(TwoRegisterInstruction)c.get(insertion);regs[move.getRegisterA()]=regs[move.getRegisterB()];
            check(regs[1]==id,"64-bit post ID remains exact");
        }
        check(!fingerprint.equals(ChatRecommendationsHook.fingerprint(c)),"Repeated patch fingerprint rejected");
    }
    public static void main(String[] args)throws Exception{
        Set<String>wanted=Set.of(Video1248.DETAIL,"Lcom/x/video/tab/deeplink/c;","Lcom/x/calling/deeplink/a;");
        Map<String,ClassDef>classes=new HashMap<>();
        var dex=DexFileFactory.loadDexContainer(new File(args[0]),Opcodes.forApi(37));
        for(String name:dex.getDexEntryNames())for(ClassDef c:dex.getEntry(name).getDexFile().getClasses())if(wanted.contains(c.getType()))classes.put(c.getType(),c);
        check(classes.keySet().equals(wanted),"All targets exist");
        var destination=classes.get(Video1248.DETAIL);
        boolean ctor=false;
        for(Method m:destination.getDirectMethods())if(Video1248.CONSTRUCTOR.equals(m)){
            check("29bb4eaea739cfe8b147bf98461343eb5a0f79c7af148ab8c95eaf0ca3a0ced0".equals(ChatRecommendationsHook.fingerprint(code(m))),"Verified constructor defaults");ctor=true;
        }
        check(ctor,"FromId constructor exists");
        verify(new MutableClass(classes.get("Lcom/x/video/tab/deeplink/c;")),"d","Ljava/lang/Long;->longValue()J",
            "0d0caae1debd78c4f1b3900cf0e29a84a9ccf971aa8e7b3ad3de6911b167c226",33);
        verify(new MutableClass(classes.get("Lcom/x/calling/deeplink/a;")),"a","Ljava/lang/Number;->longValue()J",
            "9ea9825fc39a3f1806228d8ed1041e3e1551ee9455fb9bdd9c8b70e460ca97ab",81);
        System.out.println("PASS: two native shared-video routes, decimal post IDs across64-bit range, constructor defaults and repeat guards");
    }
}

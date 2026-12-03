import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.zip.*;

public class Verify424 {
    static Map<String,ClassDef> read(String apk) throws Exception {
        Map<String,ClassDef> classes=new HashMap<>();
        try(var zip=new ZipFile(apk)) {
            for(var entry:Collections.list(zip.entries())) if(entry.getName().matches("classes[0-9]*[.]dex")) {
                var dex=new DexBackedDexFile(null,ByteBuffer.wrap(zip.getInputStream(entry).readAllBytes()));
                for(var c:dex.getClasses()) if(classes.put(c.getType(),c)!=null)throw new AssertionError("Duplicate "+c.getType());
            }
        }
        return classes;
    }
    static void require(boolean value,String msg){if(!value)throw new AssertionError(msg);}
    static Method method(Map<String,ClassDef> classes,String signature) {
        for(var m:classes.get(signature.split("->")[0]).getMethods())if(m.toString().equals(signature))return m;
        throw new AssertionError(signature);
    }
    static String ref(Instruction i){return i instanceof ReferenceInstruction r?r.getReference().toString():"";}
    static void checkLine(String apk) throws Exception {
        var cl=read(apk);
        String type="Lcom/linecorp/line/chat/ui/resources/message/message/list/ChatHistoryMessageRecyclerView;";
        while(cl.containsKey(type)) {
            for(var m:cl.get(type).getMethods()) require(!m.toString().endsWith("->dispatchTouchEvent(Landroid/view/MotionEvent;)Z"),type);
            type=cl.get(type).getSuperclass();
        }
        require(type.equals("Landroid/view/ViewGroup;"),type);
        boolean binding=false;
        for(var m:cl.get("Lvs1/g;").getMethods())if(m.getName().equals("b")&&m.getReturnType().equals("Z")&&m.getParameterTypes().size()==3)binding=true;
        require(binding,"receipt binder");
        for(String sig:List.of("Lkotlin/jvm/internal/f;->getBoundReceiver()Ljava/lang/Object;","Lk2/q;->a(Lm4/l;Lu3/q;I)V",
                "Lh81/k0;->k(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;",
                "Lu3/y4;->b(Llq8/d3;Lu3/q;I)Lu3/g2;","Ld81/c;->toChatTabSubTabType()Lh81/a1;"))method(cl,sig);
    }
    static void checkKnot(String apk) throws Exception {
        var cl=read(apk);
        String cfg="Lapp/zipper/knot/LineVersion$Config$NotificationFix;->";
        String compat="Lapp/zipper/knot/FcmDispatchCompat;";
        var setup=method(cl,"Lapp/zipper/knot/hooks/FcmFixHook;->hook(Lapp/zipper/knot/KnotConfig;Lapp/zipper/knot/LoadParam;)V");
        Map<Integer,Instruction> byPc=new LinkedHashMap<>();int end=0;
        for(var ins:setup.getImplementation().getInstructions()){byPc.put(end,ins);end+=ins.getCodeUnits();}
        int guards=0;
        for(var e:byPc.entrySet())if(ref(e.getValue()).equals(compat+"->nativeDelivery:Z")){
            int branch=e.getKey()+e.getValue().getCodeUnits();
            var cond=byPc.get(branch);
            require(cond.getOpcode()==Opcode.IF_NEZ,"delivery guard condition");
            require(((OneRegisterInstruction)cond).getRegisterA()==((OneRegisterInstruction)e.getValue()).getRegisterA(),"guard register");
            int destination=branch+((OffsetInstruction)cond).getCodeOffset();
            require(ref(byPc.get(destination)).equals(cfg+"firebaseReceiverEnvelopeClass:Ljava/lang/String;"),"native delivery destination");
            require(ref(byPc.get(branch+cond.getCodeUnits())).equals(cfg+"lineFcmOwnershipMethod:Ljava/lang/String;"),"old version path");
            guards++;
        }
        require(guards==1,"native delivery branch count");
        var load=method(cl,"Lapp/zipper/knot/LineVersion;->load(Landroid/content/Context;Ljava/lang/ClassLoader;)Lapp/zipper/knot/LineVersion$Config;");
        int delegates=0;
        for(var ins:load.getImplementation().getInstructions())if(ref(ins).startsWith(compat+"->load("))delegates++;
        require(delegates==1,"cached/fresh resolver");
        for(String name:List.of("SearchBindings","RoomBindings","CallBindings","TalkOrderBindings","FriendsTab","ChatNavigation","CallAudioBridge")) {
            boolean mapped=false;
            for(var m:cl.get("Lapp/zipper/knot/"+name+";").getMethods())
                if(m.getImplementation()!=null)for(var i:m.getImplementation().getInstructions())if(ref(i).equals("26.19.2"))mapped=true;
            require(mapped,name);
        }
    }
    public static void main(String[] args)throws Exception {checkLine(args[0]);checkKnot(args[1]);System.out.println("Verified production DEX contracts for LINE and patched Knot");}
}

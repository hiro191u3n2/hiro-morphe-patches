import java.util.*;
import java.util.zip.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;

public class AppliedAudit {
    static void require(boolean ok, String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args) throws Exception {
        for(String apk:args) {
            boolean old=apk.endsWith("/old.apk");
            Map<String,Integer> hits=new TreeMap<>();
            Set<String> types=new HashSet<>();
            try(ZipFile zip=new ZipFile(apk)){
                for(ZipEntry entry:Collections.list(zip.entries())){
                    if(!entry.getName().matches("classes[0-9]*\\.dex"))continue;
                    DexBackedDexFile dex=DexBackedDexFile.fromInputStream(Opcodes.getDefault(),new java.io.BufferedInputStream(zip.getInputStream(entry)));
                    for(ClassDef c:dex.getClasses()){
                        if(!Arrays.asList("Lcom/x/android/main/MainActivity;","Lcom/x/android/main/s9;","Landroidx/navigationevent/h;","Lcom/x/deeplink/e;","Lapp/hiro/newx/back/RootExit1246;","Lapp/hiro/newx/back/BrowserReturn;").contains(c.getType()))continue;
                        types.add(c.getType());
                        for(Method m:c.getMethods()){
                            if(m.getImplementation()==null)continue;
                            String prev="";
                            for(Instruction ins:m.getImplementation().getInstructions()){
                                String ref=ins instanceof ReferenceInstruction? ((ReferenceInstruction)ins).getReference().toString():"";
                                if(ref.startsWith("Lapp/hiro/newx/back/BrowserReturn;->") && !c.getType().contains("BrowserReturn;")){
                                    String name=ref.substring(ref.indexOf("->")+2,ref.indexOf("("));
                                    hits.merge(c.getType()+"->"+m.getName()+"/"+name,1,Integer::sum);
                                    if(name.equals("resolved"))require(prev.equals("MOVE_RESULT_OBJECT"),"parser result");
                                    if(name.equals("redelivered"))require(prev.contains("->setIntent("),"redelivered after setIntent");
                                    if(name.equals("changed"))require(prev.endsWith("->b:Lcom/x/android/main/ea;"),"owner before callback");
                                }
                                prev=ref.isEmpty()?ins.getOpcode().name():ref;
                            }
                        }
                    }
                }
            }
            if(old){require(hits.isEmpty()&&!types.contains("Lapp/hiro/newx/back/BrowserReturn;"),"legacy changed");}
            else {
                require(types.contains("Lapp/hiro/newx/back/BrowserReturn;"),"missing runtime");
                for(String hook:Arrays.asList("Lcom/x/android/main/s9;->invoke/changed","Lcom/x/android/main/MainActivity;->onNewIntent/redelivered","Lcom/x/deeplink/e;->a/resolved","Landroidx/navigationevent/h;->b/committed","Lapp/hiro/newx/back/RootExit1246;->install/open"))
                    require(hits.getOrDefault(hook,0)==1,hook);
            }
            System.out.println(apk+" audited");
        }
    }
}

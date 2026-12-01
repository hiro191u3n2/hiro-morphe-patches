import java.nio.ByteBuffer;
import java.util.*;
import java.util.zip.*;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;

public class FindCall {
    static List<String> refs(Method m) {
        List<String> out = new ArrayList<>();
        if (m.getImplementation() != null) for (var insn : m.getImplementation().getInstructions())
            if (insn instanceof ReferenceInstruction i) out.add(i.getReference().toString());
        return out;
    }
    static String one(List<String> refs, String regex) {
        var matches = refs.stream().filter(x -> x.matches(regex)).distinct().toList();
        if (matches.size() != 1) throw new IllegalStateException(regex+" "+matches);
        return matches.get(0);
    }
    static String owner(String ref) { return ref.split("->")[0]; }
    static String name(String ref) { return ref.split("->")[1].split("[:(]")[0]; }
    static String cls(String t) { return t.substring(1,t.length()-1).replace('/','.'); }
    static void scan(String apk) throws Exception {
        List<ClassDef> all=new ArrayList<>();
        try(ZipFile z=new ZipFile("tc/"+apk+".apk")) {
            for(var e:Collections.list(z.entries())) if(e.getName().matches("classes[0-9]*[.]dex")) {
                var d=new DexBackedDexFile(null, ByteBuffer.wrap(z.getInputStream(e).readAllBytes()));
                for(var c:d.getClasses()) all.add(c);
            }
        }
        Map<String,ClassDef> types=new HashMap<>();
        for(var c:all) types.put(c.getType(),c);
        String setting=null,connected=null,idle=null;
        for(var c:all) for(var m:c.getMethods()) {
            if(!m.getName().equals("<clinit>")&&!m.getName().equals("toString"))continue;
            var r=refs(m);
            if(r.contains("common.receive-call"))setting=c.getType();
            if(r.contains("Connected(callId=")&&r.contains(", service="))connected=c.getType();
        }
        String serviceField=null,free=null;
        for(var f:types.get(connected).getInstanceFields()){
            var enumClass=types.get(f.getType());
            if(enumClass!=null)for(var v:enumClass.getStaticFields())if(v.getName().equals("FREE_CALL")){free=v.toString();serviceField=f.getName();}
        }
        for(var c:all)if(types.get(connected).getSuperclass().equals(c.getSuperclass()))for(var m:c.getMethods())if(m.getName().equals("toString")&&refs(m).contains("Idle"))idle=c.getType();
        String aggregate=null,flowField=null,locator=null,serviceKey=null,setter=null,getter=null,unit=null,empty=null,implementation=null;
        for(var c:all)for(var m:c.getMethods()){
            if(c.getType().equals(setting)){
                var r=refs(m);
                for(String ref:r) if(ref.matches("L.*;->[^;]+\\(Z\\)Z")){
                    setter=ref;serviceKey=one(r,owner(ref)+"->[^:]+:L.*;");
                    locator=one(r,"L[^;]+;->[^;]+\\(L[^;]+;\\)Ljava/lang/Object;");
                }
            }
            if(m.getName().equals("<clinit>")){
                var r=refs(m);
                if(r.contains(idle+"->a:"+idle)&&r.stream().anyMatch(x->x.contains("Ljava/util/LinkedHashMap;"))){
                    String flowType=r.get(r.size()-1).split(":")[1];
                    flowField=one(r,c.getType()+"->[^:]+:"+flowType);aggregate=c.getType();
                }
            }
        }
        var service=owner(setter);
        for(var c:all)if(c.getInterfaces().contains(service)){
            implementation=c.getType();
            for(var m:c.getMethods()){
                var r=refs(m);
                if(m.getParameterTypes().isEmpty()&&m.getReturnType().equals("Z")&&r.stream().anyMatch(x->x.contains("->NOTI_INCOMING_CALL_ENABLE:")))getter=m.getName();
                if(m.getName().equals(name(setter))&&m.getParameterTypes().toString().equals("[Z]"))
                    for(String ref:r)if(ref.matches("L[^;]+;->[^:]+:L[^;]+;")&&owner(ref).equals(ref.split(":")[1])){
                        if(types.get(owner(ref))!=null)for(var f:types.get(owner(ref)).getMethods())if(f.getName().equals("toString")&&refs(f).contains("EmptyCoroutineContext"))empty=ref;
                    }
            }
        }
        String pkg=setting.substring(0,setting.lastIndexOf('/')+1);
        for(var c:all)if(c.getType().startsWith(pkg))for(var m:c.getMethods())if(m.getName().equals("emit")){
            var r=refs(m);if(!r.contains(service+"->"+getter+"()Z"))continue;
            for(String ref:r)if(ref.matches("L[^;]+;->[^:]+:L[^;]+;") && owner(ref).equals(ref.split(":")[1]) && !ref.contains("COROUTINE_SUSPENDED"))unit=ref;
        }
        System.out.println(String.join("\t",apk,cls(aggregate),name(flowField),cls(connected),serviceField,name(free),cls(owner(serviceKey)),name(serviceKey),cls(owner(locator)),name(locator),cls(locator.substring(locator.indexOf('(')+1,locator.indexOf(')'))),getter,name(setter),cls(implementation),cls(owner(empty)),name(empty),cls(owner(unit)),name(unit)));
    }
    static String ownerPrefix(String s){return s+"->";}
    public static void main(String[] args)throws Exception{for(String n:args)scan(n);}
}

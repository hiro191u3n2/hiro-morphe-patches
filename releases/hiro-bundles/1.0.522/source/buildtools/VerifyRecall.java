import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import java.util.*;
import java.util.zip.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.lang.reflect.Modifier;

/** Match runtime and injected DEX references against the actual rebuilt Knot APKs. */
public final class VerifyRecall {
    static final String K="Lapp/zipper/knot/";
    static final String OPTIONS=K+"RecallOptions;";
    static final Map<String,String> REQUIRED=Map.of(
        "register(Ljava/util/List;)V",K+"KnotConfig;-><init>()V",
        "install(Landroid/content/Context;)V",K+"Main;->initializeModule(Landroid/content/Context;"+K+"LoadParam;)V",
        "owns(Ljava/lang/String;)Z",K+"ui/settings/HiroBadge;->owned(Ljava/lang/String;)Z",
        "customText(I)Ljava/lang/String;",K+"utils/ModuleResources;->get(I)Ljava/lang/String;");
    static void require(boolean ok,String issue){if(!ok)throw new IllegalStateException(issue);}
    static DexBackedDexFile dex(ZipFile z,ZipEntry item) throws Exception {
        try(InputStream stream=z.getInputStream(item)){
            return new DexBackedDexFile(Opcodes.forApi(37),ByteBuffer.wrap(stream.readAllBytes()));
        }
    }
    static void verify(String apk,Set<String> runtime) throws Exception {
        Map<String,ClassDef> types=new HashMap<>();
        Map<String,Integer> members=new HashMap<>();
        Map<String,Integer> calls=new TreeMap<>();
        Set<String> unresolved=new TreeSet<>();
        Set<String> inherited=new TreeSet<>();
        int count=0;
        try(ZipFile z=new ZipFile(apk)){
            for(ZipEntry e:Collections.list(z.entries())) if(e.getName().matches("classes[0-9]*[.]dex")){
                for(ClassDef c:dex(z,e).getClasses()){
                    require(types.put(c.getType(),c)==null,"Duplicate definition "+c);
                    if(!c.getType().startsWith(K)) continue;
                    for(Field f:c.getFields())members.put(f.toString(),f.getAccessFlags());
                    for(Method m:c.getMethods())members.put(m.toString(),m.getAccessFlags());
                }
            }
        }
        require(types.keySet().containsAll(runtime),"Missing recall runtime");
        for(ClassDef c:types.values()){
            if(!c.getType().startsWith(K))continue;
            boolean compiled=runtime.contains(c.getType());
            for(Method m:c.getMethods()){
                MethodImplementation body=m.getImplementation();
                if(body==null)continue;
                for(Instruction i:body.getInstructions()){
                    if(!(i instanceof ReferenceInstruction ri))continue;
                    Reference ref=ri.getReference();
                    String target=ref instanceof MethodReference mr?mr.getDefiningClass():
                        ref instanceof FieldReference fr?fr.getDefiningClass():"";
                    if(!target.startsWith(K) || !(compiled || runtime.contains(target)))continue;
                    count++;
                    String full=ref.toString(), signature=full.substring(target.length()+2);
                    if(!compiled)calls.merge(m+" => "+full,1,Integer::sum);
                    Integer access=members.get(full);
                    String type=target;
                    while(access==null && types.containsKey(type)){
                        type=types.get(type).getSuperclass();
                        access=members.get(type+"->"+signature);
                    }
                    if(access==null){
                        if(type!=null && (type.startsWith("Landroid/") || type.startsWith("Ljava/"))
                                && !signature.startsWith("<init>") && !i.getOpcode().name.startsWith("invoke-static")) {
                            inherited.add(type+"->"+signature);
                        }else unresolved.add(full);
                        continue;
                    }
                    String opcode=i.getOpcode().name;
                    if(ref instanceof MethodReference mr && i instanceof VariableRegisterInstruction invoke){
                        boolean stat=opcode.startsWith("invoke-static");
                        require(stat==Modifier.isStatic(access),"Static mismatch "+m+" => "+full);
                        int expected=stat?0:1;
                        for(CharSequence param:mr.getParameterTypes())expected+=("J".contentEquals(param)||"D".contentEquals(param))?2:1;
                        require(invoke.getRegisterCount()==expected,"Invocation word count mismatch "+m+" => "+full);
                        if(i instanceof FiveRegisterInstruction f){
                            int left=expected;
                            for(int reg:new int[]{f.getRegisterC(),f.getRegisterD(),f.getRegisterE(),f.getRegisterF(),f.getRegisterG()})
                                if(left-->0)require(reg<body.getRegisterCount(),"Invalid register "+m);
                        }
                        if(i instanceof RegisterRangeInstruction f)
                            require(f.getStartRegister()+expected<=body.getRegisterCount(),"Invalid register range "+m);
                    }else if(ref instanceof FieldReference){
                        require(opcode.startsWith("s")==Modifier.isStatic(access),"Field access mismatch "+m+" => "+full);
                    }
                }
            }
        }
        require(unresolved.isEmpty(),"Unresolved Knot references "+unresolved);
        REQUIRED.forEach((method,caller)->{
            String key=caller+" => "+OPTIONS+"->"+method;
            require(calls.getOrDefault(key,0)==1,"Missing or duplicate "+key);
        });
        System.out.println(apk+" classes="+types.size()+" extension="+runtime.size()+" references="+count+
            " external inherited="+inherited+"\n"+calls);
    }
    public static void main(String[] args)throws Exception {
        require(args.length>=2,"Arguments: MPP, patched APK(s)");
        Set<String> runtime=new TreeSet<>();
        try(ZipFile z=new ZipFile(args[0])){
            for(ClassDef c:dex(z,z.getEntry("extensions/knot_recall.mpe")).getClasses()){
                require(c.getType().startsWith(K) && runtime.add(c.getType()),"Bad runtime type "+c);
            }
        }
        require(runtime.contains(OPTIONS),"RecallOptions missing");
        for(int k=1;k<args.length;k++)verify(args[k],runtime);
    }
}

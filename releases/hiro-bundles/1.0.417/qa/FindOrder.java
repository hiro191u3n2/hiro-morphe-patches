import java.nio.ByteBuffer;
import java.util.*;
import java.util.zip.*;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;

// Resolve LINE's two sorted outputs, their common row-ID interface and the actual constructor call sites.
public class FindOrder {
    static List<String> refs(Method m) {
        List<String> refs=new ArrayList<>();
        if(m.getImplementation()!=null) for(var i:m.getImplementation().getInstructions())
            if(i instanceof ReferenceInstruction r) refs.add(r.getReference().toString());
        return refs;
    }
    static String one(Collection<String> matches) {
        var distinct=new HashSet<>(matches);
        if(distinct.size()!=1) throw new IllegalStateException(distinct.toString());
        return distinct.iterator().next();
    }
    static String name(String type) { return type.substring(1,type.length()-1).replace('/','.'); }
    static void scan(String apk) throws Exception {
        Set<String> list=new HashSet<>(),holder=new HashSet<>(),model=new HashSet<>();
        List<ClassDef> classes=new ArrayList<>();
        try(var z=new ZipFile("tc/"+apk+".apk")){
            for(var e:Collections.list(z.entries())) if(e.getName().matches("classes[0-9]*[.]dex")) {
                byte[] dex=z.getInputStream(e).readAllBytes();
                // The sort manager, its lambda/comparator and both output models normally reside in this DEX.
                String pool=new String(dex,java.nio.charset.StandardCharsets.ISO_8859_1);
                if(!pool.contains("ChatListSortManager") && !pool.contains("ChatDataHolderListResult(") && !pool.contains("ChatListResult(chatList=")) continue;
                classes.addAll(new DexBackedDexFile(null,ByteBuffer.wrap(dex)).getClasses());
            }
        }
        for(var c:classes) for(var m:c.getMethods()) if(m.getName().equals("toString")){
            var r=refs(m);
            if(!r.contains(", pinnedChatIds=")) continue;
            if(r.contains("ChatListResult(chatList="))list.add(c.getType());
            if(r.contains("ChatDataHolderListResult(chatDataHolderList="))holder.add(c.getType());
        }
        String a=one(list),b=one(holder),ctor="-><init>(Ljava/util/List;Ljava/util/Set;)V";
        Set<String> factories=new HashSet<>(),outputs=new HashSet<>();
        for(var c:classes)for(var m:c.getMethods()){
            if(!m.getReturnType().equals("Ljava/lang/Object;"))continue;
            var r=refs(m);
            if(r.contains(a+ctor)||r.contains(b+ctor)){
                if(!r.contains("Lkotlin/Pair;->a:Ljava/lang/Object;") && r.stream().noneMatch(x->x.startsWith("Lkotlin/Pair;->")))throw new AssertionError(m);
                factories.add(c.getType());outputs.add(r.contains(a+ctor)?a:b);
            }
            if(m.getName().equals("invokeSuspend") && (r.contains("Lkotlin/Pair;-><init>(Ljava/lang/Object;Ljava/lang/Object;)V") || r.contains("Lkotlin/TuplesKt;->to(Ljava/lang/Object;Ljava/lang/Object;)Lkotlin/Pair;")) && r.stream().anyMatch(x->x.contains("->CHATHISTOY_SORTING_KEY:"))) {
                for(String x:r) if(x.endsWith("->getChatId()Ljava/lang/String;"))model.add(x.split("->")[0]);
            }
        }
        if(outputs.size()!=2)throw new AssertionError(outputs);
        // The fallback latest-first comparator reads this boxed timestamp on both arguments.
        String row=one(model);
        Set<String> times=new HashSet<>();
        for(var c:classes)for(var m:c.getMethods()) if(m.getName().equals("compare")){
            var refs=refs(m);
            if(!refs.contains(row) || !(refs.contains("Ljava/lang/Long;->compareTo(Ljava/lang/Object;)I") || refs.stream().anyMatch(x->x.endsWith("(Ljava/lang/Comparable;Ljava/lang/Comparable;)I"))))continue;
            for(var ref:refs)if(ref.startsWith(row+"->")&&ref.endsWith("()Ljava/lang/Long;")&&Collections.frequency(refs,ref)==2)times.add(ref);
        }
        System.out.println(String.join("\t",apk,name(a),name(b),name(one(model)),name(one(factories)),one(times).split("->")[1].split("\\(")[0]));
    }
    public static void main(String[] args)throws Exception {for(String a:args)scan(a);}
}

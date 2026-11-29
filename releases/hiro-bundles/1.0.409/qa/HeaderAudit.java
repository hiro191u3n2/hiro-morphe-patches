import java.io.BufferedInputStream;
import java.util.*;
import java.util.zip.*;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;

public final class HeaderAudit {
    private static final String RUNTIME = "Lapp/hiro/newx/runtime/NewXAbsoluteTime;";
    private static final String USER = "Lcom/x/ui/common/user/";
    static Map<String,ClassDef> read(String apk, Set<String> wanted) throws Exception {
        Map<String,ClassDef> found = new HashMap<>();
        try (ZipFile zip = new ZipFile(apk)) {
            for (ZipEntry entry : Collections.list(zip.entries())) {
                if (!entry.getName().matches("classes[0-9]*\\.dex")) continue;
                DexBackedDexFile dex = DexBackedDexFile.fromInputStream(Opcodes.getDefault(),
                        new BufferedInputStream(zip.getInputStream(entry)));
                for (ClassDef c : dex.getClasses()) {
                    if (wanted.contains(c.getType()) && found.put(c.getType(),c) != null)
                        throw new AssertionError("duplicate "+c.getType());
                }
            }
        }
        return found;
    }
    static int calls(ClassDef cls,String method,String owner,String name) {
        Objects.requireNonNull(cls);
        int count=0;
        for (Method m:cls.getMethods()) {
            if (method != null && !method.equals(m.getName()) || m.getImplementation()==null) continue;
            for (Instruction instruction:m.getImplementation().getInstructions()) {
                if (!(instruction instanceof ReferenceInstruction)) continue;
                Reference ref=((ReferenceInstruction)instruction).getReference();
                if (!(ref instanceof MethodReference)) continue;
                MethodReference target=(MethodReference)ref;
                if (owner.equals(target.getDefiningClass()) && name.equals(target.getName())) count++;
            }
        }
        return count;
    }
    static void expect(int actual,int expected,String what) {
        if (actual!=expected) throw new AssertionError(what+" expected "+expected+" got "+actual);
    }
    public static void main(String[] args) throws Exception {
        boolean current=args[1].equals("12.46"), patched=args[2].equals("fixed");
        String header=current?"Lorg/apache/thrift/scheme/b;":"Lcom/x/sensitivemedia/api/c;";
        String entry=current?"k":"e",user=current?USER+"b0;":USER+"y;";
        String util=current?"Lcom/x/android/utils/n2;":"Lcom/x/android/utils/i2;";
        String[] original=current?new String[]{"f","e","k"}:new String[]{"g","f","l"};
        String[] copy={"hiroPostAuthor","hiroPostNameRow","hiroPostTimestamp"};
        String[] restarts=current?new String[]{USER+"p0;",USER+"f0;","Lcom/x/media/playback/m;"}
                :new String[]{USER+"l0;",USER+"c0;","Lai/x/grok/bots/calls/impl/c1;"};
        String post="Lcom/x/urt/items/post/g;",quote="Lcom/x/ui/common/post/quote/b;";
        String detail=current?"Lcom/x/urt/items/post/b2;":"Lcom/x/urt/items/post/a2;";
        String access="Lcom/x/urt/items/post/accessibility/"+(current?"d;":"b;");
        String dm="Lcom/x/dm/chat/composables/"+(current?"x2;":"");
        Set<String> wanted=new HashSet<>(Arrays.asList(header,user,post,quote,detail,access,util,RUNTIME,dm));
        for(String restart:restarts) {
            wanted.add(restart);
            wanted.add(restart.replace(";","HiroPostTime;"));
        }
        Map<String,ClassDef> classes=read(args[0],wanted);
        expect(calls(classes.get(post),null,header,entry),1,"timeline post header");
        if(calls(classes.get(quote),null,header,entry)<1) throw new AssertionError("quote post header");
        expect(calls(classes.get(header),entry,user,original[0]),patched?0:1,"header to shared row");
        expect(calls(classes.get(header),entry,user,copy[0]),patched?1:0,"header to post row");
        for(int i=0;i<3;i++) {
            String nextOwner=i==2?util:user,next=i==2?"i":original[i+1];
            expect(calls(classes.get(user),original[i],nextOwner,next),1,"shared "+original[i]);
            expect(calls(classes.get(restarts[i]),"invoke",user,original[i]),1,"shared restart "+i);
            if(patched) {
                String clone=restarts[i].replace(";","HiroPostTime;");
                expect(calls(classes.get(user),copy[i],i==2?RUNTIME:user,i==2?"post":copy[i+1]),1,"copied "+i);
                expect(calls(classes.get(user),copy[i],clone,"<init>"),1,"construct post restart "+i);
                expect(calls(classes.get(clone),"invoke",user,copy[i]),1,"post restart "+i);
                expect(calls(classes.get(user),copy[i],nextOwner,next),0,"return to shared display chain");
            }
        }
        if (current && calls(classes.get(dm),null,user,original[1])<1) throw new AssertionError("DM route changed");
        if(patched) {
            expect(calls(classes.get(detail),null,RUNTIME,"detail"),2,"details");
            expect(calls(classes.get(access),null,RUNTIME,"accessible"),1,"accessibility");
            expect(calls(classes.get(RUNTIME),"fromInstant","Lkotlin/time/Instant;","e"),1,"epoch millis");
            expect(calls(classes.get(RUNTIME),"post",RUNTIME,"fromInstant"),1,"post formatter");
        }
        System.out.println("PASS "+args[0]+" "+args[2]+" "+args[1]);
    }
}

import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.io.*;
public class VerifyFcm {
    static final String SERVICE = "Ljp/naver/line/android/service/fcm/LineFirebaseMessagingService;";
    static final String BASE = "Lcom/google/firebase/messaging/FirebaseMessagingService;";
    static final String MSG = "Lvz/t0;";
    static final Map<String, List<String>> matches = new TreeMap<>();
    static void parse(ZipInputStream stream) throws Exception {
        ZipEntry e;
        while((e=stream.getNextEntry())!=null) {
            if (e.getName().endsWith(".apk")) {
                parse(new ZipInputStream(new ByteArrayInputStream(stream.readAllBytes())));
                continue;
            }
            if (!e.getName().matches("classes[0-9]*\\.dex")) continue;
            var dex=new DexBackedDexFile(null, java.nio.ByteBuffer.wrap(stream.readAllBytes()));
            for (ClassDef c:dex.getClasses()) {
                if (!SERVICE.equals(c.getType()) && !BASE.equals(c.getType()))continue;
                System.out.println(c.getType()+" extends "+c.getSuperclass());
                List<String> found=new ArrayList<>();
                for (Method m:c.getMethods()) {
                    if(!"V".equals(m.getReturnType()) || m.getName().startsWith("<") || m.getParameterTypes().size()!=1 ||
                            !MSG.equals(m.getParameterTypes().get(0).toString())) continue;
                    System.out.println(m+" flags="+m.getAccessFlags());
                    found.add(m.getName());
                }
                if(matches.put(c.getType(),found)!=null)throw new AssertionError("duplicate service");
            }
        }
    }
    public static void main(String[] args) throws Exception {
        try(ZipInputStream stream=new ZipInputStream(Files.newInputStream(Path.of(args[0])))) {parse(stream);}
        if(matches.size()!=2||matches.get(SERVICE).size()!=1||!matches.get(BASE).containsAll(matches.get(SERVICE)))
           throw new AssertionError(matches);
        System.out.println("FCM method match verified: "+matches);
    }
}

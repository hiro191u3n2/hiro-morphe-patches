import java.util.*;
import java.util.zip.*;
import java.nio.ByteBuffer;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
class NativeContract {
    public static void main(String[] args) throws Exception {
        String owner="Ljp/naver/line/android/thrift/client/impl/LegacyTalkServiceClientImpl;";
        String signature="(ILjava/lang/String;Ljava/lang/String;)V";
        for(String apk:args) try(ZipFile zip=new ZipFile(apk)) {
            int methods=0;Set<String> rpc=new HashSet<>(),calls=new HashSet<>();
            for(ZipEntry entry:Collections.list(zip.entries())){
                if(!entry.getName().matches("classes[0-9]*[.]dex")) continue;
                byte[] raw=zip.getInputStream(entry).readAllBytes();
                String strings=new String(raw,java.nio.charset.StandardCharsets.ISO_8859_1);
                if(!strings.contains(owner)) continue;
                var dex=new DexBackedDexFile(null,ByteBuffer.wrap(raw));
                for(var c:dex.getClasses()){
                    String type=c.getType();
                    if(!type.equals(owner) && !type.startsWith(owner.substring(0,owner.length()-1)+"$")) continue;
                    for(var m:c.getMethods()){
                        if(m.getImplementation()==null)continue;
                        boolean service=m.toString().startsWith(owner+"->") && m.toString().endsWith(signature);
                        if(service) methods++;
                        for(var i:m.getImplementation().getInstructions()) if(i instanceof ReferenceInstruction r){
                            var ref=r.getReference();
                            if(service && ref instanceof MethodReference x && x.getName().equals("<init>") &&
                                    x.getParameterTypes().size()==4) calls.add(x.getDefiningClass());
                            if(ref instanceof StringReference s && s.getString().equals("sendChatChecked")) rpc.add(type);
                        }
                    }
                }
            }
            if(methods!=1 || Collections.disjoint(rpc,calls)) throw new AssertionError(apk+" "+methods+" "+calls+" "+rpc);
            System.out.println(apk+" verified typed sendChatChecked RPC");
        }
    }
}

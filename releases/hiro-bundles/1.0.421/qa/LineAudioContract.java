import java.nio.ByteBuffer;
import java.util.*;
import java.util.zip.*;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;

class LineAudioContract {
    static final String A="Lcom/linecorp/andromeda/", V="Lcom/linecorp/voip2/";
    final Map<String,ClassDef> types=new HashMap<>();
    LineAudioContract(String file) throws Exception {
        try(ZipFile z=new ZipFile(file)){
            for(var e:Collections.list(z.entries())) if(e.getName().matches("classes[0-9]*[.]dex")){
                var dex=new DexBackedDexFile(null,ByteBuffer.wrap(z.getInputStream(e).readAllBytes()));
                for(var cls:dex.getClasses()) if(cls.getType().startsWith(A)||cls.getType().startsWith(V)||cls.getType().length()<20)
                    types.put(cls.getType(),cls);
            }
        }
    }
    void method(String c,String m){for(Method item:types.get(c).getMethods())if(item.toString().equals(c+"->"+m))return;throw new AssertionError(c+"->"+m);}
    String type(String c,String field){
        for(Field f:types.get(c).getFields())if(f.getName().equals(field))return f.getType();
        throw new AssertionError(c+"."+field);
    }
    void check(String owner,String media,String peer,String getter,String core){
        String info=V+"access/connect/VoIPFreeCallConnectInfo;", audio=A+"audio/c;", attr=A+"audio/AudioAttributes;";
        method(owner,"<init>(Landroid/content/Context;"+info+")V");method(owner,"q()V");method(owner,"g()"+A+"AudioControl;");
        String midType=null;
        for(Method m:types.get(info).getMethods())if(m.getName().equals(media) && m.getParameterTypes().isEmpty())midType=m.getReturnType();
        if(midType==null || !type(midType,"AUDIO").equals(midType) || !type(midType,"VIDEO").equals(midType))throw new AssertionError(media);
        for(String dir:List.of("Incoming","Outgoing")){
            String parcel=V+"access/connect/VoIPFreeCall"+dir+"ConnectInfo;";
            method(parcel,peer+"()Ljava/lang/String;");method(parcel,media+"()"+midType);
        }
        String parent=V+"service/freecall/FreeCallFragment;", child=V+"service/freecall/voice/FreeCallVoiceFragment;";
        String superOwner=types.get(owner).getSuperclass();
        boolean hasGetter=false;
        for(Method m:types.get(parent).getMethods()) if(m.getName().equals(getter) && m.getParameterTypes().isEmpty() &&
            (m.getReturnType().equals(owner)||m.getReturnType().equals(superOwner))) hasGetter=true;
        if(!hasGetter) throw new AssertionError(getter);
        method(child,"onCreateView(Landroid/view/LayoutInflater;Landroid/view/ViewGroup;Landroid/os/Bundle;)Landroid/view/View;");
        if(!type(A+"core/"+core+";","i").equals(audio) || !type(audio,"b").equals(A+"core/session/AudioStream;") ||
           !type(type(A+"core/session/a;","a"),"a").equals("J"))throw new AssertionError("stream");
        method(A+"jni/AudioJNIImpl;","nAudioControlAudioOpen(JJ"+attr+")V");
        method(attr,"<init>(IIIIIIZZ)V");
        for(String f:List.of("drv","rst","tst","spr","mod","fla"))if(!type(attr,f).equals("I"))throw new AssertionError(f);
        for(String f:List.of("acm","acr"))if(!type(attr,f).equals("Z"))throw new AssertionError(f);
    }
    public static void main(String[] args) throws Exception{
        new LineAudioContract(args[0]).check("L"+args[1]+";",args[2],args[3],args[4],args[5]);
        System.out.println("Verified actual LINE bindings in "+args[0]);
    }
}

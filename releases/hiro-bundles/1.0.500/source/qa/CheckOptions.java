package app.hiro.tiktok4813.manifest;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import javax.xml.parsers.DocumentBuilderFactory;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import org.w3c.dom.Document;

public final class CheckOptions {
    static void require(boolean ok, String why){if (!ok) throw new AssertionError(why);}
    static void manifest(String code, String version, boolean accepted) throws Exception {
        String ns = "http://schemas.android.com/apk/res/android";
        String xml="<manifest package=\"com.zhiliaoapp.musically\" xmlns:android=\""+ns+"\" android:versionName=\""+version+"\" android:versionCode=\""+code+"\"><uses-sdk android:targetSdkVersion=\"36\"/><application/></manifest>";
        var parser=DocumentBuilderFactory.newInstance();
        parser.setNamespaceAware(true);
        Document doc=parser.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        try {
            TikTokManifest4813.apply(doc);
            TikTokManifest4813.apply(doc);
            require(accepted, "unexpected manifest accepted");
            require(code.equals(doc.getDocumentElement().getAttributeNS(ns,"versionCode")), "versionCode changed");
            var sdk=(org.w3c.dom.Element)doc.getElementsByTagName("uses-sdk").item(0);
            require("37".equals(sdk.getAttributeNS(ns,"targetSdkVersion")),"queue target");
        } catch(IllegalStateException e) {if (accepted) throw e;}
    }
    static final String seek="Lapp/morphe/extension/tiktok/seekbar/SeekbarPatch;";
    static final String hooks="Lapp/hiro/tiktok4753/runtime/LegacyHooks;";
    static void inspect(String path) throws Exception {
        Set<String> wanted=new HashSet<>(List.of("LX/052a;","LX/050f;","LX/06AQ;","LX/075q;",hooks,seek));
        Map<String,Integer> calls=new TreeMap<>();
        int checks=0;
        try (ZipFile z=new ZipFile(path)) {
            for (var e:Collections.list(z.entries())) {
                if (!e.getName().matches("classes[0-9]*\\.dex")) continue;
                byte[] data;
                try (InputStream in=z.getInputStream(e)){data=in.readAllBytes();}
                var d=new DexBackedDexFile(Opcodes.forApi(30), ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN));
                for (ClassDef c:d.getClasses()) {
                    if(!wanted.remove(c.getType())) continue;
                    for(Method m:c.getMethods()){
                        if (c.getType().equals(hooks)) require(!m.getName().equals("seekbarType"),"Hiro still overrides progress");
                        if(m.getImplementation()==null || c.getType().equals(seek)) continue;
                        List<Instruction> code=new ArrayList<>();
                        for(Instruction i:m.getImplementation().getInstructions()){
                            code.add(i);
                            if(i instanceof ReferenceInstruction r && r.getReference() instanceof MethodReference ref && seek.equals(ref.getDefiningClass())){
                                String key=ref.getName();
                                calls.merge(key,1,Integer::sum);
                                System.out.println(c.getType()+" "+m.getName()+" -> "+key);
                            }
                        }
                        if(c.getType().equals("LX/050f;") && m.getName().equals("LJI") && m.getParameterTypes().isEmpty() && m.getReturnType().equals("Z")){
                            require(code.size()>2 && !(code.get(0).getOpcode()==Opcode.CONST_4 && code.get(1).getOpcode()==Opcode.RETURN),"unconditional preview override");
                            checks++;
                        }
                    }
                }
            }
        }
        require(wanted.isEmpty() && checks==1,"Missing targets "+wanted);
        for(String gate:List.of("overrideDraftProgressBar","overrideSeekbarShowType","forceSeekbarRefresh","onPreviewCheck","overrideVideoMask"))
            require(Integer.valueOf(1).equals(calls.get(gate)),"unexpected gate count "+calls);
        require(Integer.valueOf(2).equals(calls.get("isEnabled")),"expected two setting checks");
        System.out.println("Metra progress calls "+calls);
    }
    public static void main(String[] args) throws Exception {
        manifest("2024801030","48.1.3",true);
        manifest("2147483647","48.1.3",true);
        manifest("1","48.1.3",false);
        manifest("2024801030","47.4.3",false);
        if(args.length>0) inspect(args[0]);
        System.out.println("PASS");
    }
}

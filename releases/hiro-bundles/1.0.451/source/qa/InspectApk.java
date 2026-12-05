import com.android.apksig.ApkVerifier;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.Opcode;
import java.io.*;
import java.util.*;
import java.util.zip.*;

class InspectApk {
    static Map<String,ClassDef> read(String path)throws Exception{
        Map<String,ClassDef> all=new HashMap<>();
        try(ZipFile z=new ZipFile(path)){for(ZipEntry e:Collections.list(z.entries()))if(e.getName().matches("classes[0-9]*[.]dex")){
            var file=DexBackedDexFile.fromInputStream(null,new BufferedInputStream(z.getInputStream(e)));
            for(var c:file.getClasses())if(all.put(c.getType(),c)!=null)throw new AssertionError(c.getType());
        }}
        return all;
    }
    public static void main(String[] args)throws Exception{
        var old=read(args[0]);var patched=read(args[1]);
        if(!patched.keySet().containsAll(old.keySet()))throw new AssertionError("Original classes missing");
        if(!new ApkVerifier.Builder(new File(args[1])).build().verify().isVerifiedUsingV2Scheme())throw new AssertionError("APK signature");
        Set<String> extensionMethods=new HashSet<>();
        for (var cls:patched.values()) if(cls.getType().startsWith("Lapp/hiro/volumeace/"))
            for (var method:cls.getMethods()) extensionMethods.add(method.toString());
        Map<String,Integer> hits=new TreeMap<>();
        int hostStops=0;
        for (var cls:patched.values()) if(old.containsKey(cls.getType())) for(var m:cls.getMethods()) {
            if(m.getImplementation()==null)continue;
            for(var ins:m.getImplementation().getInstructions()) {
                if(!(ins instanceof ReferenceInstruction r) || !(r.getReference() instanceof MethodReference ref))continue;
                if(ref.getDefiningClass().startsWith("Lapp/hiro/volumeace/")) {
                    if(!extensionMethods.contains(ref.toString()) || ins.getOpcode()!=Opcode.INVOKE_STATIC)
                        throw new AssertionError("Unresolved host call " + ref);
                    hits.merge(ref.getName(),1,Integer::sum);
                }
                if(cls.getType().equals("Lit/braincrash/volumeace/VolumeAce;") && m.getName().equals("onStop")
                        && ins.getOpcode()==Opcode.INVOKE_SUPER) {
                    if(!ref.getName().equals("onStop"))throw new AssertionError("Mismatched activity lifecycle " + ref);
                    hostStops++;
                }
            }
        }
        var expected=Map.ofEntries(
            Map.entry("start",1),Map.entry("stop",1),Map.entry("deliver",3),Map.entry("next",1),
            Map.entry("forward",10),Map.entry("visible",1),Map.entry("sendIfPlaced",18),
            Map.entry("layoutForLaunch",1),Map.entry("displayRequested",7),Map.entry("startFromSystem",2),
            Map.entry("startFromApp",3),Map.entry("editorOpened",2),Map.entry("editorClosed",2),
            Map.entry("showAutomaticPreference",1),Map.entry("ringLock",1),Map.entry("mediaLock",1),
            Map.entry("pauseLocks",1),Map.entry("stockWidgetEvent",3),Map.entry("optionChanged",1),
            Map.entry("setFromKnob",1),Map.entry("restoreRingerMode",1),Map.entry("restoreStream",2));
        if(!expected.equals(hits) || hostStops!=1)throw new AssertionError(hits);
        System.out.println("Original classes "+old.size()+", patched "+patched.size()+
            ", original classes preserved, APK v2 OK, verified extension calls "+hits);
    }
}

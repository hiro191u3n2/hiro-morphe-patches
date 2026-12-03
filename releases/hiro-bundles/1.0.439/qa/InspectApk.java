import com.android.apksig.ApkVerifier;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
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
        Map<String,Integer> hits=new TreeMap<>();
        for(var cls:patched.values())if(old.containsKey(cls.getType()))for(var m:cls.getMethods())if(m.getImplementation()!=null)
            for(var ins:m.getImplementation().getInstructions())if(ins instanceof ReferenceInstruction r){
                String ref=r.getReference().toString();
                if(ref.startsWith("Lapp/hiro/volumeace/"))hits.merge(ref.split("->")[1].split("[(]")[0],1,Integer::sum);
            }
        if(!hits.equals(Map.of("start",1,"stop",1,"deliver",3,"next",1,"forward",10,"visible",1,"sendIfPlaced",18,"layoutForLaunch",1)))throw new AssertionError(hits);
        System.out.println("Original classes "+old.size()+", patched "+patched.size()+", original classes preserved, APK v2 OK, host call sites "+hits);
    }
}

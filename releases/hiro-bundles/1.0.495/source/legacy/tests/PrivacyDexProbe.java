import app.hiro.tiktok4813.patches.LegacyPrivacy;
import app.morphe.patcher.*;
import app.morphe.patcher.dex.*;
import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.PatchClasses;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.dexbacked.reference.DexBackedStringReference;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.value.StringEncodedValue;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import java.util.*;
import java.util.zip.*;
import java.nio.*;
import java.io.*;
public class PrivacyDexProbe {
 static int constants, fields, methods;
 static boolean matches(String s){return !LegacyPrivacy.rewriteTrackingHosts(s).equals(s);}
 static void collect(DexBackedDexFile d,Set<ClassDef> changed){
   BitSet matches=new BitSet();int ix=0;
   for(String s:d.getStringSection()){if(matches(s))matches.set(ix);ix++;}
   if(matches.isEmpty()) return;
   for(var c:d.getClasses()){
     int before=constants+fields;
     for(var f:c.getStaticFields())if(f.getInitialValue() instanceof StringEncodedValue&&matches(((StringEncodedValue)f.getInitialValue()).getValue()))fields++;
     for(var m:c.getMethods())if(m.getImplementation()!=null){
        int prev=constants;
        for(Instruction i:m.getImplementation().getInstructions())if(i.getOpcode()==Opcode.CONST_STRING||i.getOpcode()==Opcode.CONST_STRING_JUMBO){
           if(matches.get(((DexBackedStringReference)((ReferenceInstruction)i).getReference()).stringIndex))constants++;
        }
        if(prev!=constants)methods++;
     }
     if(before!=constants+fields)changed.add(ImmutableClassDef.of(c));
   }
 }
 public static void main(String[] a)throws Exception{
   Set<ClassDef> subset=new LinkedHashSet<>();int n=0;
   try(ZipFile z=new ZipFile(a[0])){
     for(ZipEntry e:Collections.list(z.entries()))if(e.getName().matches("classes[0-9]*\\.dex")){
       n++;collect(new DexBackedDexFile(null,ByteBuffer.wrap(z.getInputStream(e).readAllBytes())),subset);
     }
   }
   if(n!=60||subset.size()!=84||methods!=92||constants!=156||fields!=2)throw new AssertionError("unexpected primary DEX result");
   System.out.println("DEX="+n+" matching classes="+subset.size()+" methods="+methods+" constants="+constants+" fields="+fields);
   PatcherConfig cfg=new PatcherConfig(new File(a[0]),new File("privacy-probe-temp"),Set.of(),BytecodeMode.FULL,NoOpDexVerifier.INSTANCE,null,null,true,null,Map.of());
   PackageMetadata meta=new PackageMetadata("com.zhiliaoapp.musically","48.1.3","2024801030",null,Map.of());
   try(BytecodePatchContext c=new BytecodePatchContext(cfg,meta)){
     c.setPatchClasses$morphe_patcher(new PatchClasses(subset,null));
     c.setOpcodes$morphe_patcher(Opcodes.getDefault());
     LegacyPrivacy.blockDirectTrackingEndpoints(c);
     DexPool pool=new DexPool(Opcodes.getDefault());MemoryDataStore out=new MemoryDataStore();
     for(ClassDef cl:subset)pool.internClass(c.classDefBy(cl.getType()));
     pool.writeTo(out);byte[] bytes=out.getData();out.close();
     DexBackedDexFile result=new DexBackedDexFile(null,ByteBuffer.wrap(bytes));
     if(result.getClasses().size()!=subset.size())throw new AssertionError("transform count");
     Set<ClassDef> post=new HashSet<>();collect(result,post);
     if(!post.isEmpty())throw new AssertionError("residual");
     for(String host:List.of("log-boot.tiktokv.com","api.tiktokv.com","www.tiktok.com","api16-normal-c-useast1a.tiktokv.com"))
       if(matches(host))throw new AssertionError("allowed host "+host);
     System.out.println("PASS no residual matching constants or fields, retained allowed hosts");
   }
 }
}

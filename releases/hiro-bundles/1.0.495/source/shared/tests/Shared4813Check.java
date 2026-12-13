/* SPDX-License-Identifier: GPL-3.0-only */
import app.hiro.tiktoklink4813.patches.TikTokLinkDirectPatch;
import app.morphe.patcher.*;
import app.morphe.patcher.dex.*;
import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.dexbacked.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.io.*;
public class Shared4813Check {
 public static void main(String[] args) throws Exception {
   Set<String> want = new HashSet<>(Arrays.asList("LX/0D40;","LX/0BxS;","LX/0Zyg;","LX/05sR;","LX/1IZ7;","LX/0LUK;","LX/0LUF;","LX/0LR4;","LX/0LR6;","LX/0LUo;","LX/0LSo;","Lcom/ss/android/ugc/aweme/feed/helper/RecFeedShareComponentController;","Lcom/ss/android/ugc/aweme/detail/ui/saf/DetailSafRootFragment;","Lcom/ss/android/ugc/aweme/deeplink/DeepLinkActivityV2;","Lcom/ss/android/ugc/aweme/main/MainActivity;","Lcom/bytedance/mt/protector/impl/UriProtector;"));
   var config=new PatcherConfig(new File(args[0]),new File("build/check"),Set.of(),BytecodeMode.FULL,NoOpDexVerifier.INSTANCE,null,null,true,null,Map.of());
   var md=new PackageMetadata("com.zhiliaoapp.musically","48.1.3","2024801030",null,Map.of());
   var ctx=new BytecodePatchContext(config,md);
   var cs=new HashSet<ClassDef>();
   try(ZipFile zip=new ZipFile(args[0])) {
      for(int n : new int[]{3,4,5,7,12,19,38}){
       try(var is=zip.getInputStream(zip.getEntry("classes"+n+".dex"))) {
         var dex=new DexBackedDexFile(null,ByteBuffer.wrap(is.readAllBytes()));
         for(var cl:dex.getClasses())if(want.remove(cl.getType()))cs.add(ImmutableClassDef.of(cl));
       }
      }
   }
   if(!want.isEmpty())throw new AssertionError(want);
   var ext=new DexBackedDexFile(null,ByteBuffer.wrap(Files.readAllBytes(Path.of(args[1]))));
   for(var cl:ext.getClasses())cs.add(ImmutableClassDef.of(cl));
   var pc=new PatchClasses(cs,null);
   ctx.setPatchClasses$morphe_patcher(pc);
   ctx.setOpcodes$morphe_patcher(Opcodes.getDefault());
   TikTokLinkDirectPatch.apply(ctx);
   var out=new HashSet<ClassDef>();
   for(var cl:cs)out.add(pc.classBy(cl.getType()));
   DexPool.writeTo("build/check.dex",new ImmutableDexFile(Opcodes.getDefault(),out));
   var after=new DexBackedDexFile(null,ByteBuffer.wrap(Files.readAllBytes(Path.of("build/check.dex"))));
   int count=0;
   for (var cl:after.getClasses()) {
     if(!cl.getType().startsWith("Lapp/hiro/"))for (var m : cl.getMethods())if(m.getImplementation()!=null)for(var ins : m.getImplementation().getInstructions()) {
       if(ins instanceof com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction ri && ri.getReference().toString().startsWith("Lapp/hiro/")) {
         System.out.println(m.getName()+" -> "+ri.getReference());count++;
       }
     }
   }
   if(count<15)throw new AssertionError(count);
   System.out.println("PASS 16 native classes, "+count+" extension calls re-read from output DEX");
 }
}

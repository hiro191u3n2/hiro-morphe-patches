import app.hiro.tiktok4813.patches.*;
import app.morphe.patcher.*;
import app.morphe.patcher.dex.*;
import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.PatchClasses;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import java.util.*;
import java.util.zip.*;
import java.nio.*;
import java.io.*;
public class LegacyProbe {
 static final Set<String> TYPES=Set.of("LX/0BIt;","LX/05rH;","LX/052a;","LX/050f;","LX/075q;","LX/06AQ;","LX/0Ddt;","LX/0PBl;",
    "Lcom/ss/android/ugc/aweme/base/ui/assem/FeedSkylightBubbleAssem;",
    "Lcom/ss/android/ugc/feed/platform/cell/interact/info/InteractInfoAreaComponent;",
    "Lcom/ss/android/ugc/aweme/upvote/detail/whitebar/UpvoteVideoAssemNew;",
    "Lcom/ss/android/ugc/aweme/fcpanchor/access/VideoFeedMultiTagAssem;",
    "Lcom/ss/android/ugc/aweme/fcpanchor/access/VideoFeedMultiTagTrigger;");
 public static void main(String[] a)throws Exception{
    Set<ClassDef> subset=new HashSet<>();
    try(ZipFile z=new ZipFile(a[0])){
      for(int n:new int[]{3,4,6,8,14,43}){
        String name="classes"+n+".dex";
        DexBackedDexFile dex=new DexBackedDexFile(null,ByteBuffer.wrap(z.getInputStream(z.getEntry(name)).readAllBytes()));
        for(ClassDef c:dex.getClasses())if(TYPES.contains(c.getType()))subset.add(ImmutableClassDef.of(c));
      }
    }
    if(subset.size()!=TYPES.size())throw new AssertionError("wrong class count");
    PatcherConfig cfg=new PatcherConfig(new File(a[0]),new File("legacy-probe-temp"),Set.of(),BytecodeMode.FULL,NoOpDexVerifier.INSTANCE,null,null,true,null,Map.of());
    for(int mask:new int[]{1,2,4,8,16,31,32,33}){
      PackageMetadata meta=new PackageMetadata("com.zhiliaoapp.musically",mask==33?"47.4.3":"48.1.3","2024801030",null,Map.of());
      try(BytecodePatchContext c=new BytecodePatchContext(cfg,meta)){
        c.setPatchClasses$morphe_patcher(new PatchClasses(subset,null));
        c.setOpcodes$morphe_patcher(Opcodes.getDefault());
        if(mask==33){
          try{TikTok4813LegacyPatches.hideText(c);throw new AssertionError("unexpected version accepted");}
          catch(IllegalStateException expected){if(!expected.getMessage().contains("requires the original"))throw expected;}
          System.out.println("PASS rejects unsupported versions");continue;
        }
        if((mask&1)!=0)TikTok4813LegacyPatches.hideText(c);
        if((mask&2)!=0||mask==32)TikTok4813LegacyPatches.hidePromotions(c);
        if(mask==32)TikTok4813LegacyPatches.hideText(c);
        if((mask&4)!=0)TikTok4813LegacyPatches.showSeekbar(c);
        if((mask&8)!=0)TikTok4813LegacyPatches.showThumbnail(c);
        if((mask&16)!=0)TikTok4813LegacyPatches.hideStories(c);
        DexPool pool=new DexPool(Opcodes.getDefault());MemoryDataStore out=new MemoryDataStore();
        for(String t:TYPES)pool.internClass(c.classDefBy(t));
        pool.writeTo(out);byte[] bytes=out.getData();out.close();
        DexBackedDexFile result=new DexBackedDexFile(null,ByteBuffer.wrap(bytes));
        if(result.getClasses().size()!=TYPES.size())throw new AssertionError("transform count");
        System.out.println("PASS mask="+mask+" classes="+result.getClasses().size()+" bytes="+bytes.length);
      }
    }
 }
}

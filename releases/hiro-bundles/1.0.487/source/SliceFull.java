import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.util.*;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
class SliceFull {
 public static void main(String[] argv) throws Exception {
   List<ClassDef> cs = new ArrayList<>();
   for(int i=1; i<argv.length; i++) {
    var f=new DexBackedDexFile(null,ByteBuffer.wrap(Files.readAllBytes(Path.of(argv[i]))));
    for(var c:f.getClasses()){
      String type=c.getType();
      if (type.startsWith("Lapp/morphe/extension/tiktok/feed/SeeThroughBottomBar") || type.equals("Lapp/hiro/tiktokfeed/runtime/FeedPosition;")) { cs.add(c); continue; }
      if (!type.equals("Lapp/morphe/extension/tiktok/feed/VideoOverlayHider;")) continue;
      List<Method> methods=new ArrayList<>();
      for(var m:c.getMethods()) if(Set.of("setHidden","offsetOwned","liftWidgetLayers","roomGained","collectWidgetLayers","leavesRoom").contains(m.getName())){
       System.out.println(argv[i]+" "+m);
       methods.add(m);
      }
      List<Field> fields=new ArrayList<>();
      for(var field:c.getFields())if(Set.of("WIDGETS_LIFTED","HIDDEN_HERE").contains(field.getName())) fields.add(new ImmutableField(type,field.getName(),field.getType(),9,null,List.of(),Set.of()));
      cs.add(new ImmutableClassDef(type,1,"Ljava/lang/Object;",List.of(),null,List.of(),fields,methods));
    }
   }
   DexPool.writeTo(argv[0],new ImmutableDexFile(Opcodes.getDefault(),cs));
 }
}

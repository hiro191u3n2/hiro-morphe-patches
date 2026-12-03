import java.util.*;
import java.io.*;
import java.util.zip.*;
import com.android.tools.smali.dexlib2.dexbacked.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
class HomeIds {
 public static void main(String[] a)throws Exception {
  var ids=new HashSet<Integer>(); for(int i=1;i<a.length;i++)ids.add(Integer.decode(a[i]));
  try(var zip=new ZipFile(a[0])){
   for(var e:Collections.list(zip.entries()))if(e.getName().matches("classes[0-9]*[.]dex")){
    var d=DexBackedDexFile.fromInputStream(null,new BufferedInputStream(zip.getInputStream(e)));
    for(var c:d.getClasses())for(var m:c.getMethods())if(m.getImplementation()!=null)for(var ins:m.getImplementation().getInstructions())if(ins instanceof NarrowLiteralInstruction lit && ids.contains(lit.getNarrowLiteral()))System.out.printf("%08x %s%n",lit.getNarrowLiteral(),m);
   }
  }
 }
}

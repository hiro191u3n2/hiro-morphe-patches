import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.util.*;
class Merge {
 public static void main(String[] args)throws Exception {
   var ops=Opcodes.forApi(26);var classes=new TreeMap<String,ClassDef>();
   for(String in:List.of(args[0],args[1]))for(var c:DexFileFactory.loadDexFile(new File(in),ops).getClasses())
     if(classes.putIfAbsent(c.getType(),c)!=null)throw new IllegalStateException(c.getType());
   DexPool.writeTo(args[2],new ImmutableDexFile(ops,classes.values()));
 }
}

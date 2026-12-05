import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.util.*;
class Merge {
 public static void main(String[] args)throws Exception {
   var ops=Opcodes.forApi(26);var classes=new TreeMap<String,ClassDef>();
   for(var c:DexFileFactory.loadDexFile(new File(args[0]),ops).getClasses())classes.put(c.getType(),c);
   var patch=DexFileFactory.loadDexFile(new File(args[1]),ops).getClasses();
   String root="Lapp/hiro/volumeace/patches/VolumeAcePatch";
   if(!classes.containsKey(root+";"))throw new IllegalStateException("Missing baseline provider");
   classes.keySet().removeIf(t->t.equals(root+";") || t.startsWith(root+"$$ExternalSynthetic"));
   for(var c:patch){
     String t=c.getType();
     if(!(t.equals(root+";") || t.startsWith(root+"$$ExternalSynthetic")) || classes.putIfAbsent(t,c)!=null)
       throw new IllegalStateException(t);
   }
   if(!classes.containsKey(root+";"))throw new IllegalStateException("Missing updated provider");
   DexPool.writeTo(args[2],new ImmutableDexFile(ops,classes.values()));
 }
}

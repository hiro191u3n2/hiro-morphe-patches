import java.io.File;
import java.util.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
class Merge {
 public static void main(String[] args)throws Exception {
  var op=Opcodes.forApi(26);var classes=new TreeMap<String,ClassDef>();
  for(var c:DexFileFactory.loadDexFile(new File(args[0]),op).getClasses())classes.put(c.getType(),c);
  int before=classes.size(); boolean replace=args.length>3;
  if(replace){String p=args[3];if(!classes.containsKey(p+";"))throw new AssertionError(p);
    classes.keySet().removeIf(k->k.equals(p+";")||k.startsWith(p+"$"));}
  for(var c:DexFileFactory.loadDexFile(new File(args[1]),op).getClasses())if(classes.put(c.getType(),c)!=null)throw new AssertionError(c.getType());
  DexPool.writeTo(args[2],new ImmutableDexFile(op,classes.values()));
  System.out.println(before+" -> "+classes.size());
 }
}

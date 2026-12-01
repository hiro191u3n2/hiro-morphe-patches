import java.io.*;
import java.nio.file.*;
import java.util.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.dexbacked.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.writer.pool.*;
import com.android.tools.smali.dexlib2.writer.io.*;

class ReplaceProvider {
  static DexBackedDexFile read(String path) throws IOException {
    try(var s=new BufferedInputStream(Files.newInputStream(Path.of(path)))) {return DexBackedDexFile.fromInputStream(null,s);}
  }
  public static void main(String[] args)throws Exception {
    var pool=new DexPool(Opcodes.forDexVersion(38));
    var replacements=read(args[1]).getClasses();
    var group=new HashMap<String,ClassDef>();
    String top="Lapp/hiro/knot/patches/FixedTalkOrderPatch";
    for(var c:replacements){
      if(!c.getType().equals(top+";")&&!c.getType().startsWith(top+"$$ExternalSynthetic"))throw new IllegalStateException(c.getType());
      group.put(c.getType(),c);
    }
    if(!group.containsKey(top+";"))throw new IllegalStateException("Missing provider");
    var old=new HashSet<String>();
    for(var c:read(args[0]).getClasses()){
      if(c.getType().equals(top+";")||c.getType().startsWith(top+"$$ExternalSynthetic")) old.add(c.getType());
      else pool.internClass(c);
    }
    if(!old.contains(top+";"))throw new IllegalStateException("Provider class inventory changed: "+old+" / "+group.keySet());
    for(var c:replacements)pool.internClass(c);
    var out=new FileDataStore(new File(args[2]));try{pool.writeTo(out);}finally{out.close();}
  }
}

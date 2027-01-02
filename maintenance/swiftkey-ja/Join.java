import java.io.File;
import java.util.TreeMap;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import brut.androlib.smali.SmaliBuilder;

public final class Join {
  public static void main(String[] a) throws Exception {
    new SmaliBuilder(26).build(new File("changed"), new File("overlay.dex"));
    Opcodes op=Opcodes.forApi(26);
    Map<String,ClassDef> classes=new TreeMap<>();
    Set<String> expected=new HashSet<>();
    for(String name:a)expected.add("Lhiro/swiftkey/"+name+";");
    for(String input:new String[]{"baseline.dex","overlay.dex","dex/classes.dex"}){
      for(ClassDef cls:DexFileFactory.loadDexFile(new File(input),op).getClasses()){
        String type=cls.getType();
        if(input.startsWith("dex/")&&!type.startsWith("Lhiro/swiftkey/Boost268"))throw new IllegalArgumentException(type);
        boolean replacing=classes.put(type,cls)!=null;
        if(input.equals("overlay.dex")?(!replacing||!expected.remove(type)):replacing)
          throw new IllegalStateException(type);
      }
    }
    if(!expected.isEmpty()||!classes.containsKey("Lhiro/swiftkey/Boost268;"))throw new IllegalStateException(expected.toString());
    DexPool p=new DexPool(op);
    for(ClassDef c:classes.values())p.internClass(c);
    FileDataStore out=new FileDataStore(new File("result.dex"));
    try{p.writeTo(out);}finally{out.close();}
    System.out.println("Joined "+classes.size()+" DEX classes");
  }
}

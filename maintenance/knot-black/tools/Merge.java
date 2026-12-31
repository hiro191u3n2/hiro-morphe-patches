import java.io.*;
import java.nio.file.*;
import java.util.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.dexbacked.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.writer.pool.*;
import com.android.tools.smali.dexlib2.writer.io.*;
public class Merge {
    static java.util.Set<String> prefixes=new HashSet<>();
    static boolean ours(ClassDef c){
        String name=c.getType().substring(1,c.getType().length()-1);
        int sep=name.indexOf('$');
        return prefixes.contains(sep<0?name:name.substring(0,sep));
    }
    static DexBackedDexFile read(String file)throws IOException {
        return new DexBackedDexFile(null,java.nio.ByteBuffer.wrap(Files.readAllBytes(Path.of(file))));
    }
    static byte[] serialize(Iterable<? extends ClassDef> classes, Opcodes ops) throws Exception {
        DexPool pool=new DexPool(ops);
        for(ClassDef c: classes)pool.internClass(c);
        MemoryDataStore store=new MemoryDataStore();
        pool.writeTo(store);
        return store.getData();
    }
    public static void main(String[] args)throws Exception{
        var previous=read(args[0]);var next=read(args[1]);var ops=previous.getOpcodes();
        var contents = new TreeMap<String,ClassDef>();
        int removed=0;
        for(ClassDef c:next.getClasses()){
            String name=c.getType().substring(1,c.getType().length()-1);
            if(!name.split("[$]")[0].equals("app/hiro/knot/patches/PureBlackPatch"))
                throw new IllegalStateException("Bad class: "+name);
            prefixes.add(name.split("[$]")[0]);
        }
        if(prefixes.isEmpty())throw new IllegalStateException("No replacement");
        for(ClassDef c:previous.getClasses()){
            if(!ours(c)) contents.put(c.getType(),c);
            else {removed++;System.out.println("Replacing "+c.getType());}
        }
        if(removed!=0)throw new IllegalStateException("Existing patch "+prefixes);
        int kept=contents.size();
        var expected=serialize(contents.values(),ops);
        for(ClassDef c:next.getClasses()){
            if(!ours(c)||contents.put(c.getType(),c)!=null) throw new IllegalStateException(c.getType());
        }
        Files.write(Path.of(args[2]),serialize(contents.values(),ops));
        var other=read(args[2]).getClasses().stream().filter(c->!ours(c)).toList();
        if(!Arrays.equals(expected,serialize(other,ops))) throw new IllegalStateException("Unrelated change");
        System.out.printf("Knot shared DEX %d -> %d; unchanged existing definitions %d%n",removed,contents.size()-kept,kept);
    }
}

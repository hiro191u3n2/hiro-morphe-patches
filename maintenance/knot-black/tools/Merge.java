import java.io.*;
import java.nio.file.*;
import java.util.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.dexbacked.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.writer.pool.*;
import com.android.tools.smali.dexlib2.writer.io.*;
public class Merge {
    static byte[] serialize(Iterable<? extends ClassDef> classes, Opcodes ops) throws Exception {
        DexPool pool=new DexPool(ops);
        for(ClassDef c: classes)pool.internClass(c);
        MemoryDataStore store=new MemoryDataStore();
        pool.writeTo(store);
        return store.getData();
    }
}

import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import java.util.*;
import java.util.zip.*;
import java.io.*;
/** Verify references of all extension types in the actual patched APK. */
public class VerifyAudio {
    public static void main(String[] args) throws Exception {
        Set<String> owned=new HashSet<>();
        try(ZipFile m=new ZipFile(args[0])){
            byte[] b=m.getInputStream(m.getEntry("extensions/knot_call_audio.mpe")).readAllBytes();
            for(ClassDef c:new DexBackedDexFile(Opcodes.forApi(26),java.nio.ByteBuffer.wrap(b)).getClasses()) owned.add(c.getType());
        }
        if(owned.size()<50)throw new AssertionError();
        // Xposed is supplied at run time. Match every Chain descriptor against
        // the prior release, never include framework classes in the extension.
        Set<String> framework=new HashSet<>();
        try(ZipFile m=new ZipFile(args[1])){
            var b=java.nio.ByteBuffer.wrap(m.getInputStream(m.getEntry("extensions/knot_call_audio.mpe")).readAllBytes());
            for(ClassDef c:new DexBackedDexFile(Opcodes.forApi(26),b).getClasses())
                for(Method fn:c.getMethods()) if(fn.getImplementation()!=null)
                    for(Instruction i:fn.getImplementation().getInstructions())
                        if(i instanceof ReferenceInstruction r && r.getReference() instanceof MethodReference mr && mr.getDefiningClass().equals("Lio/github/libxposed/api/XposedInterface$Chain;"))framework.add(mr.toString());
        }
        if(framework.size()!=5)throw new AssertionError(framework);
        for(int k=2;k<args.length;k++){
            Set<String> defs=new HashSet<>(), refs=new HashSet<>(), seen=new HashSet<>();
            int count=0;
            try(ZipFile z=new ZipFile(args[k])){
                for(var e:Collections.list(z.entries())) if(e.getName().matches("classes[0-9]*[.]dex")){
                    for(ClassDef c:new DexBackedDexFile(Opcodes.forApi(37),java.nio.ByteBuffer.wrap(z.getInputStream(e).readAllBytes())).getClasses()){
                        if(!seen.add(c.getType()))throw new AssertionError("duplicate "+c.getType());
                        for(Field f:c.getFields())defs.add(f.toString());
                        for(Method m:c.getMethods()){
                            defs.add(m.toString());
                            if(m.getImplementation()==null || !owned.contains(c.getType())) continue;
                            for(Instruction i:m.getImplementation().getInstructions()) if(i instanceof ReferenceInstruction r) {
                                Reference t=r.getReference();
                                String clazz=t instanceof MethodReference a?a.getDefiningClass():t instanceof FieldReference a?a.getDefiningClass():"";
                                if(owned.contains(clazz)||clazz.startsWith("Lapp/zipper/knot/")||clazz.startsWith("Lio/github/libxposed/api/XposedInterface$Chain;")){
                                    String key=t.toString();
                                    if(key.endsWith("->ordinal()I")||key.contains("->getClass()Ljava/lang/Class;")||key.endsWith("->name()Ljava/lang/String;"))continue;
                                    refs.add(key);count++;
                                }
                            }
                        }
                    }
                }
            }
            if(!seen.containsAll(owned))throw new AssertionError("missing classes");
            refs.removeAll(defs); if(!refs.equals(framework))throw new AssertionError(refs); refs.removeAll(framework);
            if(!refs.isEmpty())throw new AssertionError(refs);
            System.out.println(args[k]+" total="+seen.size()+" extension="+owned.size()+" references="+count);
        }
    }
}

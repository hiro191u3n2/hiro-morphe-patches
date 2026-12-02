import java.util.*;import java.nio.*;import java.nio.file.*;import java.util.zip.*;import com.android.tools.smali.dexlib2.dexbacked.*;import com.android.tools.smali.dexlib2.iface.*;
class BindingsCheck {
 static String desc(String s){return "L"+s.replace('.','/')+";";}
 static void need(boolean b,String s){if(!b)throw new AssertionError(s);}
 public static void main(String[]args)throws Exception {
 for(var line:Files.readAllLines(Path.of(args[0]))){var c=line.split("\t");var wanted=Set.of(desc(c[1]),desc(c[3]),desc(c[7]),desc(c[8]));var seen=new HashSet<String>();try(var z=new ZipFile(Path.of(args[1],"line"+c[0]+".apk").toFile())){
 for(var e:Collections.list(z.entries()))if(e.getName().matches("classes[0-9]*[.]dex")){
 var d=new DexBackedDexFile(null,ByteBuffer.wrap(z.getInputStream(e).readAllBytes()));for(var cl:d.getClasses()){var t=cl.getType();if(!wanted.contains(t))continue;seen.add(t);
 if(t.equals(desc(c[3]))||t.equals(desc(c[8]))){need((cl.getAccessFlags()&1)!=0,t);boolean found=false;for(var f:cl.getStaticFields())if(f.getName().equals("a")&&f.getType().equals(t)&&(f.getAccessFlags()&9)==9)found=true;need(found,t);}
 if(t.equals(desc(c[1]))){int count=0;for(var m:cl.getMethods())if(m.getName().equals(c[2]) && m.getParameterTypes().equals(Collections.nCopies(3,"Ljava/lang/Object;")) && m.getReturnType().equals("Ljava/lang/Object;"))count++;need(count==1,t);}
 if(t.equals(desc(c[7]))){boolean ok=false;for(var m:cl.getMethods())if(m.getName().equals("a")&&m.getParameterTypes().equals(List.of(desc(c[5]),desc(c[6]),"I"))&&(m.getAccessFlags()&8)!=0&&m.getReturnType().equals("V"))ok=true;need(ok,t);}
 }}need(seen.equals(wanted),c[0]);System.out.println(c[0]+" OK");}}
 }
}

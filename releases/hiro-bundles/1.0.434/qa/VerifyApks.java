import java.io.*;
import java.util.*;
import java.util.zip.*;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.*;
import com.android.apksig.ApkVerifier;
class VerifyApks {
 static Map<String,ClassDef> read(String p)throws Exception{
  Map<String,ClassDef> classes=new HashMap<>();try(ZipFile z=new ZipFile(p)){
   for(var e:Collections.list(z.entries()))if(e.getName().matches("classes[0-9]*[.]dex")){
    var dex=DexBackedDexFile.fromInputStream(null,new BufferedInputStream(z.getInputStream(e)));for(var c:dex.getClasses())if(classes.put(c.getType(),c)!=null)throw new AssertionError(c.getType());
   }
  }return classes;
 }
 static void check(boolean ok,String s){if(!ok)throw new AssertionError(s);}
 public static void main(String[] a)throws Exception{
  var original=read(a[0]);var previous=read(a[4]);String prefix="Lapp/zipper/knot/";
  for(int i=1;i<=3;i++){
   var cls=read(a[i]);check(cls.keySet().containsAll(original.keySet()),"lost original");
   check(new ApkVerifier.Builder(new File(a[i])).build().verify().isVerifiedUsingV2Scheme(),"v2");
   Set<String> members=new HashSet<>();for(var c:cls.values()){for(var m:c.getMethods())members.add(m.toString());for(var f:c.getFields())members.add(f.toString());}
   Set<String> fresh=Set.of("ColdStartHost","FirstUse","VerifiedTable","FixedTalkOrderOption","RankedTalks");
   int refs=0;for(var c:cls.values()){
    if(!fresh.stream().anyMatch(n->c.getType().startsWith(prefix+n)))continue;
    for(var m:c.getMethods())if(m.getImplementation()!=null)for(var ins:m.getImplementation().getInstructions())if(ins instanceof ReferenceInstruction ri){
     var v=ri.getReference();var owner=v instanceof FieldReference f?f.getDefiningClass():v instanceof MethodReference mm?mm.getDefiningClass():null;
     if(owner!=null&&owner.startsWith(prefix)){check(members.contains(v.toString()),"missing ABI: "+v);refs++;}
    }
   }
   if(i==1)check(cls.keySet().containsAll(previous.keySet()),"previous classes removed");
   var targets=new HashSet<String>();
   for(var c:cls.values())for(var m:c.getMethods())if(m.getImplementation()!=null)for(var ins:m.getImplementation().getInstructions())
    if(ins instanceof ReferenceInstruction ri && ri.getReference() instanceof MethodReference r &&
       (r.getDefiningClass().equals(prefix+"FirstUse;")||r.getDefiningClass().equals(prefix+"ColdStartHost;")) && original.containsKey(c.getType()))targets.add(r.getName());
   check(i==3?targets.isEmpty():targets.equals(Set.of("photo","direct","chooser","newChoice","showChoice","launchMethods","edit","editing","skipLayout")),"entries "+targets);
   System.out.println(a[i]+" APK v2; "+original.size()+" original classes retained; "+refs+" runtime ABI references verified; "+targets.size()+" startup entry points");
  }
 }
}

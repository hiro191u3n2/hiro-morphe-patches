import java.io.*;import java.util.*;import java.util.zip.*;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import com.android.apksig.ApkVerifier;
class Verify {
 static void ok(boolean v,String s){if(!v)throw new AssertionError(s);}
 static Map<String,ClassDef> load(String name)throws Exception{
  var result=new HashMap<String,ClassDef>();try(var z=new ZipFile(name)){
   for(var e:Collections.list(z.entries()))if(e.getName().matches("classes[0-9]*[.]dex"))
    for(var c:DexBackedDexFile.fromInputStream(null,new BufferedInputStream(z.getInputStream(e))).getClasses())ok(result.put(c.getType(),c)==null,c.getType());
  }return result;
 }
 static final String K="Lapp/zipper/knot/";
 public static void main(String[] args)throws Exception{
  var orig=load(args[0]);var prior=load(args[1]);
  for(int i=2;i<args.length;i++){
   var cs=load(args[i]);ok(cs.keySet().containsAll(i==2?prior.keySet():orig.keySet()),"classes");
   ok(new ApkVerifier.Builder(new File(args[i])).build().verify().isVerifiedUsingV2Scheme(),"v2");
   Set<String> all=new HashSet<>(),targets=new HashSet<>();
   for(var c:cs.values()){for(var m:c.getMethods())all.add(m.toString());for(var f:c.getFields())all.add(f.toString());}
   int refs=0;for(var c:cs.values()){
    String owner=c.getType();
    for(var m:c.getMethods())if(m.getImplementation()!=null)for(var ins:m.getImplementation().getInstructions())if(ins instanceof ReferenceInstruction rr){
     var r=rr.getReference();var o=r instanceof MethodReference mref?mref.getDefiningClass():r instanceof FieldReference f?f.getDefiningClass():"";
     if(owner.startsWith(K+"HomeHeader")||owner.startsWith(K+"HomeRows")||owner.startsWith(K+"LocaleSource")){
      if(o.startsWith(K)){ok(all.contains(r.toString()),r.toString());refs++;}
      ok(!r.toString().contains("OnGlobalLayoutListener"),"global layout");
     }
     if(orig.containsKey(owner) && (o.equals(K+"HomeRows;")||o.equals(K+"LocaleSource;")))targets.add(((MethodReference)r).getName());
    }
   }ok(targets.equals(i==4?Set.of():Set.of("info","pin","install")),"hooks "+targets);
   try(var one=new ZipFile(args[0]);var two=new ZipFile(args[i])){
    for(var e:Collections.list(one.entries()))if(e.getName().startsWith("lib/")||e.getName().startsWith("assets/")||e.getName().equals("resources.arsc")){
     ok(two.getEntry(e.getName()).getCrc()==e.getCrc(),e.getName());
    }
   }
   System.out.println(args[i]+": APK v2; "+orig.size()+" stock classes; "+refs+" verified runtime references; "+targets);
  }
 }
}

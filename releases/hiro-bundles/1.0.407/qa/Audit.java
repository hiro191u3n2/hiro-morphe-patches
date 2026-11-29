import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.dexbacked.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import java.util.*;import java.util.zip.*;import java.io.*;
public class Audit {
 static Map<String,ClassDef> types=new HashMap<>();
 static boolean has(String t, Reference r,Set<String> seen){
  if(t==null||!seen.add(t))return false;
  ClassDef c=types.get(t);
  if(c==null) {
   String sig=r.toString().split(";->",2)[1];
   return t.equals("Landroid/app/Activity;") && Arrays.asList("isFinishing()Z","isDestroyed()Z","finishAndRemoveTask()V","getWindow()Landroid/view/Window;").contains(sig)
       || t.equals("Ljava/lang/Object;") && Arrays.asList("getClass()Ljava/lang/Class;","toString()Ljava/lang/String;").contains(sig);
  }
  String sig=r.toString().split(";->",2)[1];
  Iterable<? extends Reference> members=r instanceof FieldReference?c.getFields():c.getMethods();
  for(Reference m:members)if(m.toString().endsWith(";->"+sig))return true;
  for(String i:c.getInterfaces())if(has(i,r,seen))return true;
  return has(c.getSuperclass(),r,seen);
 }
 public static void main(String[] a)throws Exception{
  try(ZipFile z=new ZipFile(a[0])){for(ZipEntry e:Collections.list(z.entries()))if(e.getName().matches("classes[0-9]*[.]dex")){
   DexBackedDexFile d=DexBackedDexFile.fromInputStream(Opcodes.getDefault(),new BufferedInputStream(z.getInputStream(e)));
   for(ClassDef c:d.getClasses())if(types.put(c.getType(),c)!=null)throw new Error("Duplicate "+c.getType());
  }}
  Map<String,Integer> calls=new TreeMap<>();int refs=0;
  for(ClassDef c:types.values())for(Method m:c.getMethods()){
   boolean own=c.getType().startsWith("Lapp/hiro/newx");
   boolean probe=own||c.getType().startsWith("Lcom/x/")||c.getType().startsWith("Lai/x/")||c.getType().contains("mlkit_vision_common/c6;")||c.getType().contains("crashlytics/internal/model/t1;");
   if(!probe||m.getImplementation()==null)continue;
   for(Instruction ins:m.getImplementation().getInstructions()){
    if(!(ins instanceof ReferenceInstruction))continue;Reference r=((ReferenceInstruction)ins).getReference();
    if(!(r instanceof MethodReference)&&!(r instanceof FieldReference))continue;
    String owner=r instanceof MethodReference?((MethodReference)r).getDefiningClass():((FieldReference)r).getDefiningClass();
    if(owner.startsWith("Lapp/hiro/newx")&&!own)calls.merge(r.toString(),1,Integer::sum);
    if(own&&!(owner.startsWith("Landroid/")||owner.startsWith("Ljava/")||owner.startsWith("["))){
     if(!types.containsKey(owner)||!has(owner,r,new HashSet<>()))throw new Error("Unresolved "+m+" -> "+r);
     if(r instanceof MethodReference && (ins.getOpcode().name().contains("INTERFACE"))!=((types.get(owner).getAccessFlags()&512)!=0) && !ins.getOpcode().name().contains("STATIC"))throw new Error("Invoke kind: "+r);
     refs++;
    }
   }
  }
  System.out.println("classes="+types.size()+" resolved extension references="+refs);
  calls.forEach((k,v)->System.out.println(v+" "+k));
 }
}

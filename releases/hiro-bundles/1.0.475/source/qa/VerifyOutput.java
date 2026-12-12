import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.apksig.ApkVerifier;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.file.*;
class VerifyOutput {
 static final String K="Lapp/zipper/knot/";
 static void ok(boolean b,Object s){if(!b)throw new AssertionError(s);}
 static Map<String,ClassDef> read(File f)throws Exception{
  var cs=new HashMap<String,ClassDef>();
  try(var zip=new ZipFile(f)){
   for(var e:Collections.list(zip.entries()))if(e.getName().matches("classes[0-9]*[.]dex")){
    var d=DexBackedDexFile.fromInputStream(null,new BufferedInputStream(zip.getInputStream(e)));
    for(var c:d.getClasses())ok(cs.put(c.getType(),c)==null,c.getType());
   }
  }
  return cs;
 }
 static String ref(Instruction x){return x instanceof ReferenceInstruction r?r.getReference().toString():"";}
 static void check(File src,File dst,boolean all,boolean modern)throws Exception{
  var orig=read(src);var out=read(dst);
  ok(out.keySet().containsAll(orig.keySet()),"missing class");
  try(var z=new ZipFile(src); var p=new ZipFile(dst)){
   for(var e:Collections.list(z.entries()))if(e.getName().matches("AndroidManifest.xml|resources.arsc|res/.*|lib/.*|assets/.*|META-INF/xposed/.*"))
    ok(Arrays.equals(z.getInputStream(e).readAllBytes(),p.getInputStream(p.getEntry(e.getName())).readAllBytes()),e.getName());
  }
  if(all){var signature=new ApkVerifier.Builder(dst).build().verify();ok(signature.isVerified()&&signature.isVerifiedUsingV2Scheme(),"signature");}
  var members=new HashSet<String>();
  for(var c:out.values()){
    for(var m:c.getMethods()) members.add(m.toString());
    for(var f:c.getFields()) members.add(f.toString());
  }
  int checked=0, picker=0, table=0, register=0, fcm=0, guard=0;
  for(var c:out.values()){
   String owner=c.getType();if(!owner.startsWith(K))continue;
   ok(!owner.contains("CallRing")&&!owner.contains("RingWhile"),owner);
   for(var m:c.getMethods()){
    var body=m.getImplementation();if(body==null)continue;
    var pc=new TreeMap<Integer,Instruction>();int end=0;
    for(var ins:body.getInstructions()){pc.put(end,ins);end+=ins.getCodeUnits();}
    for(var pos:pc.entrySet()){
     var ins=pos.getValue();String r=ref(ins);
     ok(!r.contains("hiro_ring_while_in_line_call"),r);
     if(!r.startsWith(K))continue;
     if(r.contains("->")&&(!orig.containsKey(owner)||!orig.containsKey(r.split("->")[0]))){
      String type=r.split("->")[0], suffix=r.substring(type.length());
      while(!members.contains(type+suffix)&&out.containsKey(type))type=out.get(type).getSuperclass();
      if(!members.contains(type+suffix)) {
        ok(type.startsWith("Landroid/") || type.startsWith("Ljava/"),m+" unresolved "+r);
        ok(type.equals("Landroid/widget/BaseAdapter;")||type.equals("Landroid/app/Activity;")||type.equals("Ljava/lang/Enum;"),type+suffix);
      }
      checked++;
     }
     if(owner.equals(K+"KnotConfig;")&&r.contains("->register(Ljava/util/List;)V"))register++;
     if(owner.equals(K+"ui/settings/SettingsPage;") && (r.contains("->editorClick(")||r.contains("->pinAction("))){
       ok(m.getName().equals(modern?"addToggleRow":"addItemRow"),m);
       int arg=body.getRegisterCount()-1;
       ok(((FiveRegisterInstruction)ins).getRegisterC()==arg,m);
       var list=new ArrayList<>(pc.tailMap(pos.getKey()).values());
       var invoke=(FiveRegisterInstruction)list.get(3);
       ok(ref(invoke).contains("->addPickerRow(")&&invoke.getRegisterC()==arg-1&&invoke.getRegisterD()==arg&&invoke.getRegisterE()==0,m);
       picker++;
     }
     if(owner.equals(K+"LineVersion;")&&r.contains("FcmDispatchCompat;->load")){
      ok(r.contains(modern?"->load33(":"->load("),r);fcm++;
     }
     if(owner.equals(K+"FcmDispatchCompat;")&&m.getName().equals("load33"))ok(!r.contains("->apply(")&&!r.contains("->dispatch("),r);
     if(owner.equals(K+"hooks/FcmFixHook;")&&r.contains("FcmDispatchCompat;->nativeDelivery:Z")){
       int at=pos.getKey()+ins.getCodeUnits();var jump=pc.get(at);
       ok(jump.getOpcode()==Opcode.IF_NEZ&&ref(pc.get(at+((OffsetInstruction)jump).getCodeOffset())).contains("->firebaseReceiverEnvelopeClass:"),m);
       guard++;
     }
     if(owner.equals(K+"VerifiedTable33;")&&ins.getOpcode().name().startsWith("IPUT"))table++;
    }
   }
  }
  if(all){
    ok(picker==2&&fcm==1&&guard==1&&register==10&&table==(modern?550:0),List.of(picker,fcm,guard,register,table));
    ok(out.containsKey(K+"hooks/DisableIncomingCallInCallHook;")==modern,"native call");
  }
  System.out.println(dst+" classes="+out.size()+" references="+checked+" registration="+register+" picker="+picker+" new-table="+table);
 }
 public static void main(String[] args)throws Exception{
  var current=new File(args[1]);var p=Path.of(args[2]);
  check(new File(args[0]),p.resolve("32.apk").toFile(),true,false);
  check(current,p.resolve("33.apk").toFile(),true,true);
  for(var f:p.toFile().listFiles())if(f.getName().endsWith(".apk")&&!f.getName().matches("3[23].apk"))check(current,f,false,true);
 }
}

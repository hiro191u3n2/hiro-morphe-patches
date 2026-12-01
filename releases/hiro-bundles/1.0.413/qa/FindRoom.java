import java.nio.*;import java.util.*;import java.io.*;import java.util.zip.*;import com.android.tools.smali.dexlib2.dexbacked.*;import com.android.tools.smali.dexlib2.iface.*;import com.android.tools.smali.dexlib2.iface.instruction.*;import com.android.tools.smali.dexlib2.iface.reference.*;
public class FindRoom {
 static List<String> refs(Method m) {
  List<String> out=new ArrayList<>(); if(m.getImplementation()!=null)for(Instruction i:m.getImplementation().getInstructions())if(i instanceof ReferenceInstruction)out.add(((ReferenceInstruction)i).getReference().toString());return out;
 }
 static String one(Collection<String> list){Set<String>s=new HashSet<>(list);if(s.size()!=1)throw new IllegalStateException(s.toString());return s.iterator().next();}
 static String pick(List<String> refs,String regex){return one(refs.stream().filter(x->x.matches(regex)).toList());}
 static String type(String s){return s.split(";->")[0].substring(1).replace('/','.');}
 static String name(String s){return s.split(";->")[1].split("[:(]")[0];}
 static List<Method> methods(ClassDef c){List<Method> a=new ArrayList<>();c.getMethods().forEach(a::add);return a;}
 public static void main(String[] args)throws Exception {
 for(String n:args){Map<String,ClassDef> all=new HashMap<>();try(ZipFile z=new ZipFile("tc/"+n+".apk")){
  for(var e:Collections.list(z.entries()))if(e.getName().matches("classes[0-9]*[.]dex")){var d=new DexBackedDexFile(null,ByteBuffer.wrap(z.getInputStream(e).readAllBytes()));for(var c:d.getClasses())all.put(c.getType(),c);}
  List<String> row=new ArrayList<>(),mic=new ArrayList<>(),send=new ArrayList<>(),render=new ArrayList<>(),calendar=new ArrayList<>();
  Set<String> candidates=new HashSet<>(); for(var c:all.values())for(var m:c.getMethods())if(m.getName().equals("toString") && refs(m).contains("RecordAudio(isSelected="))candidates.add(c.getType().substring(0,c.getType().lastIndexOf('/')+1));
  for(var c:all.values()){
   if("Landroid/widget/FrameLayout;".equals(c.getSuperclass()) && methods(c).stream().anyMatch(m->m.getName().equals("setOnCheckedChange")) && methods(c).stream().anyMatch(m->m.getName().equals("getChecked")) && methods(c).stream().anyMatch(m->m.getName().equals("<init>") && refs(m).stream().anyMatch(v->v.contains("ComposeView;->setContent"))))row.add(c.getType());
   if(candidates.stream().anyMatch(c.getType()::startsWith))for(var m:c.getMethods()){
    var r=refs(m);if(r.contains("RecordAudio(isSelected="))mic.add(c.getType());if(r.contains("SendMessage(isEnabled="))send.add(c.getType());
    if(r.contains("Landroid/view/View;->setContentDescription(Ljava/lang/CharSequence;)V")&&r.contains("Landroid/widget/ImageView;->setImageResource(I)V")&&m.getParameterTypes().size()==1)render.add(m.toString());
   }
   boolean ctrl=false;for(var f:c.getFields())if(f.getType().endsWith("/ChatHistoryHeader;")){ctrl=true;break;}
   if(ctrl)for(var m:c.getMethods()){
    var p=m.getParameterTypes();if(p.size()!=4||!p.get(2).toString().equals("I")||!p.get(3).toString().equals("I"))continue;
    var action=all.get(p.get(1).toString());if(action!=null)for(var f:action.getFields())if(f.getName().equals("CALENDAR_BUTTON"))calendar.add(m.toString());
   }
  }
  String renderer=one(render);Method rm=methods(all.get(renderer.split("->")[0])).stream().filter(m->m.toString().equals(renderer)).findFirst().get();
  String imageField=pick(refs(rm),renderer.split("->")[0]+"->[^:]+:Landroid/widget/ImageView;");
  String cal=one(calendar);Method cm=methods(all.get(cal.split("->")[0])).stream().filter(m->m.toString().equals(cal)).findFirst().get();String slot=cm.getParameterTypes().get(0).toString();
  String getter=pick(refs(cm),"L[^;]+;->[^ (]+\\("+slot+"\\)Ljp/naver/line/android/common/view/header/HeaderButton;");
  String helper=pick(refs(cm),"L[^;]+;->[^:]+:"+getter.split("->")[0]);
  // Verify assignment of the send/record view is separated by the shared binder and state type.
  var base=all.get(rm.getParameterTypes().get(0).toString());for(String state:List.of(one(mic),one(send)))if(!all.get(state).getInterfaces().contains(base.getType())&&!base.getType().equals(all.get(state).getSuperclass()))throw new AssertionError(state);
  System.out.println(String.join("\t",n,row.isEmpty()?"-":one(row),cal,helper,getter,renderer,imageField,one(mic),one(send)));System.out.flush();
 }}
 }
}

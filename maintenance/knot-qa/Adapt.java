import java.util.*;
import java.nio.file.*;
import jdk.internal.org.objectweb.asm.*;
import jdk.internal.org.objectweb.asm.tree.*;
public class Adapt implements Opcodes {
 static final String bridge="app/hiro/knot/patches/Knot340";
 static MethodInsnNode call(String name,String desc){return new MethodInsnNode(INVOKESTATIC,bridge,name,desc,false);}
 public static void main(String[] args)throws Exception{
  int total=0;
  for(String arg:args){
   ClassNode c=new ClassNode();
   new ClassReader(Files.readAllBytes(Path.of(arg))).accept(c,0);
   boolean has=false;
   int added=0,checked=0;
   for(MethodNode m:c.methods){
    for(var i:m.instructions.toArray()){
     if(i instanceof MethodInsnNode mth && mth.name.equals("apply")&&mth.owner.endsWith("/RecallInjection")){
       mth.owner=bridge;
     }
     if(c.name.endsWith("ColdStartPatch") && i instanceof LdcInsnNode constant && "mapping/Mappings".equals(constant.cst)){
       InsnList adjust=new InsnList();
       adjust.add(new VarInsnNode(ALOAD,0));
       adjust.add(call("nativeBetaMapping","(Lapp/morphe/patcher/patch/BytecodePatchContext;)V"));
       m.instructions.insertBefore(i,adjust);
     }
     if(i instanceof FieldInsnNode f && f.getOpcode()==GETSTATIC && f.name.equals("MOBILE") && f.owner.endsWith("/FormFactor")){
      m.instructions.insertBefore(i,call("targets","(Ljava/util/List;)Ljava/util/List;"));
      added++;has=true;
     }
     if(i instanceof MethodInsnNode d && d.name.equals("equals")&&d.owner.equals("java/lang/String")){
       boolean v=false,meta=false;
       var n=i.getPrevious();
       for(int j=0;n!=null&&j<5;j++,n=n.getPrevious()){
        if(n instanceof LdcInsnNode k && "3.3.1".equals(k.cst))v=true;
        if(n instanceof MethodInsnNode k && "getVersionName".equals(k.name))meta=true;
        if(n instanceof JumpInsnNode)break;
       }
       if(v&&(meta||c.name.endsWith("BadgeSupport")||c.name.endsWith("RecallPatch"))){
        m.instructions.set(i,call("matches","(Ljava/lang/String;Ljava/lang/Object;)Z"));
        checked++;has=true;
       }
     }
    }
   }
   if(has||c.name.endsWith("Patch")||c.name.endsWith("BadgeSupport"))
    System.out.println("VERSION "+c.name+" declared="+added+" checked="+checked);
   if(!has)continue;
   total+=added;
   ClassWriter w=new ClassWriter(0);
   c.accept(w);
   Path out=Path.of("migrated",c.name+".class");Files.createDirectories(out.getParent());Files.write(out,w.toByteArray());
  }
  if(total!=20)throw new AssertionError(total);
 }
}

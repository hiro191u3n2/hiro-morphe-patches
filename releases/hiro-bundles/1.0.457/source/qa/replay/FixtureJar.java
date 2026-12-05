import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
class FixtureJar implements Opcodes {
 public static void main(String[] args)throws Exception{
  try (var in=new ZipFile(args[0]);var out=new ZipOutputStream(Files.newOutputStream(Path.of(args[1])))){
   for (String name : List.of("b6/l0", "j7/d", "v8/w", "a/a")){
    var reader=new ClassReader(in.getInputStream(in.getEntry(name+".class")));
    var writer=new ClassWriter(0);
    reader.accept(new ClassVisitor(ASM9,writer){
     public MethodVisitor visitMethod(int access,String method,String desc,String sig,String[] ex){
      MethodVisitor m=super.visitMethod(access,method,desc,sig,ex);
      // Inject only when the history fault test explicitly requests a simulated Room result.
      if (name.equals("a/a") && method.equals("H") && desc.equals("(Li5/v;ZZLg8/c;Lw7/c;)Ljava/lang/Object;")) {
       return new MethodVisitor(ASM9,m) {
        @Override public void visitCode() {
         super.visitCode();
         Label stock=new Label();
         super.visitFieldInsn(GETSTATIC,"HistoryReplay","mode","I");
         super.visitJumpInsn(IFEQ,stock);
         super.visitVarInsn(ALOAD,3);
         super.visitMethodInsn(INVOKESTATIC,"SmsInvariantReplay","recordHistory","(Ljava/lang/Object;)V",false);
         super.visitVarInsn(ALOAD,4);
         super.visitMethodInsn(INVOKESTATIC,"HistoryReplay","room","(Ljava/lang/Object;)Ljava/lang/Object;",false);
         super.visitInsn(ARETURN);
         super.visitLabel(stock);
        }
       };
      }
      if (name.equals("b6/l0")&&method.equals("z")&&desc.equals("(Lb6/d0;)V")){
       m.visitCode();m.visitVarInsn(ALOAD,1);m.visitMethodInsn(INVOKESTATIC,"QueueReplay","capture","(Ljava/lang/Object;)V",false);m.visitInsn(RETURN);m.visitMaxs(1,2);m.visitEnd();return null;
      }
      if (name.equals("j7/d")&&method.equals("c")&&desc.endsWith("Ly7/c;)Ljava/lang/Object;")){
       m.visitCode();m.visitFieldInsn(GETSTATIC,"QueueReplay","ignoreOrigin","Z");m.visitMethodInsn(INVOKESTATIC,"java/lang/Boolean","valueOf","(Z)Ljava/lang/Boolean;",false);m.visitInsn(ARETURN);m.visitMaxs(1,6);m.visitEnd();return null;
      }
      if (name.equals("v8/w")&&method.equals("j")&&desc.equals("(JLw7/c;)Ljava/lang/Object;")){
       m.visitCode();m.visitInsn(ACONST_NULL);m.visitInsn(ARETURN);m.visitMaxs(1,3);m.visitEnd();return null;
      }
      return m;
     }
    },0);
    out.putNextEntry(new ZipEntry(name+".class"));out.write(writer.toByteArray());out.closeEntry();
   }
  }
 }
}

import jdk.internal.org.objectweb.asm.*;
import java.nio.file.*;
import java.util.zip.ZipFile;
public final class LinkCodec {
    public static void main(String[] args)throws Exception{
        String file="app/hiro/knot/patches/ReadTimePatch.class";
        try(ZipFile zip=new ZipFile("old.mpp")){
            ClassReader r=new ClassReader(zip.getInputStream(zip.getEntry(file)));
            ClassWriter w=new ClassWriter(r,ClassWriter.COMPUTE_MAXS);
            int[] calls={0};
            String descriptor="(Lapp/morphe/patcher/patch/BytecodePatchContext;)";
            r.accept(new ClassVisitor(Opcodes.ASM8,w){
                public MethodVisitor visitMethod(int a,String n,String d,String sig,String[] thrown){
                    MethodVisitor out=super.visitMethod(a,n,d,sig,thrown);
                    if(!n.equals("lambda$static$1")||!d.equals(descriptor+"Lkotlin/Unit;")||(a&Opcodes.ACC_STATIC)==0)return out;
                    return new MethodVisitor(Opcodes.ASM8,out){
                        @Override public void visitCode(){
                            super.visitCode();
                            super.visitVarInsn(Opcodes.ALOAD,0);
                            super.visitMethodInsn(Opcodes.INVOKESTATIC,"app/hiro/knot/patches/ReceiptCodec","apply",descriptor+"V",false);
                            calls[0]++;
                        }
                    };
                }
            },0);
            if(calls[0]!=1)throw new IllegalStateException("Missing ReadTimePatch entry");
            Files.write(Path.of("out",file),w.toByteArray());
        }
    }
}

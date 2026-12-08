import com.android.tools.r8.org.objectweb.asm.*;
import java.nio.file.*;

/** Keep the released multi-app provider and change its compatibility return value. */
public final class HideLegacy {
    public static void main(String[] args) throws Exception {
        ClassReader reader = new ClassReader(Files.readAllBytes(Path.of(args[0])));
        ClassWriter writer = new ClassWriter(0);
        int[] patched = {0};
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                    String signature, String[] exceptions) {
                MethodVisitor original = super.visitMethod(access, name, descriptor, signature, exceptions);
                if (!name.equals("compatible") || !descriptor.equals("()Ljava/util/Set;")) return original;
                return new MethodVisitor(Opcodes.ASM9, original) {
                    public void visitInsn(int opcode) {
                        if (opcode == Opcodes.ARETURN) {
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, "app/hiro/x1248/LegacySelection",
                                    "withoutX", "(Ljava/util/Set;)Ljava/util/Set;", false);
                            patched[0]++;
                        }
                        super.visitInsn(opcode);
                    }
                };
            }
        }, 0);
        if (patched[0] != 1) throw new IllegalStateException("Expected one compatibility return");
        Files.write(Path.of(args[1]), writer.toByteArray());
    }
}

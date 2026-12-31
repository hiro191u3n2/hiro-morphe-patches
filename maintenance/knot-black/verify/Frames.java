import org.objectweb.asm.*;
import java.util.jar.*;
import java.nio.file.*;
public final class Frames {
 public static void main(String[] a)throws Exception {
    try(var j=new JarInputStream(Files.newInputStream(Path.of(a[0])));var z=new JarOutputStream(Files.newOutputStream(Path.of(a[1])))){
      for(JarEntry e;(e=j.getNextJarEntry())!=null;){
        if(!e.getName().endsWith(".class"))continue;
        ClassReader r=new ClassReader(j.readAllBytes());
        ClassWriter w=new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        r.accept(w,ClassReader.SKIP_FRAMES);
        z.putNextEntry(new JarEntry(e.getName()));
        z.write(w.toByteArray()); z.closeEntry();
      }
    }
 }
}

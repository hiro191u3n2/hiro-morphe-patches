import java.net.URI;
import java.nio.file.*;
import java.util.jar.*;
class MakeJavaBase {
    public static void main(String[] args) throws Exception {
        var base=FileSystems.getFileSystem(URI.create("jrt:/")).getPath("/modules/java.base");
        try(var output=new JarOutputStream(Files.newOutputStream(Path.of(args[0])));var entries=Files.walk(base)){
            for(var file:entries.sorted().filter(p->p.toString().endsWith(".class") && !p.toString().endsWith("module-info.class")).toList()){
                output.putNextEntry(new JarEntry(base.relativize(file).toString()));
                Files.copy(file,output); output.closeEntry();
            }
        }
    }
}

import app.morphe.patcher.patch.*;
import java.io.File;
import java.nio.file.*;
import java.util.Set;
public class CheckDefault {
 public static void main(String[] args)throws Exception{
   String name=Files.readString(Path.of("name")).strip();
   int n=0;
   for(Patch p:PatchKt.loadPatchesFromJar(Set.of(new File(args[0]))))if(name.equals(p.getName())){
     if(!p.getDefault()||p.getCompatibility().size()!=1||p.getDependencies().size()!=0)throw new AssertionError("Default or dependencies");
     Compatibility c=p.getCompatibility().get(0);
     if(!"app.zipper.knot".equals(c.getPackageName())||c.getTargets().size()!=1||!"3.4.0-beta4".equals(c.getTargets().get(0).getVersion()))
       throw new AssertionError("Compatibility");
     n++;
   }
   if(n!=1)throw new AssertionError(n);
   System.out.println("PureBlack patch selected by default, single-compatible package app.zipper.knot 3.4.0-beta4, no dependencies.");
 }
}

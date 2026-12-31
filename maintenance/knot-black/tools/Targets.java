import app.morphe.patcher.patch.*;
import java.util.*;
import java.io.File;
public class Targets {
 public static void main(String[] a)throws Exception{
   var rows = new TreeSet<String>();
   for(Patch p:PatchKt.loadPatchesFromJar(Set.of(new File(a[0])))){
    if(p.getName()==null||p.getCompatibility()==null)continue;
    for(Compatibility c:p.getCompatibility())if("app.zipper.knot".equals(c.getPackageName())){
     List<String> names=new ArrayList<>();
     for(AppTarget t:c.getTargets())names.add(t.getVersion());
     if(new HashSet<>(names).size()!=names.size())throw new AssertionError(names);
     rows.add(p.getName()+"\t"+p.getDefault()+"\t"+String.join(",",names));
    }
   }
   if(rows.size()!=24&&rows.size()!=23)throw new AssertionError(rows.size());
   rows.forEach(System.out::println);
 }
}

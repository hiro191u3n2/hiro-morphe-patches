import app.morphe.patcher.patch.PatchKt;
import java.io.File;
import java.util.Set;
class TargetSdkMetadata {
 public static void main(String[] args) {
  for (var p : PatchKt.loadPatchesFromJar(Set.of(new File(args[0])))) {
   if (p.getCompatibility() == null) continue;
   for (var c : p.getCompatibility()) {
    if (!"com.twitter.android".equals(c.getPackageName())) continue;
    for (var t : c.getTargets()) {
     if ("12.50.0-prod.01".equals(t.getVersion())) System.out.println(p.getName()+"\t"+t.getMinSdk());
    }
   }
  }
 }
}

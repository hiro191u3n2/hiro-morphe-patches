import app.morphe.patcher.patch.Compatibility;
import app.morphe.patcher.patch.Patch;
import app.morphe.patcher.patch.PatchKt;
import java.io.File;
import java.util.Set;
import java.util.TreeSet;

/** Print the patch names and original packages Manager can select from the supplied MPP. */
public class BundleCatalog {
    public static void main(String[] args) {
        TreeSet<String> rows = new TreeSet<>();
        int recall=0;
        for (Patch patch : PatchKt.loadPatchesFromJar(Set.of(new File(args[0])))) {
            if (patch.getName() == null) continue;
            if ("送信取消の赤色表示と自分の取消メッセージの非表示".equals(patch.getName())) {
                if (++recall!=1 || !patch.getDefault() || patch.getDependencies().size()!=1 || patch.getCompatibility().size()!=1)
                    throw new IllegalStateException("Unexpected Knot recall patch configuration");
                Compatibility app=patch.getCompatibility().get(0);
                if (!"app.zipper.knot".equals(app.getPackageName()) ||
                    !app.getTargets().stream().map(it->it.getVersion()).toList().equals(java.util.List.of("3.3.0","3.2.0")))
                    throw new IllegalStateException("Unexpected Knot recall patch targets");
            }
            boolean listed = false;
            if (patch.getCompatibility() != null) {
                for (Compatibility app : patch.getCompatibility()) {
                    rows.add(app.getPackageName() + "\t" + (app.getName() == null ? "" : app.getName()) + "\t" + patch.getName());
                    listed = true;
                }
            }
            if (!listed) rows.add("*\t\t" + patch.getName());
        }
        if (rows.isEmpty() || recall!=1) throw new IllegalArgumentException("Missing recall provider");
        rows.forEach(System.out::println);
    }
}

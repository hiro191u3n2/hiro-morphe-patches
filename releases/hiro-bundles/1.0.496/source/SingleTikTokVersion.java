import app.morphe.patcher.patch.AppTarget;
import app.morphe.patcher.patch.Compatibility;
import app.morphe.patcher.patch.Patch;
import app.morphe.patcher.patch.PatchKt;
import java.io.File;
import java.util.*;

/** Reject mixed generations even when an obsolete selection has no version in its name. */
public final class SingleTikTokVersion {
    public static void main(String[] args) {
        String pkg = "com.zhiliaoapp.musically";
        Set<String> versions = new TreeSet<>(), names = new TreeSet<>();
        int defaults = 0;
        for (Patch patch : PatchKt.loadPatchesFromJar(Set.of(new File(args[0])))) {
            if (patch.getName() == null || patch.getCompatibility() == null) continue;
            for (Compatibility app : patch.getCompatibility()) {
                if (!pkg.equals(app.getPackageName())) continue;
                if (app.getTargets() == null || app.getTargets().size() != 1)
                    throw new IllegalStateException("Expected one specific TikTok target for " + patch.getName());
                AppTarget target = app.getTargets().get(0);
                if (target.getVersion() == null || !names.add(patch.getName()))
                    throw new IllegalStateException("Unversioned or duplicate TikTok patch " + patch.getName());
                versions.add(target.getVersion());
                if (patch.getDefault()) defaults++;
            }
        }
        if (versions.size() > 1) throw new IllegalStateException("Mixed TikTok releases " + versions);
        if (args.length > 1 && (!versions.equals(Set.of(args[1])) || names.size()!=Integer.parseInt(args[2])
            || defaults!=Integer.parseInt(args[3]) || names.stream().anyMatch(n -> !n.endsWith("（TikTok " + args[1] + "）"))))
            throw new IllegalStateException("Wrong TikTok selections " + versions + ", " + names.size() + ", defaults " + defaults);
        System.out.println("TikTok " + versions + ", choices " + names.size() + ", defaults " + defaults);
    }
}

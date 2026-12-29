import app.morphe.patcher.patch.ApkArchitecture;
import app.morphe.patcher.patch.Compatibility;
import app.morphe.patcher.patch.InstallerType;
import app.morphe.patcher.patch.Patch;
import app.morphe.patcher.patch.PatchAvailability;
import app.morphe.patcher.patch.PatchKt;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;

/** Print selectable names and optionally require new selections to default to ON. */
public class BundleCatalog {
    // Mirror Manager's PatchInfo.defaultSelected for each supported install target.
    private static boolean selectedByDefault(Patch patch) {
        var resolver = patch.getAvailability();
        if (resolver == null) return patch.getDefault();
        for (var installer : InstallerType.values()) {
            for (var architecture : ApkArchitecture.values()) {
                if (resolver.resolve(installer, architecture) == PatchAvailability.DISABLED) return false;
            }
        }
        return true; // Unavailable targets have no user-facing selection.
    }

    private static void addRow(Set<String> rows, Set<String> previous, Patch patch, String pkg, String label) {
        String key = pkg + "\t" + patch.getName();
        if (previous != null && !previous.contains(key) && !selectedByDefault(patch)) {
            throw new IllegalStateException("New patch must be selected by default: " + key);
        }
        rows.add(pkg + "\t" + label + "\t" + patch.getName());
    }

    public static void main(String[] args) throws IOException {
        // With just the MPP argument the ordinary catalog export is unchanged.
        Set<String> previous = args.length > 1 ? Set.copyOf(Files.readAllLines(Path.of(args[1]))) : null;
        TreeSet<String> rows = new TreeSet<>();
        for (Patch patch : PatchKt.loadPatchesFromJar(Set.of(new File(args[0])))) {
            if (patch.getName() == null) continue;
            boolean listed = false;
            if (patch.getCompatibility() != null) {
                for (Compatibility app : patch.getCompatibility()) {
                    addRow(rows, previous, patch, app.getPackageName(), app.getName() == null ? "" : app.getName());
                    listed = true;
                }
            }
            if (!listed) addRow(rows, previous, patch, "*", "");
        }
        if (rows.isEmpty()) throw new IllegalArgumentException("Empty patch bundle");
        rows.forEach(System.out::println);
    }
}

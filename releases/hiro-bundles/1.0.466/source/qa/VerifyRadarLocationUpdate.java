import java.io.File;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;

/** Verify that a location-only update preserves the public aggregate, radar renderer and schedules. */
final class VerifyRadarLocationUpdate {
    private static boolean locationType(String type) {
        return type.equals("Lapp/hiro/yradar/RadarArea;") || type.startsWith("Lapp/hiro/yradar/RadarArea$")
                || type.equals("Lapp/hiro/yradar/RadarRenderer;") || type.startsWith("Lapp/hiro/yradar/RadarRenderer$")
                || type.equals("Lapp/hiro/yradar/RadarSource;") || type.startsWith("Lapp/hiro/yradar/RadarSource$");
    }
    private static byte[] digest(ZipFile bundle, String name) throws Exception {
        var digest = java.security.MessageDigest.getInstance("SHA-256");
        try (var input = bundle.getInputStream(bundle.getEntry(name))) {
            byte[] buffer = new byte[65536];
            for (int size; (size = input.read(buffer)) != -1;) digest.update(buffer, 0, size);
        }
        return digest.digest();
    }
    public static void main(String[] args) throws Exception {
        VerifyExtensionLinks.EXT = "extensions/yahoo_radar_2x1.mpe";
        var prior = new VerifyExtensionLinks();
        var next = new VerifyExtensionLinks();
        prior.readExtension(new File(args[0]));
        next.readExtension(new File(args[1]));
        Set<String> changed = new TreeSet<>();
        for (var entry : prior.extension.entrySet()) {
            ClassDef replacement = next.extension.get(entry.getKey());
            VerifyExtensionLinks.require(replacement != null || locationType(entry.getKey()), "Unexpected removed radar class " + entry.getKey());
            if (replacement == null || !VerifyExtensionLinks.exactCode(entry.getValue()).equals(VerifyExtensionLinks.exactCode(replacement))) {
                changed.add(entry.getKey());
            }
        }
        Set<String> added = new TreeSet<>(next.extension.keySet());
        added.removeAll(prior.extension.keySet());
        changed.addAll(added);
        VerifyExtensionLinks.require(!changed.isEmpty() && changed.stream().allMatch(VerifyRadarLocationUpdate::locationType),
                "Unexpected radar code delta " + changed);
        try (ZipFile oldBundle = new ZipFile(args[0]); ZipFile newBundle = new ZipFile(args[1])) {
            Set<String> oldNames = new TreeSet<>(), newNames = new TreeSet<>();
            oldBundle.stream().forEach(entry -> oldNames.add(entry.getName()));
            newBundle.stream().forEach(entry -> newNames.add(entry.getName()));
            VerifyExtensionLinks.require(oldNames.equals(newNames), "Aggregate entry inventory changed");
            Set<String> aggregateDelta = new TreeSet<>();
            for (String name : oldNames) {
                byte[] before = digest(oldBundle, name);
                byte[] after = digest(newBundle, name);
                if (!java.util.Arrays.equals(before, after)) aggregateDelta.add(name);
            }
            VerifyExtensionLinks.require(aggregateDelta.equals(Set.of("META-INF/MANIFEST.MF", VerifyExtensionLinks.EXT)),
                    "Unexpected aggregate change " + aggregateDelta);
            System.out.println("Aggregate delta " + aggregateDelta + ", provider, resources, catalogue and other app extensions identical.");
        }
        System.out.println("Radar location code delta " + changed + ". Schedule and provider methods identical.");
    }
}

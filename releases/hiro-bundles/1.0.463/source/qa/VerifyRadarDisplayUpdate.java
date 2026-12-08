import java.io.File;
import java.util.Set;
import java.util.TreeSet;

/** Compare version-to-version DEX method bodies after normalizing their changed string/type indices. */
final class VerifyRadarDisplayUpdate {
    public static void main(String[] args) throws Exception {
        VerifyExtensionLinks.EXT = "extensions/yahoo_radar_2x1.mpe";
        var prior = new VerifyExtensionLinks();
        var next = new VerifyExtensionLinks();
        prior.readExtension(new File(args[0]));
        next.readExtension(new File(args[1]));
        VerifyExtensionLinks.require(prior.extension.keySet().equals(next.extension.keySet()),
                "Unexpected change to radar extension class inventory");
        Set<String> changed = new TreeSet<>();
        for (var entry : prior.extension.entrySet()) {
            var replacement = next.extension.get(entry.getKey());
            if (!VerifyExtensionLinks.exactCode(entry.getValue()).equals(VerifyExtensionLinks.exactCode(replacement))) {
                changed.add(entry.getKey());
            }
        }
        Set<String> allowed = Set.of("Lapp/hiro/yradar/RadarSource;", "Lapp/hiro/yradar/RadarRenderer;");
        VerifyExtensionLinks.require(changed.equals(allowed), "Unexpected radar code changes: " + changed);
        System.out.println("Radar code delta: " + changed + ". Other class methods identical.");
    }
}

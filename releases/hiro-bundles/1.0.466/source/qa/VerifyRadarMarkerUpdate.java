import java.io.File;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.nio.charset.StandardCharsets;

/** Reject any unrelated code, resource or aggregate changes in the 1.0.466 marker update. */
final class VerifyRadarMarkerUpdate {
    static final String RES = "extensions/yahoo_radar_2x1_res.zip";
    static final String SAMPLE = "res/drawable/hiro_radar_sample.xml";
    static final String METHOD = "Lapp/hiro/yradar/RadarRenderer;->annotate(Landroid/graphics/Bitmap;Ljava/lang/String;)Landroid/graphics/Bitmap;";

    static Map<String, byte[]> resources(ZipFile zip) throws Exception {
        var files = new TreeMap<String, byte[]>();
        try (var in = new ZipInputStream(zip.getInputStream(zip.getEntry(RES)))) {
            for (var e = in.getNextEntry(); e != null; e = in.getNextEntry()) {
                VerifyExtensionLinks.require(files.put(e.getName(), in.readAllBytes()) == null, "Duplicate resource");
            }
        }
        return files;
    }
    public static void main(String[] args) throws Exception {
        VerifyExtensionLinks.EXT = "extensions/yahoo_radar_2x1.mpe";
        var prior = new VerifyExtensionLinks();
        var next = new VerifyExtensionLinks();
        prior.readExtension(new File(args[0]));
        next.readExtension(new File(args[1]));
        VerifyExtensionLinks.require(prior.extension.keySet().equals(next.extension.keySet()), "Changed classes");
        var methods = new TreeSet<String>();
        for (String name : prior.extension.keySet()) {
            var old = VerifyExtensionLinks.exactCode(prior.extension.get(name));
            var now = VerifyExtensionLinks.exactCode(next.extension.get(name));
            VerifyExtensionLinks.require(old.keySet().equals(now.keySet()), "Changed signatures");
            for (String key : old.keySet()) {
                if (!old.get(key).equals(now.get(key))) methods.add(key);
                if (key.equals(METHOD)) {
                    var code = now.get(key);
                    for (int n : new int[]{0xFFE8233B, Float.floatToIntBits(1.25f)}) {
                        VerifyExtensionLinks.require(code.stream().anyMatch(x -> x.endsWith(" lit=" + n)), "Missing marker constant " + n);
                    }
                }
            }
        }
        VerifyExtensionLinks.require(methods.equals(Set.of(METHOD)), "Unexpected method delta " + methods);
        try (var before = new ZipFile(args[0]); var after = new ZipFile(args[1])) {
            var delta = new TreeSet<String>();
            VerifyExtensionLinks.require(before.size() == after.size(), "Changed entry count");
            byte[] lhs = new byte[65536], rhs = new byte[65536];
            for (var e : before.stream().toList()) {
                String key = e.getName();
                try (var a = before.getInputStream(e); var b = after.getInputStream(after.getEntry(key))) {
                    while (true) {
                        int n = a.readNBytes(lhs, 0, lhs.length);
                        int m = b.readNBytes(rhs, 0, rhs.length);
                        if (n != m || !Arrays.equals(lhs, 0, n, rhs, 0, m)) {
                            delta.add(key);
                            break;
                        }
                        if (n == 0) break;
                    }
                }
            }
            VerifyExtensionLinks.require(delta.equals(Set.of("META-INF/MANIFEST.MF", VerifyExtensionLinks.EXT, RES)), "Unexpected MPP delta " + delta);
            var old = resources(before);
            var now = resources(after);
            VerifyExtensionLinks.require(old.keySet().equals(now.keySet()), "Changed resource names");
            var changed = new TreeSet<String>();
            for (String key : old.keySet()) if (!Arrays.equals(old.get(key), now.get(key))) changed.add(key);
            VerifyExtensionLinks.require(changed.equals(Set.of(SAMPLE)), "Unexpected resource delta " + changed);
            String xml = new String(now.get(SAMPLE), StandardCharsets.UTF_8);
            VerifyExtensionLinks.require(xml.contains("#E8233B") && xml.contains("M100,32a5,5") && xml.contains("M100,33.35a3.65,3.65"), "Wrong preview marker");
            System.out.println("Verified " + after.size() + " entries. Only marker code and picker sample changed besides manifest.");
        }
    }
}

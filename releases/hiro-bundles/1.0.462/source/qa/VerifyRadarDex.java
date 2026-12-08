import java.io.File;
import java.util.Set;
import java.util.TreeSet;
import com.android.tools.smali.dexlib2.AccessFlags;

class VerifyRadarDex {
    public static void main(String[] args) throws Exception {
        VerifyExtensionLinks.EXT = "extensions/yahoo_radar_2x1.mpe";
        var check = new VerifyExtensionLinks();
        check.readApk(new File(args[0]));
        check.readApk(new File(args[3]));
        check.readExtension(new File(args[1]));
        var installed = new VerifyExtensionLinks();
        installed.readApk(new File(args[2]));
        Set<String> entrypoints = new TreeSet<>(Set.of("Lapp/hiro/yradar/RadarWidgetProvider;", "Lapp/hiro/yradar/RadarStartupProvider;"));
        for (var type : check.extension.values()) {
            String name = type.getType();
            VerifyExtensionLinks.require(!check.definitions.containsKey(name), "Duplicate existing class " + name);
            check.check(type);
            var actual = installed.definitions.get(name);
            VerifyExtensionLinks.require(actual != null && VerifyExtensionLinks.exactCode(actual).equals(VerifyExtensionLinks.exactCode(type)),
                     "Extension methods changed while installing " + name);
            if (entrypoints.remove(name)) {
                boolean publicConstructor = false;
                for (var method : actual.getDirectMethods()) {
                    if ("<init>".equals(method.getName()) && method.getParameterTypes().isEmpty() && AccessFlags.PUBLIC.isSet(method.getAccessFlags())) publicConstructor = true;
                }
                VerifyExtensionLinks.require(publicConstructor && AccessFlags.PUBLIC.isSet(actual.getAccessFlags()), "Inaccessible manifest entry " + name);
            }
        }
        VerifyExtensionLinks.require(entrypoints.isEmpty(), "Missing manifest component(s) " + entrypoints);
        System.out.println(check.extension.size() + " extension classes round-tripped, " + check.invokes + " method and " + check.fields + " field references verified");
    }
}

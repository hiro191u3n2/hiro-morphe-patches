import app.morphe.patcher.patch.AppTarget;
import app.morphe.patcher.patch.Patch;
import java.util.LinkedHashSet;
import app.morphe.patcher.patch.SupportedAbi;
import java.util.Set;

class VerifyCategory {
    public static void main(String[] args) throws Exception {
        var type = Class.forName("app.hiro.newx.patches.NewXKeepCategoriesPatch");
        var patch = (Patch) type.getField("PATCH").get(null);
        var compatibility = patch.getCompatibility();
        if (!"NewX: タイムラインのカテゴリ設定を再起動後も保持".equals(patch.getName())
                || compatibility.size() != 1 || !"com.twitter.android".equals(compatibility.get(0).getPackageName())) {
            throw new IllegalStateException("Unexpected category patch or target package");
        }
        var versions = new LinkedHashSet<String>();
        for (AppTarget target : compatibility.get(0).getTargets()) {
            if (!versions.add(target.getVersion())) throw new IllegalStateException("Duplicate target");
            int expectedMinSdk = target.getVersion().startsWith("12.46.") ? 28 : 29;
            if (!Integer.valueOf(expectedMinSdk).equals(target.getMinSdk())) {
                throw new IllegalStateException("Incorrect minSdk for " + target.getVersion());
            }
            if (target.getVersion().equals("12.48.1-prod.01") &&
                    !Integer.valueOf(312481001).equals(target.getVersionCodes().get(SupportedAbi.ARM64_V8A))) {
                throw new IllegalStateException("Incorrect 12.48.1 arm64 version code");
            }
        }
        if (!versions.equals(Set.of("12.48.1-prod.01", "12.46.1-prod.01", "12.43.0-prod.01"))) {
            throw new IllegalStateException("Unexpected category targets " + versions);
        }
        System.out.println("Verified patch selection and metadata for com.twitter.android " + versions);
    }
}

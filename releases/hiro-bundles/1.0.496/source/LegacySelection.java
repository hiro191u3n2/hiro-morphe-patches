package app.hiro.x1248;

import java.util.LinkedHashSet;
import java.util.Set;
import kotlin.Pair;

/** Keep shared OneBack helpers in use. Only advertise the generic entry
 * for packages which have no dedicated replacement. The method signature
 * is part of the existing OneBackPatch binary.
 */
public final class LegacySelection {
    private LegacySelection() {}
    public static Set<Pair<String,Set<String>>> withoutX(Set<Pair<String,Set<String>>> input) {
        Set<Pair<String,Set<String>>> result = new LinkedHashSet<>();
        for (Pair<String,Set<String>> entry : input) {
            if (!"com.twitter.android".equals(entry.getFirst())
                    && !"com.zhiliaoapp.musically".equals(entry.getFirst())) result.add(entry);
        }
        return result;
    }
}

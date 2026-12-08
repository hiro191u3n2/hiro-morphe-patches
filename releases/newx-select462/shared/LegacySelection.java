package app.hiro.x1248;

import java.util.LinkedHashSet;
import java.util.Set;
import kotlin.Pair;

/** Removes only X from the multi-application legacy selection. */
public final class LegacySelection {
    private LegacySelection() {}

    public static Set<Pair<String, Set<String>>> withoutX(Set<Pair<String, Set<String>>> original) {
        Set<Pair<String, Set<String>>> result = new LinkedHashSet<>();
        for (Pair<String, Set<String>> entry : original) {
            if (!"com.twitter.android".equals(entry.getFirst())) result.add(entry);
        }
        return result;
    }
}

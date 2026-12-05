package app.hiro.copysms;

import java.util.Collections;
import java.util.List;
import java.util.regex.PatternSyntaxException;
import n.f3;

/** Keep collecting settings when the app cannot combine a saved set of expressions. */
public final class RuleSettings {
    private RuleSettings() {}

    private static volatile f3 pausedEngine;

    private static synchronized f3 pause() {
        if (pausedEngine == null) {
            pausedEngine = new f3(Collections.emptyList(),
                    Collections.singletonList("(?s).+"), Collections.emptyList());
        }
        return pausedEngine;
    }

    public static f3 compile(List<?> sensitive, List<?> ignored, List<?> cleanup) {
        try {
            return new f3(sensitive, ignored, cleanup);
        } catch (PatternSyntaxException invalidRules) {
            android.util.Log.w("OtpHelper", "Code detection paused until phrase settings are corrected.");
            return pause();
        }
    }

    public static boolean enabled(boolean selected, f3 engine) {
        return selected && engine != pausedEngine;
    }
}

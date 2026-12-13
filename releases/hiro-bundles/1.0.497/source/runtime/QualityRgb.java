package app.hiro.mxplay;

import android.content.SharedPreferences;
import android.os.Build;
import android.preference.Preference;

/** Change only the absent color-format default. No writes or mid-playback surface changes. */
@SuppressWarnings("deprecation")
public final class QualityRgb {
    private static final String KEY = "color_format", LOW = "rgb565", HIGH = "rgbx8888";

    private static boolean applies(String key, String fallback) {
        return Build.VERSION.SDK_INT >= 36 && Build.MODEL != null && Build.MODEL.startsWith("SM-S948")
            && LOW.equals(fallback) && KEY.equals(key);
    }

    public static String read(SharedPreferences prefs, String key, String fallback) {
        return prefs.getString(key, applies(key, fallback) ? HIGH : fallback);
    }

    /** Only the restorePersistedValue=false branch. Never materialize the fallback on disk. */
    public static String initial(Preference pref, String xmlDefault) {
        if (!LOW.equals(xmlDefault) || !applies(pref.getKey(), xmlDefault) || !pref.isPersistent()) return null;
        // Normally absent. Retain a concurrent user choice if the preference appeared since dispatch.
        SharedPreferences prefs = pref.getSharedPreferences();
        return prefs == null ? null : prefs.getString(KEY, HIGH);
    }
}

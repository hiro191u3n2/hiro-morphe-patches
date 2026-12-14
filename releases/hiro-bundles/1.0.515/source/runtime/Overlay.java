package app.hiro.mxplay;

import android.view.View;
import com.mxtech.videoplayer.ActivityScreen;
import java.lang.ref.WeakReference;
import java.util.Locale;

/** S4 is a main-thread UI method. MX stores its actual styled builder as the TextView tag.
 * Remember it weakly so a new view, message, gesture marker or animation misses safely.
 * Neither the playback position nor the final seek is changed. */
public final class Overlay {
    private Overlay() {}
    private static WeakReference<Object> rendered;
    private static WeakReference<Object> gesture;
    private static int second, difference;
    private static Locale locale;

    public static boolean reuse(ActivityScreen screen, int now, int delta, Object marker) {
        Locale current = Locale.getDefault();
        if (rendered != null && second == now && difference == delta && current.equals(locale)
                && (marker == null ? gesture == null : gesture != null && gesture.get() == marker)
                && !screen.m1 && screen.T0 != null && screen.Q0 != null
                && screen.Q0.getVisibility() == View.VISIBLE && screen.Q0.getAnimation() == null) {
            Object tag = rendered.get();
            if (tag != null && screen.T0.getTag() == tag && screen.T0.length() > 0) {
                // Preserve the same cancellation as B1 -> X4. The caller re-arms its own timer.
                screen.b0.removeMessages(4);
                return true;
            }
        }
        rendered = null;
        gesture = marker == null ? null : new WeakReference<>(marker);
        second = now;
        difference = delta;
        locale = current;
        return false;
    }

    /** Invoked immediately after S4 constructs the builder, before the first formatting call. */
    public static void remember(Object builder) {
        rendered = new WeakReference<>(builder);
    }
}

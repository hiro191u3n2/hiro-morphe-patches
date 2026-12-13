package app.hiro.mxplay;

import android.os.Build;
import com.mxtech.videoplayer.ActivityScreen;

/** On layout changes only. The source buffer, native output and user zoom settings are untouched. */
public final class QualityFit {
    private QualityFit() {}
    public static boolean active(ActivityScreen s) {
        return Build.VERSION.SDK_INT >= 36 && Build.MODEL != null && Build.MODEL.startsWith("SM-S948")
                && s != null && s.i0 != null && s.i0.R == 4;
    }

    public static double pixel(double size) {
        // The viewport dimensions are already integral. Rounding a valid fitted
        // dimension cannot exceed the viewport, nor make a crop smaller than it.
        return size >= 1 && size <= 0x00ffffff ? Math.rint(size) : size;
    }

    public static void applied(ActivityScreen s) {
        // J0 only sets o2,p2 on the delayed path. A newer immediate layout must
        // supersede that pending pair, including a return to the current size.
        if (s.o2 > 0 && s.p2 > 0 && active(s) && s.b0 != null) {
            s.b0.removeMessages(5);
            s.o2 = 0;
            s.p2 = 0;
        }
    }
}

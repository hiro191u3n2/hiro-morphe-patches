package app.hiro.mxplay;
import android.os.Build;
import android.os.SystemClock;
import com.mxtech.media.FFPlayer;
import com.mxtech.videoplayer.ActivityScreen;
import com.mxtech.videoplayer.l;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/** All calls originate on the Activity UI thread. No asynchronous work survives a gesture. */
public final class Seek {
    private static final WeakHashMap<ActivityScreen,Seek> deferred = new WeakHashMap<>();
    private final WeakReference<FFPlayer> owner;
    private final int origin, previous;
    private int last;

    private Seek(ActivityScreen s, FFPlayer ff, int pos) {
        owner = new WeakReference<>(ff);
        origin = s.j3;
        previous = s.k3;
        last = pos;
    }

    private static FFPlayer active(ActivityScreen s) {
        l c = s.i0;
        if (Build.VERSION.SDK_INT < 36 || Build.MODEL == null || !Build.MODEL.startsWith("SM-S948")
                || s.j3 < 0 || c == null || c.X < 3 || c.R != 4 || c.J <= 0 || c.U == null
                || !(c.U.e instanceof FFPlayer)) return null;
        return (FFPlayer)c.U.e;
    }

    private static boolean busy(ActivityScreen s, FFPlayer ff, int pos) {
        if (ff == null || pos < 0 || pos >= s.i0.J - 1 || s.k3 < 0 || s.k3 != ff.x) return false;
        long start = s.i0.H0;
        long age = SystemClock.elapsedRealtime() - start;
        return start > 0 && age >= 0 && age < 33;
    }

    // Swipes and held seek keys always have a separate, unmodified final seek.
    public static void preview(ActivityScreen s, int pos) {
        if (!busy(s, active(s), pos)) s.s4(pos);
    }

    // The slider can finish without a separate seek. Retain only the latest requested preview.
    public static void slider(ActivityScreen s, int pos) {
        FFPlayer ff = active(s);
        if (!busy(s, ff, pos)) {
            deferred.remove(s);
            s.s4(pos);
            return;
        }
        Seek state = deferred.get(s);
        if (state == null || state.owner.get() != ff || state.origin != s.j3 || state.previous != s.k3)
            deferred.put(s, new Seek(s, ff, pos));
        else state.last = pos;
    }

    public static boolean finish(ActivityScreen s, boolean commit) {
        Seek state = deferred.remove(s);
        if (!commit && state != null && s.j3 == state.origin && s.k3 == state.previous) {
            FFPlayer ff = active(s);
            if (ff != null && ff == state.owner.get()) s.s4(state.last);
        }
        return s.b3(commit);
    }
}

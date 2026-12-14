package app.hiro.mxplay;
import android.os.Build;
import android.os.SystemClock;
import com.mxtech.media.FFPlayer;
import com.mxtech.videoplayer.ActivityScreen;
import com.mxtech.videoplayer.l;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/** Called on MX's UI thread. No worker, timers or queued Runnables. */
public final class Seek {
    private static final WeakHashMap<ActivityScreen,Seek> targets = new WeakHashMap<>();
    private static final long STALE_MS = 250L;
    private final WeakReference<FFPlayer> owner;
    private final int origin, duration;
    private int previous, last;
    private long stamp;
    private boolean slider, pending;

    private Seek(ActivityScreen s, FFPlayer ff) {
        owner = new WeakReference<>(ff);
        origin = s.j3;
        duration = s.i0.J;
        capture(s);
    }

    private void capture(ActivityScreen s) {
        previous = s.k3;
        stamp = s.i0.H0;
    }

    private static FFPlayer active(ActivityScreen s) {
        l c = s.i0;
        if (Build.VERSION.SDK_INT < 36 || Build.MODEL == null || !Build.MODEL.startsWith("SM-S948")
                || s.j3 < 0 || c == null || c.X < 3 || c.R != 4 || c.J <= 0 || c.U == null
                || !(c.U.e instanceof FFPlayer)) return null;
        return (FFPlayer)c.U.e;
    }

    private boolean matches(ActivityScreen s, FFPlayer ff) {
        return ff != null && owner.get() == ff && origin == s.j3 && duration == s.i0.J
                && previous == s.k3 && stamp == s.i0.H0;
    }

    private void send(ActivityScreen s) {
        pending = false;
        if (last != previous) {
            // Preserve MX's 500 ms threshold for previews only.
            s.s4(last);
            capture(s);
        }
    }

    private static void request(ActivityScreen s, int pos, boolean slider) {
        FFPlayer ff = active(s);
        if (ff == null || pos < 0 || pos >= s.i0.J - 1) {
            clear(s);
            s.s4(pos);
            return;
        }
        Seek state = targets.get(s);
        if (state == null || !state.matches(s, ff)) {
            state = new Seek(s, ff);
            targets.put(s, state);
        }
        state.slider = slider;
        state.last = pos;
        long age = SystemClock.elapsedRealtime() - state.stamp;
        // Coalesce until callback. If it is lost, new input can proceed after the deadline.
        state.pending = pos != s.k3 && s.k3 >= 0 && s.k3 == ff.x
                && state.stamp > 0 && age >= 0 && age < STALE_MS;
        if (!state.pending) state.send(s);
    }

    public static void preview(ActivityScreen s, int pos) { request(s, pos, false); }
    public static void slider(ActivityScreen s, int pos) { request(s, pos, true); }

    // K() runs after MX acknowledges the seek and updates the position and subtitles.
    public static void complete(ActivityScreen s) {
        Seek state = targets.get(s);
        if (state == null) return;
        FFPlayer ff = active(s);
        if (!state.matches(s, ff)) clear(s);
        else if (state.pending && ff.x < 0) state.send(s);
    }

    public static boolean finish(ActivityScreen s, boolean commit) {
        Seek state = targets.remove(s);
        // b3(true) reads current SeekBar progress and uses MX's own fast_seek preference.
        // Only promote a missed slider target. Never repeat an already submitted preview.
        if (!commit && state != null && state.slider && state.last != state.previous
                && state.matches(s, active(s))) commit = true;
        return s.b3(commit);
    }

    public static void clear(ActivityScreen s) { targets.remove(s); }

    public static void touch(Object listener, int action) {
        // ACTION_CANCEL can be delivered directly to the child by its parent.
        if (action == 3 && listener instanceof ActivityScreen) clear((ActivityScreen) listener);
    }
}

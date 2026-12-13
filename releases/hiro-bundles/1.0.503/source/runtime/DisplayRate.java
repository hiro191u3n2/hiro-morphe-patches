package app.hiro.mxplay;

import android.os.Build;
import android.view.Surface;
import com.mxtech.media.FFPlayer;
import java.lang.ref.WeakReference;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

/** Surface hints only at player transitions, with no timer, frame callback or clock changes. */
public final class DisplayRate {
    private static final WeakHashMap<Surface,DisplayRate> votes = new WeakHashMap<>();
    private final WeakReference<FFPlayer> player;
    private final float fps;
    private DisplayRate(FFPlayer p, float rate) {
        player = new WeakReference<>(p);
        fps = rate;
    }

    static float rate(int ns, double speed) {
        if (ns <= 0 || !(speed > 0)) return 0;
        double f = 1_000_000_000d / ns * speed;
        if (!(f >= 1 && f <= 120.001)) return 0;
        return (float)Math.min(120d, f);
    }

    /** Called from m0 before pause, close, end or error. Never query JNI from this path. */
    public static void idle(FFPlayer p) {
        if (!p.r) update(p, false);
    }

    /** Successful start or a new holder binding. The same Java Surface can wrap a new output. */
    public static void sync(FFPlayer p) {
        if (p.r) update(p, true);
        else idle(p);
    }

    /** Prepared, video-size or speed change. Retry unavailable metadata, skip duplicate hints. */
    public static void ready(FFPlayer p) {
        if (p.r) update(p, false);
    }

    private static void update(FFPlayer p, boolean binding) {
        if (Build.VERSION.SDK_INT < 36 || Build.MODEL == null || !Build.MODEL.startsWith("SM-S948")) return;
        Surface out = null;
        float fps = 0;
        try {
            if (p.r && p.p != null) {
                out = p.p.getSurface();
                if (out != null && out.isValid() && p.isPrepared() && p.isOMXVideoDecoderUsed()) {
                    fps = rate(p.frameTime(), p.P);
                }
            }
        } catch (RuntimeException | LinkageError unused) { fps = 0; }

        synchronized (votes) {
            Iterator<Map.Entry<Surface,DisplayRate>> it = votes.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Surface,DisplayRate> entry = it.next();
                Surface old = entry.getKey();
                DisplayRate vote = entry.getValue();
                if (vote.player.get() != p || (old == out && fps > 0)) continue;
                it.remove();
                try {
                    if (old != null && old.isValid())
                        old.setFrameRate(0f, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT);
                } catch (RuntimeException | LinkageError ignored) { }
            }
            if (fps <= 0 || out == null) return;
            DisplayRate current = votes.get(out);
            if (!binding && current != null) {
                // A late callback from a previous player must not take back a shared surface.
                FFPlayer owner = current.player.get();
                if (owner != null && (owner != p || current.fps == fps)) return;
            }
            try {
                // Two-argument API requests seamless changes only. Android chooses actual Hz.
                out.setFrameRate(fps, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE);
                votes.put(out, new DisplayRate(p, fps));
            } catch (RuntimeException | LinkageError ignored) {
                // A failed rebind is retryable even if the previous Java Surface was identical.
                if (binding && current != null) votes.put(out, new DisplayRate(p, 0));
            }
        }
    }
}

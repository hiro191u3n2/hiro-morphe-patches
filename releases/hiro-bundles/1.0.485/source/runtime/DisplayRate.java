package app.hiro.mxplay;
import android.os.Build;
import android.view.Surface;
import com.mxtech.media.FFPlayer;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/** Rate hints on playback transitions only. No frame callbacks or clock changes. */
public final class DisplayRate {
    private static final WeakHashMap<Surface,DisplayRate> votes = new WeakHashMap<>();
    private final WeakReference<FFPlayer> player;
    private DisplayRate(FFPlayer p) {
        player = new WeakReference<>(p);
    }

    static float rate(int ns, double speed) {
        if (ns <= 0 || !(speed > 0)) return 0;
        double f = 1_000_000_000d / ns * speed;
        if (!(f >= 1 && f <= 120.001)) return 0;
        return (float)Math.min(120d, f);
    }

    public static void sync(FFPlayer p) {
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
            java.util.Iterator<java.util.Map.Entry<Surface,DisplayRate>> it = votes.entrySet().iterator();
            while (it.hasNext()) {
                java.util.Map.Entry<Surface,DisplayRate> entry = it.next();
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
            try {
                // Two-argument API requests only a seamless switch. Android chooses the actual Hz.
                out.setFrameRate(fps, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE);
                votes.put(out, new DisplayRate(p));
            } catch (RuntimeException | LinkageError ignored) { }
        }
    }
}

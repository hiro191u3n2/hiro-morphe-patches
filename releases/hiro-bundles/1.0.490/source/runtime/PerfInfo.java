package app.hiro.mxplay;

import android.app.Activity;
import android.os.SystemClock;
import android.view.Display;
import android.view.View;
import android.view.Window;
import com.mxtech.media.FFPlayer;
import com.mxtech.videoplayer.ActivityScreen;
import com.mxtech.videoplayer.l;
import java.util.Locale;
import java.util.WeakHashMap;

/** Optional diagnostics. No polling, frame callbacks, content identifiers or persistent data. */
public final class PerfInfo {
    private static final WeakHashMap<FFPlayer, PerfInfo> stats = new WeakHashMap<>();
    private static final String NONE = "—";
    private static final long IDLE = -1, OVERLAP = -2;
    private int requests, completions;
    private long start = IDLE, elapsed = IDLE;

    private PerfInfo() {}

    public static synchronized void request(FFPlayer player) {
        PerfInfo s = stats.get(player);
        if (s == null) {
            s = new PerfInfo();
            stats.put(player, s);
        }
        s.requests++;
        // Native completion has no request ID. Never pair a burst with its first or last timestamp.
        s.start = s.start == IDLE ? SystemClock.elapsedRealtime() : OVERLAP;
    }

    public static synchronized void complete(FFPlayer player) {
        PerfInfo s = stats.get(player);
        if (s == null) return;
        s.completions++;
        s.elapsed = s.start < 0 ? s.start : SystemClock.elapsedRealtime() - s.start;
        s.start = IDLE;
    }

    private static synchronized void counters(FFPlayer player, String[] out) {
        PerfInfo s = stats.get(player);
        if (s == null) {
            out[4] = "要求 0回 / 完了通知 0回";
            return;
        }
        out[4] = "要求 " + s.requests + "回 / 完了通知 " + s.completions + "回";
        if (s.start != IDLE) out[5] = "処理中";
        else if (s.elapsed == OVERLAP) out[5] = "連続要求のため計測外";
        else if (s.elapsed >= 0) out[5] = s.elapsed + " ms";
    }

    static String rate(double n, String unit) {
        return n > 0 && n <= 1000 ? String.format(Locale.US, "%.3f", n) + unit : NONE;
    }

    private static String display(Object host) {
        if (!(host instanceof Activity)) return NONE;
        Window window = ((Activity) host).getWindow();
        View view = window != null ? window.peekDecorView() : null;
        Display d = view != null ? view.getDisplay() : null;
        return d != null ? rate(d.getRefreshRate(), " Hz") : NONE;
    }

    /** Called once when Properties is built. The same dialog is also used in file lists. */
    public static String[] snapshot(Object host, Object joint) {
        try {
            if (!(host instanceof ActivityScreen)) return null;
            l c = ((ActivityScreen) host).i0;
            if (c == null || c.U == null || c.U != joint || c.U.e == null) return null;
            String mode = c.R == 4 ? "HW+" : c.R == 2 ? "SW" : c.R == 1 ? "HW" : NONE;
            String[] out = {mode, NONE, NONE, display(host), NONE, NONE};
            if (!(c.U.e instanceof FFPlayer)) return out;
            FFPlayer player = (FFPlayer) c.U.e;
            if (!player.isPrepared() || !player.hasVideoTrack()) return null;
            counters(player, out);
            int ns = player.frameTime();
            if (ns > 0) {
                double fps = 1_000_000_000d / ns;
                out[1] = rate(fps, " fps");
                if (ns == 40_000_000) out[1] += "（推定値の場合あり）";
                // Nominal content cadence at playback speed. Never claim an actual display vote or rendered rate.
                out[2] = rate(fps * player.P, " fps");
            }
            return out;
        } catch (RuntimeException | LinkageError ignored) {
            return null;
        }
    }
}

package app.hiro.mxplay;

import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Message;
import android.os.SystemClock;
import android.view.Surface;
import com.mxtech.media.FFPlayer;
import com.mxtech.media.a;
import com.mxtech.media.b;
import com.mxtech.videoplayer.ActivityScreen;
import com.mxtech.videoplayer.l;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Behavioral contracts for the Java helpers. No claim about physical render timing. */
public final class PlaybackTest {
    private static int checks;

    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
        checks++;
    }

    private static FFPlayer player(Surface surface) {
        FFPlayer p = new FFPlayer();
        p.p = () -> surface;
        p.hardware = p.r = p.prepared = true;
        p.period = 41_708_333;
        return p;
    }

    private static void rates() {
        for (double fps : new double[] {1, 12, 15, 24000d/1001, 24, 25, 30000d/1001, 30,
                                        48, 50, 60000d/1001, 60, 90, 120000d/1001, 120}) {
            for (double speed : new double[] {.25, .5, 1, 1.25, 1.5, 2, 4}) {
                double goal = fps * speed;
                float hint = DisplayRate.rate((int)(1e9/fps), speed);
                double expected = goal < 1 || goal > 120 ? 0 : goal;
                check(Math.abs(hint - expected) < .0001 && hint <= 120, "fps " + fps + " x " + speed);
            }
        }
        for (double speed : new double[] {0, -1, Double.NaN, Double.POSITIVE_INFINITY})
            check(DisplayRate.rate(40_000_000, speed) == 0, "bad speed");
        for (int ns : new int[] {0, -1, 1, 8_333_000, Integer.MAX_VALUE})
            check(DisplayRate.rate(ns, 1) == 0, "bad period");
    }

    private static void display() {
        Surface first = new Surface();
        FFPlayer p = player(first);
        p.prepared = false;
        DisplayRate.sync(p);
        p.prepared = true;
        p.hardware = false;
        DisplayRate.sync(p);
        p.hardware = true;
        first.valid = false;
        DisplayRate.sync(p);
        first.valid = true;
        check(first.count == 0, "invalid, unprepared or software video");
        DisplayRate.sync(p);
        check(first.count == 1 && first.compatibility == 1 &&
                Math.abs(first.rate - 24000d/1001) < .0001, "fixed-source vote");
        DisplayRate.sync(p);
        check(first.count == 2, "rebound surface");
        p.P = 2;
        DisplayRate.sync(p);
        check(Math.abs(first.rate - 48000d/1001) < .0001, "speed change");
        p.r = false;
        DisplayRate.sync(p);
        check(first.rate == 0 && first.compatibility == 0, "pause");
        DisplayRate.sync(p);
        check(first.count == 4, "no duplicate clear");
        p.r = true;
        DisplayRate.sync(p);
        Surface next = new Surface();
        p.p = () -> next;
        DisplayRate.sync(p);
        check(first.rate == 0 && next.rate > 0, "move to new surface");
        p.hardware = false;
        DisplayRate.sync(p);
        check(next.rate == 0, "software fallback");
        p.hardware = true;
        DisplayRate.sync(p);
        p.p = null;
        DisplayRate.sync(p);
        check(next.rate == 0, "holder detached");
        p.p = () -> next;
        DisplayRate.sync(p);
        p.p = () -> { throw new IllegalStateException(); };
        DisplayRate.sync(p);
        check(next.rate == 0, "holder failed");
        next.reject = true;
        p.p = () -> next;
        DisplayRate.sync(p);
        next.reject = false;
        DisplayRate.sync(p);
        check(next.rate > 0, "retry on next transition");
        FFPlayer other = player(next);
        other.period = 40_000_000;
        DisplayRate.sync(other);
        p.r = false;
        DisplayRate.sync(p);
        check(next.rate == 25, "previous player cannot clear replacement");
        other.period = 0;
        DisplayRate.sync(other);
        check(next.rate == 0, "unknown period clears hint");
        other.period = 40_000_000;
        DisplayRate.sync(other);
        next.valid = false;
        other.r = false;
        DisplayRate.sync(other);
        check(next.count > 0, "invalidated surface is not modified");
    }

    // Captures calls into MX. The thresholds and final seek inside MX itself are not simulated.
    private static final class Screen extends ActivityScreen {
        final FFPlayer ff = player(new Surface());
        final List<Integer> preview = new ArrayList<>();
        boolean commit;
        int finishes;
        Screen() {
            i0 = new l();
            i0.R = 4;
            i0.J = 100_000;
            i0.X = 3;
            i0.U = new b();
            i0.U.e = ff;
            j3 = 1000;
            k3 = ff.x = 2000;
            i0.H0 = SystemClock.now;
        }
        @Override public void s4(int pos) {
            check(finishes == 0, "no preview after finish");
            preview.add(pos);
        }
        @Override public boolean b3(boolean value) {
            commit = value;
            finishes++;
            return finishes == 1;
        }
    }

    private static void passThrough(Consumer<Screen> mutate, int pos) {
        Screen s = new Screen();
        mutate.accept(s);
        Seek.preview(s, pos);
        Seek.slider(s, pos);
        check(Seek.finish(s, false) && s.preview.equals(List.of(pos, pos)), "seek fallback");
    }

    private static void devices() {
        for (String model : new String[] {null, "", "SM-S938Q", "SM-S948Q"}) {
            Build.VERSION.SDK_INT = "SM-S948Q".equals(model) ? 35 : 37;
            Build.MODEL = model;
            Surface surface = new Surface();
            DisplayRate.sync(player(surface));
            check(surface.count == 0, "unsupported device");
            passThrough(s -> {}, 6000);
        }
        Build.MODEL = "SM-S948Q";
        Build.VERSION.SDK_INT = 37;
    }

    private static void seek() {
        passThrough(s -> s.i0.R = 2, 4000);
        passThrough(s -> s.i0.X = 2, 4000);
        passThrough(s -> s.i0.J = 0, 4000);
        passThrough(s -> s.i0.U = null, 4000);
        passThrough(s -> s.i0.U.e = new a() {}, 4000);
        passThrough(s -> s.i0 = null, 4000);
        passThrough(s -> s.i0.H0 = 0, 4000);
        passThrough(s -> s.i0.H0++, 4000);
        passThrough(s -> s.i0.H0 -= 33, 4000);
        passThrough(s -> s.j3 = -1, 4000);
        passThrough(s -> s.k3 = -1, 4000);
        passThrough(s -> s.ff.x = -1, 4000);
        passThrough(s -> {}, -1);
        passThrough(s -> {}, 99_999);
        passThrough(s -> {}, 100_000);
        Screen swipe = new Screen();
        Seek.preview(swipe, 7000);
        swipe.i0.H0 -= 32;
        Seek.preview(swipe, 3000);
        check(swipe.preview.isEmpty(), "busy through 32ms");
        swipe.i0.H0--;
        Seek.preview(swipe, 3400);
        check(swipe.preview.equals(List.of(3400)), "available at 33ms");
        Screen slider = new Screen();
        for (int i = 0; i < 1000; i++) Seek.slider(slider, 10_000 - i);
        check(slider.preview.isEmpty(), "intermediate slider updates held");
        slider.ff.x = -1;
        check(Seek.finish(slider, false) && !slider.commit &&
                slider.preview.equals(List.of(9001)), "latest position before finish");
        check(!Seek.finish(slider, false) && slider.preview.size() == 1, "single flush and original return");
        Screen committed = new Screen();
        Seek.slider(committed, 5000);
        check(Seek.finish(committed, true) && committed.commit && committed.preview.isEmpty(),
                "MX handles committed seek");
        Screen resumed = new Screen();
        Seek.slider(resumed, 6000);
        resumed.ff.x = -1;
        Seek.slider(resumed, 7500);
        Seek.finish(resumed, false);
        check(resumed.preview.equals(List.of(7500)), "fresh preview supersedes deferred one");
        for (Consumer<Screen> change : List.<Consumer<Screen>>of(
                s -> s.j3++, s -> s.k3++, s -> s.i0.R = 1, s -> s.i0.U.e = new FFPlayer())) {
            Screen stale = new Screen();
            Seek.slider(stale, 5400);
            change.accept(stale);
            check(Seek.finish(stale, false) && stale.preview.isEmpty(), "gesture or player changed");
        }
    }

    private static void open() {
        check(!OpenVideo.eligible(null), "no URI");
        for (String scheme : new String[] {null, "", "file", "content", "smb", "rtsp", "HTTP", "http", "https"}) {
            for (String path : new String[] {null, "", "/movie.mp4", "/movie.mkv", "/list.m3u8",
                    "/manifest.mpd", "/file.MP4", "/movie.avi", "/mp4/stream"}) {
                boolean original = ("http".equals(scheme) || "https".equals(scheme)) &&
                        path != null && path.matches(".*(mp4|mkv|m3u8|mpd).*");
                check(OpenVideo.eligible(new Uri(scheme, path)) == original, "cache eligibility");
            }
        }
        Handler h = new Handler();
        Message start = new Message(1, 0), error = new Message(100, 1), complete = new Message(2, 0);
        OpenVideo.post(h, start);
        OpenVideo.post(h, new Message(3, 0));
        OpenVideo.post(h, error);
        OpenVideo.post(h, complete);
        for (int i = 1; i < 100; i++) OpenVideo.post(h, new Message(3, i));
        Message last = new Message(3, 100);
        check(OpenVideo.post(h, last) && h.waiting.equals(List.of(start, error, complete, last)),
                "only latest pending progress retained, other events ordered");
        Message payload = new Message(3, 50);
        payload.obj = new Object();
        OpenVideo.post(h, payload);
        OpenVideo.post(h, new Message(3, -1));
        OpenVideo.post(h, new Message(3, 101));
        check(h.waiting.size() == 7, "unrecognized input does not trigger coalescing");
        h.accepting = false;
        check(!OpenVideo.post(h, new Message(2, 0)), "send result preserved");
    }

    public static void main(String[] args) {
        rates();
        devices();
        display();
        seek();
        open();
        System.out.println("PASS " + checks + " host checks (DisplayRate, Seek, OpenVideo)");
    }
}

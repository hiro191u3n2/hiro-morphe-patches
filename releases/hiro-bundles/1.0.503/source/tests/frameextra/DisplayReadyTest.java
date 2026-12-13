package app.hiro.mxplay;
import android.os.Build;
import android.view.Surface;
import com.mxtech.media.FFPlayer;

/** Simulates MX transition ordering. Counts successful Android hint calls, not physical frames. */
public final class DisplayReadyTest {
    private static int checks;
    static void expect(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        checks++;
    }
    static FFPlayer playing(Surface surface) {
        FFPlayer p = new FFPlayer();
        p.p = () -> surface;
        p.r = p.prepared = p.hardware = true;
        p.period = 41_708_333;
        return p;
    }
    private static void transitions() {
        Surface surface = new Surface();
        FFPlayer p = playing(surface);
        DisplayRate.idle(p);
        expect(surface.count == 0, "m0 before native start");
        p.prepared = false;
        DisplayRate.sync(p);
        expect(surface.count == 0, "not prepared");
        p.prepared = true;
        p.hardware = false;
        DisplayRate.ready(p);
        expect(surface.count == 0, "OMX not ready");
        p.hardware = true;
        DisplayRate.ready(p);
        expect(surface.count == 1 && Math.abs(surface.rate - 24000d/1001) < .0001, "prepared after start");
        for (int i = 0; i < 100; i++) DisplayRate.ready(p);
        expect(surface.count == 1, "no redundant requests");
        p.period = 33_366_667;
        DisplayRate.ready(p);
        expect(surface.count == 2 && Math.abs(surface.rate - 30000d/1001) < .0001, "metadata changed");
        p.P = 1.5;
        DisplayRate.ready(p);
        expect(surface.count == 3 && Math.abs(surface.rate - 45000d/1001) < .0001, "speed");
        DisplayRate.sync(p);
        expect(surface.count == 4, "rebind same Java surface");
        surface.reject = true;
        DisplayRate.sync(p);
        surface.reject = false;
        DisplayRate.ready(p);
        expect(surface.count == 5, "retry failed rebind");
        p.r = false;
        DisplayRate.idle(p);
        DisplayRate.idle(p);
        DisplayRate.ready(p);
        expect(surface.count == 6 && surface.rate == 0 && surface.compatibility == 0, "no retry after pause");
        p.r = true;
        DisplayRate.idle(p);
        DisplayRate.sync(p);
        expect(surface.count == 7 && surface.rate > 0, "resume");
        Surface other = new Surface();
        p.p = () -> other;
        other.valid = false;
        DisplayRate.sync(p);
        expect(surface.count == 8 && surface.rate == 0 && other.count == 0, "output replaced by pending holder");
        other.valid = true;
        DisplayRate.ready(p);
        expect(other.count == 1, "output ready");
        FFPlayer next = playing(other);
        next.period = 40_000_000;
        DisplayRate.sync(next);
        DisplayRate.ready(p);
        p.r = false;
        DisplayRate.idle(p);
        expect(other.count == 2 && other.rate == 25, "previous player cannot replace or clear new vote");
        next.hardware = false;
        DisplayRate.ready(next);
        expect(other.count == 3 && other.rate == 0, "fallback");
        next.hardware = true;
        next.period = 0;
        DisplayRate.ready(next);
        expect(other.count == 3, "missing metadata");
        next.period = 16_683_333;
        DisplayRate.ready(next);
        expect(other.count == 4 && Math.abs(other.rate - 60000d/1001) < .0001, "59.94");
        next.p = null;
        DisplayRate.sync(next);
        expect(other.count == 5 && other.rate == 0, "holder detached");
    }

    public static void main(String[] args) {
        for (int api : new int[]{36, 37}) {
            Build.VERSION.SDK_INT = api;
            Build.MODEL = "SM-S948Q";
            transitions();
        }
        Surface surface = new Surface();
        FFPlayer p = playing(surface);
        for (String model : new String[]{null, "", "SM-S938Q", "SM-S948Q"}) {
            Build.MODEL = model;
            Build.VERSION.SDK_INT = "SM-S948Q".equals(model) ? 35 : 37;
            DisplayRate.sync(p);
            DisplayRate.ready(p);
            expect(surface.count == 0, "device restriction");
        }
        System.out.println("PASS " + checks + " display lifecycle checks");
    }
}

package app.hiro.mxplay;

/** Synthetic swap clocks and notification counts, without an Android device. */
public final class LoadTest {
    static final long MS = 1_000_000L, S = 1000 * MS;
    static int assertions, draws;
    static void check(boolean pass, String message) {
        assertions++;
        if (!pass) throw new AssertionError(message);
    }
    static final class Trace {
        final QualityLoad q = new QualityLoad();
        long t;
        Trace(double fps) { q.cadence(fps); }
        boolean frame(long idle, long work, long wait, int merged) {
            long start = t + idle, submitted = start + work;
            t = submitted + wait;
            draws++;
            return q.record(start, submitted, t, merged);
        }
        void run(int count, long idle, long work, long wait, int merged) {
            for (int i = 0; i < count; i++)
                check(frame(idle, work, wait, merged), "unexpected direct output");
        }
        void expect(int level) { check(level == q.tier(), "unexpected tier " + q.tier()); }
        void label(String expected) {
            String s = q.stats();
            check(s.contains(expected), expected + " missing in " + s);
        }
    }
    static void rate() {
        for (double fps : new double[]{1, 3, 6, 10, 12, 15, 23.976, 24, 25, 29.97, 30, 48, 50, 59.94, 60, 72, 90, 100, 119.88, 120}) {
            Trace c = new Trace(fps);
            long cadence = Math.round(S / fps);
            c.label("計測中");
            c.run(720, cadence - 5*MS, 3*MS, 2*MS, 0);
            c.expect(0);
            long tenths = Math.round(fps * 10);
            c.label("GPU出力　" + tenths / 10 + "." + tenths % 10 + " fps");
            c.label("間引き推定　0コマ");
            if (fps>=60) c.label("（2.0秒間）");
        }
        Trace c = new Trace(60);
        c.run(110, 28*MS, 6*MS, 6*MS, 0); // Actual swaps 25/s, unrelated to source rate
        c.label("25.0 fps（2.0秒間）");
        c.label("間引き推定　0コマ");
        c.q.cadence(59.94);
        c.run(1, 28*MS, 6*MS, 6*MS, 0);
        c.label("25.0 fps");
        c.q.cadence(24);
        c.run(1, 28*MS, 6*MS, 6*MS, 0);
        c.label("計測中");
        c.run(15, 28*MS, 6*MS, 6*MS, 0);
        c.label("25.0 fps（0.6秒間）");
        c.q.cadence(0);
        c.run(10, S, 2*MS, 0, 300);
        c.label("直前のGPU出力");
        c.label("間引き推定　0コマ");
        c.q.cadence(24);
        c.run(1, 0, 2*MS, 0, 20);
        c.label("計測中");
        c.run(9, 48*MS, 2*MS, 0, 0);
        c.label("計測中");
        c.run(1, 48*MS, 2*MS, 0, 0);
        c.label("20.0 fps（0.5秒間）");
        c.label("間引き推定　0コマ");
        c.q.reset();
        c.label("計測中");
    }
    static void counters() {
        Trace c = new Trace(50);
        c.run(1, 17*MS, 2*MS, MS, 500); // startup callbacks before first swap are excluded
        c.run(20, 17*MS, 2*MS, MS, 2);
        c.run(80, 17*MS, 2*MS, MS, 0);
        c.label("50.0 fps（2.0秒間）");
        c.label("間引き推定　40コマ");
        c.run(19, 17*MS, 2*MS, MS, 0);
        c.label("間引き推定　2コマ");
        c.run(1, 17*MS, 2*MS, MS, -5);
        c.label("間引き推定　0コマ");
        c.run(3000, 17*MS, 2*MS, MS, 1);
        c.label("間引き推定　100コマ");
        c.run(1000, 7*MS, 2*MS, MS, 1);
        c.label("100.0 fps（2.0秒間）");
        c.label("間引き推定　200コマ");
        c.run(1000, 2*MS, 2*MS, MS, 1); // ring bound even with an unrealistic producer
        c.label("200.0 fps（1.3秒間）");
        c.label("間引き推定　255コマ");
        c.run(2, 2*MS, 2*MS, MS, Integer.MAX_VALUE);
        c.label("間引き推定　2147483647コマ");
        c.run(256, 2*MS, 2*MS, MS, 0);
        c.label("間引き推定　0コマ");
        c.expect(0);
        c.t = Long.MAX_VALUE - 100 * MS;
        c.run(105, 17*MS, 2*MS, MS, 0); // nanoTime wrap
        c.label("50.0 fps");
        c.t = 1;
        c.run(1, MS, MS, MS, 0);
        c.label("計測中");
        c.run(70, 17*MS, 2*MS, MS, 0);
        check(c.q.record(c.t, c.t-1, c.t+1, 0), "bad input");
        c.label("計測中");
        check(c.q.record(c.t, c.t+1, c.t, 0), "bad submit");
        check(c.q.record(c.t, c.t+1, c.t+12*S, 0), "suspend during swap");
        c.expect(0);
    }
    static void pressure() {
        Trace hfr = new Trace(120);
        hfr.run(36, MS, 10*MS, MS, 0);
        hfr.expect(1);
        Trace c = new Trace(60);
        c.run(15, MS, 20*MS, 7*MS, 1); c.expect(0);
        c.run(1, MS, 20*MS, 7*MS, 1); c.expect(1); c.label("バランス");
        c.run(18, MS, 20*MS, 7*MS, 1); c.expect(1);
        c.run(1, MS, 20*MS, 7*MS, 1); c.expect(2); c.label("軽量");
        c.run(44, MS, 20*MS, 7*MS, 1); c.expect(2);
        check(!c.frame(MS, 20*MS, 7*MS, 1), "sustained backlog must return direct");
        c = new Trace(30);
        c.run(15, MS, 20*MS, 7*MS, 1); c.expect(0);
        c.run(17, MS, 15*MS, 24*MS, 1); c.expect(1); // late previous draws and extra callbacks
        c = new Trace(30);
        c.run(500, 0, 2*MS, 53*MS, 1); c.expect(2); // no direct from waits alone
        c = new Trace(24);
        c.run(300, MS, 23*MS, 6*MS, 0); c.expect(0);
        c.q.cadence(60);
        c.run(17, MS, 23*MS, 6*MS, 0); c.expect(1);
        c = new Trace(60);
        c.run(200, MS, 15*MS, 2*MS, 0); c.expect(2); // slim headroom without true misses
        c = new Trace(60);
        for(int i=0;i<2;i++) {
            c.run(11, MS, 20*MS, 7*MS, 1);
            c.expect(0);
            c.run(1, S, 20*MS, 7*MS, 1);
        }
        c.q.cadence(0); c.q.cadence(60);
        c.run(13, MS, 20*MS, 7*MS, 1);
        c.expect(0);
        c.q.reset();
        c.run(13, MS, 20*MS, 7*MS, 1);
        c.expect(0);
    }
    static void exclusions() {
        Trace c = new Trace(30);
        c.run(1, 0, 130*MS, MS, 50); // startup
        c.run(300, 0, 2*MS, 80*MS, 0); // VSync alone
        c.run(500, 0, 2*MS, 14*MS, 2); // fast callback bursts
        c.run(100, 45*MS, 50*MS, 3*MS, 3); // room to idle
        c.expect(0);
        for (int i = 0; i < 120; i++) {
            c.run(1, MS, 48*MS, 4*MS, 3);
            c.run(19, 25*MS, 5*MS, 3*MS, 0);
        }
        c.expect(0);
        c.q.cadence(Double.NaN);
        c.q.cadence(-10);
        c.q.cadence(Double.POSITIVE_INFINITY);
        c.q.cadence(240);
        c.run(60, MS, 19*MS, MS, 0);
        c.expect(0);
        c.q.cadence(5);
        c.run(80, 170*MS, 24*MS, 6*MS, 0);
        c.label("5.0 fps");
        c.expect(0);
    }
    static void recovery() {
        Trace c = new Trace(50);
        c.q.floor(5); c.expect(2);
        c.q.reset(); c.expect(2);
        c.run(500, 16*MS, 2*MS, 2*MS, 0); c.expect(2);
        c.q.floor(1);
        c.run(199, 16*MS, 2*MS, 2*MS, 0); c.expect(2);
        c.run(1, 16*MS, 2*MS, 2*MS, 0); c.expect(1);
        c.run(400, 16*MS, 2*MS, 2*MS, 0); c.expect(1);
        c.q.floor(-1);
        c.run(195, 16*MS, 2*MS, 2*MS, 0); c.expect(1);
        c.run(1, 16*MS, 2*MS, 2*MS, 1);
        c.run(170, 16*MS, 2*MS, 2*MS, 0); c.expect(1);
        c.run(30, 16*MS, 2*MS, 2*MS, 0); c.expect(0);
        c.q.floor(1); c.expect(1);
        c.q.floor(0); c.expect(1);
        c.q.reset();
        c.run(80, 16*MS, 2*MS, 2*MS, 0); c.expect(1);
        c.run(1, S, 2*MS, 2*MS, 0);
        c.run(140, 16*MS, 2*MS, 2*MS, 0); c.expect(1);
        c.run(60, 16*MS, 2*MS, 2*MS, 0); c.expect(0);
    }
    static void partialRecovery() {
        Trace t=new Trace(30);
        t.q.floor(1);t.q.floor(0);
        for(int i=0;i<160;i++) {
            long now=(i+1)*33*MS;
            t.q.motionDraw(now,now+MS,now+2*MS, i==68 ? 1 : 0, i==77);
            if(i<=150) t.expect(1);
        }
        t.expect(0);
        t.q.floor(2);t.q.floor(0);
        for(int i=0;i<81;i++) {
            long now=(i+160)*33*MS;
            check(t.q.record(now,now+MS,now+2*MS,0,true),"retry");
            if(i<76) t.expect(2);
        }
        t.expect(1);
    }
    public static void main(String[] args) {
        partialRecovery();
        rate();
        counters();
        pressure();
        exclusions();
        recovery();
        System.out.println("PASS " + assertions + " load checks, " + draws +
            " synthetic swaps, rolling meter, pause/rate, jitter, seek, workload, floor and recovery");
    }
}

package app.hiro.mxplay;

import android.os.Build;
import android.os.SystemClock;
import com.mxtech.media.FFPlayer;
import com.mxtech.media.a;
import com.mxtech.media.b;
import com.mxtech.videoplayer.ActivityScreen;
import com.mxtech.videoplayer.l;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

/** Mirrors s4's 500 ms guard, FFPlayer.x, l.H0 and the b3 release decision. */
public final class SeekTest {
    private static int checks;
    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
        checks++;
    }
    private static final class Screen extends ActivityScreen {
        final FFPlayer player = new FFPlayer();
        final List<Integer> previews = new ArrayList<>(), commits = new ArrayList<>();
        int current, calls;
        Screen() {
            i0 = new l();
            i0.R = 4;
            i0.X = 3;
            i0.J = 100000;
            i0.U = new b();
            i0.U.e = player;
            j3 = current = 1000;
            k3 = -999999;
        }
        void drag(int pos) {
            current = pos;
            Seek.slider(this, pos);
        }
        void swipe(int pos) {
            current = pos;
            Seek.preview(this, pos);
        }
        void complete() {
            player.x = -1;
            Seek.complete(this);
        }
        @Override public void s4(int pos) {
            calls++;
            if (pos >= k3 - 500 && pos <= k3 + 500) return;
            previews.add(pos);
            k3 = player.x = pos;
            if (i0 != null) i0.H0 = SystemClock.now;
        }
        @Override public boolean b3(boolean force) {
            Seek.clear(this);
            if (j3 < 0) return false;
            j3 = -1;
            if (force || (i0 != null && i0.J > 0 && current >= i0.J - 1)) commits.add(current);
            return true;
        }
    }
    private static void pending() {
        Screen s = new Screen();
        s.drag(10000);
        for (int i = 0; i < 1000; i++) s.drag(12000 + i);
        SystemClock.now += 200;
        s.drag(13200);
        check(s.calls == 1, "one preview in flight");
        Seek.complete(s);
        check(s.calls == 1, "ignore early callback");
        s.complete();
        check(s.previews.equals(List.of(10000,13200)), "completion dispatches last while finger stationary");
        Seek.finish(s,false);
        s.complete();
        check(s.commits.isEmpty() && s.calls == 2, "already submitted, no duplicate release");
        Screen held = new Screen();
        held.swipe(10000);
        held.swipe(12000);
        held.swipe(14000);
        held.complete();
        held.swipe(16000);
        held.b3(true);
        held.complete();
        check(held.previews.equals(List.of(10000,14000)) && held.commits.equals(List.of(16000)),
                "swipe and held-key use stock final seek");
        Screen stuck = new Screen();
        stuck.drag(10000);
        SystemClock.now += 249;
        stuck.drag(13000);
        check(stuck.calls == 1, "before deadline");
        SystemClock.now++;
        stuck.drag(14000);
        check(stuck.previews.equals(List.of(10000,14000)), "lost callback escape");
    }
    private static void release() {
        for (boolean waiting : new boolean[] {true,false}) {
            for (int delta : new int[] {-501,-500,-300,-1,0,1,300,500,501,6000}) {
                Screen s = new Screen();
                s.drag(10000);
                if (!waiting) s.complete();
                s.drag(10000 + delta);
                boolean missing = delta != 0 && (waiting || Math.abs(delta) <= 500);
                check(Seek.finish(s,false), "MX finish result");
                check(s.commits.equals(missing ? List.of(s.current) : List.of()), "threshold " + delta);
                check(!Seek.finish(s,false), "second release returned stock false");
                int count = s.calls;
                s.complete();
                check(s.calls == count && s.commits.size() <= 1, "nothing delayed after release");
            }
        }
        Screen already = new Screen();
        already.drag(4000);
        already.drag(6000);
        check(Seek.finish(already,true) && already.commits.equals(List.of(6000)), "single existing commit");
        Screen end = new Screen();
        end.drag(4000);
        end.drag(6000);
        end.drag(99999);
        end.complete();
        check(Seek.finish(end,false) && end.commits.equals(List.of(99999)) &&
                end.previews.equals(List.of(4000,99999)), "stock end handling");
        Screen returned = new Screen();
        returned.drag(4000);
        returned.drag(6000);
        returned.drag(4000);
        returned.complete();
        check(returned.calls == 1 && Seek.finish(returned,false) && returned.commits.isEmpty(), "reversed gesture");
    }
    private static void invalidation() {
        for (Consumer<Screen> mutate : List.<Consumer<Screen>>of(
                s -> s.i0.R = 2, s -> s.i0.X = 2, s -> s.i0.J++, s -> s.j3++, s -> s.k3++,
                s -> s.i0.H0++, s -> s.i0.U.e = new FFPlayer(), s -> s.i0.U.e = new a(){},
                s -> s.i0.U = null, s -> s.i0 = null, Seek::clear, s -> Seek.touch(s,3))) {
            Screen s = new Screen();
            s.drag(4000);
            s.drag(7000);
            mutate.accept(s);
            s.complete();
            check(s.calls == 1 && Seek.finish(s,false) && s.commits.isEmpty(), "no stale preview or commit");
        }
        Screen a = new Screen(), b = new Screen();
        a.drag(1000);
        b.drag(5000);
        a.drag(2000);
        b.drag(9000);
        Seek.touch(a,3);
        Seek.touch(b,1);
        Seek.touch(new Object(),3);
        a.complete();
        b.complete();
        check(a.calls == 1 && b.previews.equals(List.of(5000,9000)), "cancel is per view");
        for (Consumer<Screen> mutate : List.<Consumer<Screen>>of(
                s -> s.i0.R = 2, s -> s.i0.X = 2, s -> s.i0.J = 0, s -> s.j3 = -1,
                s -> s.i0.U = null, s -> s.i0 = null, s -> s.i0.U.e = new a(){},
                s -> Build.MODEL = null, s -> Build.MODEL = "SM-S938Q", s -> Build.VERSION.SDK_INT = 35)) {
            Screen s = new Screen();
            mutate.accept(s);
            s.drag(10000);
            s.drag(11000);
            check(s.calls == 2, "non-HW+ and unsupported conditions pass through");
            Build.MODEL = "SM-S948Q";
            Build.VERSION.SDK_INT = 37;
        }
    }
    private static void stress() {
        Random random = new Random(260013);
        for (int i=0; i<2000; i++) {
            Screen s = new Screen();
            for (int j=0; j<40; j++) {
                SystemClock.now += random.nextInt(16);
                if (random.nextInt(7)==0) s.complete();
                s.drag(random.nextInt(99999));
            }
            if (i%2==0) s.complete();
            Seek.finish(s,false);
            int before=s.calls;
            s.complete();
            check(s.calls == before && s.commits.size() <= 1 &&
                    (s.commits.isEmpty() ? s.k3 : s.commits.get(0)) == s.current,
                    "last requested location survives mixed callbacks");
        }
    }
    public static void main(String[] args) {
        pending();
        release();
        invalidation();
        stress();
        System.out.println("PASS " + checks + " HW+ seek checks, including 80,000 randomized slider moves");
    }
}

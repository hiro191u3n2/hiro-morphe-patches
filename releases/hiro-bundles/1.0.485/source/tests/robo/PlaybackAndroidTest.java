package app.hiro.mxplay;

import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.view.Surface;
import android.view.SurfaceHolder;
import com.mxtech.media.FFPlayer;
import com.mxtech.media.b;
import com.mxtech.videoplayer.ActivityScreen;
import com.mxtech.videoplayer.l;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.shadows.ShadowSurfaceView;
import org.robolectric.shadows.ShadowSystemClock;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Framework-level tests. MX entry points and physical display responses are doubles. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE, sdk={36, 37})
@LooperMode(LooperMode.Mode.PAUSED)
public class PlaybackAndroidTest {
    @Before public void model() {
        ShadowBuild.setModel("SM-S948Q");
        assertTrue(Build.VERSION.SDK_INT == 36 || Build.VERSION.SDK_INT == 37);
    }

    private static class Output extends Surface {
        float rate;
        int mode, calls;
        @Override public boolean isValid() { return true; }
        @Override public void setFrameRate(float fps, int compatibility) {
            rate = fps;
            mode = compatibility;
            calls++;
        }
    }
    private static SurfaceHolder holder(Output output) {
        return new ShadowSurfaceView.FakeSurfaceHolder() {
            @Override public Surface getSurface() { return output; }
        };
    }
    @Test public void hwPlusLifecycle() {
        FFPlayer p = new FFPlayer();
        Output first = new Output(), second = new Output();
        p.p = holder(first);
        p.r = p.prepared = true;
        DisplayRate.sync(p);
        assertEquals(0, first.calls);
        p.hardware = true;
        p.period = 41_708_333;
        DisplayRate.sync(p);
        assertEquals(24000d / 1001, first.rate, .0001);
        assertEquals(Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE, first.mode);
        p.P = 2;
        p.p = holder(second);
        DisplayRate.sync(p);
        assertEquals(0, first.rate, 0);
        assertEquals(Surface.FRAME_RATE_COMPATIBILITY_DEFAULT, first.mode);
        assertEquals(48000d / 1001, second.rate, .0001);
        p.r = false;
        DisplayRate.sync(p);
        assertEquals(0, second.rate, 0);
        ShadowBuild.setModel("SM-S938Q");
        p.r = true;
        DisplayRate.sync(p);
        assertEquals(2, second.calls);
        first.release();
        second.release();
    }

    @Test public void uriEligibility() {
        assertTrue(OpenVideo.eligible(Uri.parse("https://example.invalid/movie%2Emp4")));
        assertTrue(OpenVideo.eligible(Uri.parse("http://example.invalid/a.m3u8?q=1")));
        assertFalse(OpenVideo.eligible(Uri.parse("https://example.invalid/other?src=x.mp4")));
        assertFalse(OpenVideo.eligible(Uri.parse("content://media/path/video.mkv")));
        assertFalse(OpenVideo.eligible(Uri.parse("file:///movie.mp4")));
        assertFalse(OpenVideo.eligible(Uri.parse("http:opaque")));
    }

    @Test public void progressOnlyOnPlayersOwnQueue() {
        Looper loop = Looper.getMainLooper();
        List<Integer> delivered = new ArrayList<>();
        Handler player = new Handler(loop, m -> { delivered.add(m.arg1); return true; });
        Handler other = new Handler(loop, m -> { delivered.add(m.arg1); return true; });
        assertTrue(OpenVideo.post(player, Message.obtain(player, 1, 301, 0)));
        for (int i = 0; i < 100; i++) OpenVideo.post(player, Message.obtain(player, 3, i, 0));
        other.sendMessage(Message.obtain(other, 3, 42, 0));
        OpenVideo.post(player, Message.obtain(player, 100, 302, 0));
        OpenVideo.post(player, Message.obtain(player, 3, 100, 0));
        OpenVideo.post(player, Message.obtain(player, 2, 303, 0));
        assertTrue(delivered.isEmpty());
        shadowOf(loop).idle();
        assertEquals(List.of(301,42,302,100,303), delivered);
    }

    private static class Screen extends ActivityScreen {
        final List<Integer> positions = new ArrayList<>();
        Screen() {
            FFPlayer p = new FFPlayer();
            i0 = new l();
            i0.R = 4;
            i0.X = 3;
            i0.J = 100_000;
            i0.U = new b();
            i0.U.e = p;
            j3 = 1000;
            k3 = p.x = 2000;
            i0.H0 = SystemClock.elapsedRealtime();
        }
        @Override public void s4(int pos) { positions.add(pos); }
        @Override public boolean b3(boolean commit) { return !commit; }
    }
    @Test public void previewWindow() {
        ShadowSystemClock.advanceBy(Duration.ofMillis(1));
        Screen s = new Screen();
        ShadowSystemClock.advanceBy(Duration.ofMillis(32));
        Seek.preview(s, 4600);
        assertTrue(s.positions.isEmpty());
        ShadowSystemClock.advanceBy(Duration.ofMillis(1));
        Seek.preview(s, 4800);
        assertEquals(List.of(4800), s.positions);
    }
    @Test public void latestPreviewOrNativeCommit() {
        ShadowSystemClock.advanceBy(Duration.ofMillis(1));
        Screen a = new Screen(), b = new Screen();
        for (int i = 0; i < 100; i++) Seek.slider(a, 5000 + i);
        Seek.slider(b, 5100);
        assertTrue(a.positions.isEmpty());
        assertFalse(Seek.finish(b, true));
        assertTrue(b.positions.isEmpty());
        assertTrue(Seek.finish(a, false));
        assertEquals(List.of(5099), a.positions);
    }
}

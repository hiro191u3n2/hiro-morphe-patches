package app.hiro.mxplay;

import android.view.Display;
import com.mxtech.media.FFPlayer;
import com.mxtech.media.b;
import com.mxtech.videoplayer.ActivityScreen;
import com.mxtech.videoplayer.l;
import java.time.Duration;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowSystemClock;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk={36,37})
@LooperMode(LooperMode.Mode.PAUSED)
public final class PerfTest {
    private ActivityController<ActivityScreen> host;
    private ActivityScreen screen;
    private FFPlayer player;
    private b joint;
    @Before public void setup() {
        host = Robolectric.buildActivity(ActivityScreen.class).setup();
        screen = host.get();
        screen.i0 = new l();
        screen.i0.U = joint = new b();
        screen.i0.R = 4;
        joint.e = player = new FFPlayer();
        player.period = 41_708_333;
        player.P = 1.5;
        player.prepared = player.hardware = true;
    }
    @After public void cleanup() { host.pause().stop().destroy(); }
    private String[] read() { return PerfInfo.snapshot(screen,joint); }
    @Test public void fpsAndActualDisplayAreSeparate() {
        String[] s = read();
        assertEquals(6,s.length);
        assertEquals("HW+",s[0]);
        assertEquals("23.976 fps",s[1]);
        assertEquals("35.964 fps",s[2]);
        Display display = screen.getWindow().peekDecorView().getDisplay();
        assertNotNull(display);
        assertEquals(PerfInfo.rate(display.getRefreshRate()," Hz"),s[3]);
        assertTrue(s[3].endsWith(" Hz"));
        player.period = 40_000_000;
        assertTrue(read()[1].contains("推定"));
        player.P = Double.NaN;
        assertEquals("—",read()[2]);
        player.period = 0;
        assertEquals("—",read()[1]);
    }
    @Test public void menuScopeAndStalePlayer() {
        assertNull(PerfInfo.snapshot(new Object(),joint));
        assertNull(PerfInfo.snapshot(screen,new b()));
        player.prepared = false;
        assertNull(read());
        player.prepared = true;
        screen.i0.R = 2;
        assertEquals("SW",read()[0]);
        screen.i0.R = 1;
        joint.e = new com.mxtech.media.a() {};
        assertEquals("HW",read()[0]);
        assertEquals("—",read()[4]);
        assertEquals("—",read()[5]);
    }
    @Test public void seekCompletionAndOverlap() {
        assertEquals("要求 0回 / 完了通知 0回",read()[4]);
        PerfInfo.request(player);
        assertEquals("処理中",read()[5]);
        ShadowSystemClock.advanceBy(Duration.ofMillis(39));
        PerfInfo.complete(player);
        assertEquals("39 ms",read()[5]);
        PerfInfo.request(player);
        PerfInfo.request(player);
        PerfInfo.complete(player);
        assertEquals("要求 3回 / 完了通知 2回",read()[4]);
        assertTrue(read()[5].contains("計測外"));
        joint.e = new FFPlayer();
        ((FFPlayer)joint.e).prepared = true;
        assertEquals("要求 0回 / 完了通知 0回",read()[4]);
        assertEquals("—",read()[5]);
    }
}

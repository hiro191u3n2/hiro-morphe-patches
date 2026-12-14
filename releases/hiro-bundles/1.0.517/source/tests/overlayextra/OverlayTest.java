package app.hiro.mxplay;

import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.view.View;
import android.view.animation.AlphaAnimation;
import android.widget.TextView;
import com.mxtech.videoplayer.ActivityScreen;
import java.util.Locale;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE, sdk={36, 37})
@LooperMode(LooperMode.Mode.PAUSED)
public class OverlayTest {
    ActivityScreen screen;

    @Before public void before() {
        screen = new ActivityScreen();
        screen.b0 = new Handler(Looper.getMainLooper());
        screen.T0 = new TextView(RuntimeEnvironment.getApplication());
        screen.Q0 = new View(RuntimeEnvironment.getApplication());
    }
    private void render(Object marker) {
        assertFalse(Overlay.reuse(screen, 123, -3, marker));
        SpannableStringBuilder b = new SpannableStringBuilder();
        Overlay.remember(b);
        b.append("02:03\n[-00:03]");
        if (marker!=null) b.setSpan(marker,0,0,17);
        screen.T0.setText(b);
        screen.T0.setTag(b);
    }
    @Test public void sameSecondKeepsOnlyLabelAndExtendsTimeout() {
        render(null);
        screen.b0.sendEmptyMessageDelayed(4, 1000);
        screen.b0.sendEmptyMessageDelayed(7, 1000);
        for (int i=0; i<1000; ++i)
            assertTrue(Overlay.reuse(screen,(123000+i)/1000,(-3000-i)/1000,null));
        assertFalse(screen.b0.hasMessages(4));
        assertTrue(screen.b0.hasMessages(7));
        assertFalse(Overlay.reuse(screen,124,-3,null));
        render(null);
        assertFalse(Overlay.reuse(screen,123,-4,null));
    }
    @Test public void markerAndTagIdentity() {
        Object key = new Object();
        render(key);
        assertTrue(Overlay.reuse(screen,123,-3,key));
        assertFalse(Overlay.reuse(screen,123,-3,new Object()));
        render(key);
        assertFalse(Overlay.reuse(screen,123,-3,null));
        render(null);
        screen.T0.setTag(new SpannableStringBuilder(screen.T0.getText()));
        assertFalse(Overlay.reuse(screen,123,-3,null));
        render(null);
        screen.T0.setTag(null);
        assertFalse(Overlay.reuse(screen,123,-3,null));
    }
    @Test public void resetAndTransitionPaths() {
        render(null);
        screen.Q0.setVisibility(View.GONE);
        assertFalse(Overlay.reuse(screen,123,-3,null));
        screen.Q0.setVisibility(View.VISIBLE);
        render(null);
        screen.Q0.setAnimation(new AlphaAnimation(1f,0f));
        assertFalse(Overlay.reuse(screen,123,-3,null));
        screen.Q0.clearAnimation();
        render(null);
        screen.m1 = true;
        assertFalse(Overlay.reuse(screen,123,-3,null));
        screen.m1 = false;
        render(null);
        screen.T0.setText(null);
        assertFalse(Overlay.reuse(screen,123,-3,null));
        render(null);
        screen.T0 = new TextView(RuntimeEnvironment.getApplication());
        assertFalse(Overlay.reuse(screen,123,-3,null));
    }
    @Test public void localeChangeReformats() {
        Locale orig=Locale.getDefault();
        try {
            Locale.setDefault(Locale.US);
            render(null);
            Locale.setDefault(Locale.JAPAN);
            assertFalse(Overlay.reuse(screen,123,-3,null));
        } finally { Locale.setDefault(orig); }
    }
}

package app.hiro.volumeace.qa;

import android.app.Service;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.media.AudioManager;
import android.os.Looper;
import android.os.PowerManager;
import android.preference.PreferenceManager;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowAppWidgetManager;
import org.robolectric.shadows.ShadowAudioManager;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE, sdk=37, shadows={PackagedScreenStartTest.AudioReads.class, PackagedScreenStartTest.Placed.class})
public class PackagedScreenStartTest {
    @Implements(AudioManager.class)
    public static class AudioReads extends ShadowAudioManager {
        static final List<Integer> levels = new ArrayList<>();
        static int modes;
        @Implementation protected int getStreamVolume(int stream) {
            levels.add(stream);
            return super.getStreamVolume(stream);
        }
        @Implementation protected int getRingerMode() {
            modes++;
            return super.getRingerMode();
        }
    }
    @Implements(AppWidgetManager.class)
    public static class Placed extends ShadowAppWidgetManager {
        @Implementation protected int[] getAppWidgetIds(ComponentName provider) {
            return provider.getClassName().equals("app.hiro.volumeace.AmberWidget") ? new int[]{12} : new int[0];
        }
    }
    @Test public void stickyStartWhileScreenIsOffOnlyCapturesUserLockBaselines() throws Exception {
        var controller=Robolectric.buildService(PackagedLockTest.HostService.class);
        var service=controller.get();
        service.installResources(System.getProperty("va.apk"));
        var prefs=PreferenceManager.getDefaultSharedPreferences(service);
        prefs.edit().clear().putBoolean("keep_widget_updated",true).commit();
        Shadows.shadowOf((PowerManager)service.getSystemService(Context.POWER_SERVICE)).setIsInteractive(false);
        controller.create();
        try {
            AudioReads.levels.clear();
            AudioReads.modes=0;
            assertEquals(Service.START_STICKY,service.onStartCommand(null,0,1));
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30));
            assertEquals("display-only stock start queried sound while asleep",List.of(),AudioReads.levels);
            assertEquals(0,AudioReads.modes);
            // The original service must still capture baselines before enforcing either lock.
            prefs.edit().putBoolean("lock_media",true).commit();
            assertEquals(Service.START_STICKY,service.onStartCommand(null,0,2));
            assertTrue(AudioReads.levels.contains(AudioManager.STREAM_MUSIC));
        } finally {
            controller.destroy();
        }
    }
}

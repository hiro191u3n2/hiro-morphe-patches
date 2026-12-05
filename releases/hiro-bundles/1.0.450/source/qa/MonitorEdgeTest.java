package app.hiro.volumeace;
import android.app.*;
import android.app.Service;
import android.appwidget.*;
import android.content.*;
import android.os.*;
import android.media.*;
import android.preference.PreferenceManager;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import java.time.Duration;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=37,shadows={MonitorEdgeTest.Inventory.class,MonitorEdgeTest.Audio.class})
public class MonitorEdgeTest {
    public static class TestService extends Service {
        @Override public IBinder onBind(Intent intent){return null;}
    }
    @Implements(AppWidgetManager.class)
    public static class Inventory extends ShadowAppWidgetManager {
        static int failures;
        @Implementation protected int[] getAppWidgetIds(ComponentName provider){
            if(failures>0){failures--;throw new IllegalStateException("widget host restarting");}
            return provider.getClassName().endsWith(".bWidget") ? new int[]{123} : new int[0];
        }
    }
    @Implements(AudioManager.class)
    public static class Audio extends ShadowAudioManager {
        static int samples;
        @Implementation protected int getStreamVolume(int stream){samples++;return super.getStreamVolume(stream);}
    }
    TestService service; Handler handler; int locks;
    @Before public void start(){
        service=Robolectric.buildService(TestService.class).create().get(); handler=new Handler(Looper.getMainLooper());
        PreferenceManager.getDefaultSharedPreferences(service).edit().clear().putBoolean("keep_widget_updated",true).commit();
        Shadows.shadowOf((PowerManager)service.getSystemService(Context.POWER_SERVICE)).setIsInteractive(true);
        Audio.samples=0;Inventory.failures=0;
    }
    @After public void stop(){VolumeMonitor.stop(service);}
    private void advance(long delay){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(delay));}
    @Test public void unavailableWidgetHostThenReappearsWithoutBroadcast(){
        Inventory.failures=3;
        VolumeMonitor.start(handler,()->{},service);
        advance(399); assertEquals(0,Audio.samples);
        advance(1350); assertTrue(Audio.samples>=6);
        int before=Audio.samples;
        service.sendBroadcast(new Intent("android.media.VOLUME_CHANGED_ACTION").putExtra("android.media.EXTRA_VOLUME_STREAM_TYPE",3));
        advance(61);assertEquals(before+1,Audio.samples);
    }
    @Test public void dndRefusalInStockLockDoesNotKillDisplayOrLoseNextLockTick(){
        PreferenceManager.getDefaultSharedPreferences(service).edit().putBoolean("lock_ring",true).commit();
        Runnable stock=new Runnable(){public void run(){if(++locks==1)throw new SecurityException("Audio policy does not allow volume restore"); VolumeMonitor.next(handler,this,2500);}};
        VolumeMonitor.start(handler,stock,service); advance(61);
        assertEquals(1,locks);assertTrue(Audio.samples>=6);
        advance(15001);assertEquals(2,locks);
        advance(2500);assertEquals(3,locks);
    }
}

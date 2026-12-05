package app.hiro.volumeace;

import android.app.Service;
import android.appwidget.AppWidgetManager;
import android.content.*;
import android.media.*;
import android.os.*;
import android.preference.PreferenceManager;
import java.time.Duration;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE, sdk=37, shadows={FollowMonitorTest.Inventory.class,FollowMonitorTest.Audio.class})
public class FollowMonitorTest {
    private static final String VOLUME="android.media.VOLUME_CHANGED_ACTION";
    private static final String WIDGET="it.braincrash.volumeace.VOLUME_CHANGED";

    public static class ProbeService extends Service {
        boolean failScreen,failVolume;
        int sent;
        @Override public IBinder onBind(Intent intent){return null;}
        @Override public Intent registerReceiver(BroadcastReceiver receiver,IntentFilter filter,int flags) {
            if (filter.hasAction(Intent.ACTION_SCREEN_ON) && failScreen) {
                failScreen=false;
                throw new IllegalStateException("window service temporarily unavailable");
            }
            if (filter.hasAction(VOLUME) && failVolume) {
                failVolume=false;
                throw new IllegalStateException("audio broadcasts temporarily unavailable");
            }
            return super.registerReceiver(receiver,filter,flags);
        }
        @Override public void sendBroadcast(Intent intent) {
            if (WIDGET.equals(intent.getAction())) sent++;
            super.sendBroadcast(intent);
        }
    }

    @Implements(AppWidgetManager.class)
    public static class Inventory extends ShadowAppWidgetManager {
        @Implementation protected int[] getAppWidgetIds(ComponentName provider) {
            return provider.getClassName().endsWith(".bWidget") ? new int[]{1} : new int[0];
        }
    }

    @Implements(AudioManager.class)
    public static class Audio extends ShadowAudioManager {
        static final List<Integer> reads=new ArrayList<>();
        static AudioDeviceCallback route;
        static boolean failRoute, failRead;
        static int media;
        @Implementation protected void registerAudioDeviceCallback(AudioDeviceCallback cb,Handler handler) {
            if (failRoute) {
                failRoute=false;
                throw new IllegalStateException("audio service restarting");
            }
            route=cb;
        }
        @Implementation protected void unregisterAudioDeviceCallback(AudioDeviceCallback cb){if(cb==route)route=null;}
        @Implementation protected int getStreamVolume(int stream){
            reads.add(stream);
            if (failRead) {failRead=false;throw new IllegalStateException("audio service restarting");}
            return stream==AudioManager.STREAM_MUSIC ? media : super.getStreamVolume(stream);
        }
    }

    private ProbeService service;
    private Handler handler;
    @Before public void setup() {
        service=Robolectric.buildService(ProbeService.class).create().get();
        handler=new Handler(Looper.getMainLooper());
        PreferenceManager.getDefaultSharedPreferences(service).edit().clear().putBoolean("keep_widget_updated",true).commit();
        Shadows.shadowOf((PowerManager)service.getSystemService(Context.POWER_SERVICE)).setIsInteractive(true);
        Audio.reads.clear();Audio.media=1;Audio.route=null;Audio.failRoute=false;Audio.failRead=false;
    }
    @After public void stop() throws Exception {
        try {VolumeMonitor.stop(service);}
        finally {
            // Isolate regressions that leave a stale singleton after an unsuccessful startup.
            var instance=VolumeMonitor.class.getDeclaredField("current");
            instance.setAccessible(true);instance.set(null,null);
        }
    }
    private void start(){VolumeMonitor.start(handler,()->{},service);advance(100);}
    private void advance(long millis){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis));}
    private void key(){service.sendBroadcast(new Intent(VOLUME).putExtra("android.media.EXTRA_VOLUME_STREAM_TYPE",AudioManager.STREAM_MUSIC));}
    private void power(boolean on) {
        Shadows.shadowOf((PowerManager)service.getSystemService(Context.POWER_SERVICE)).setIsInteractive(on);
        service.sendBroadcast(new Intent(on?Intent.ACTION_SCREEN_ON:Intent.ACTION_SCREEN_OFF));advance(100);
    }

    @Test public void volumeAndRouteListenersReconnectDuringTheSameUnlockedSession(){
        service.failVolume=true;Audio.failRoute=true;
        start();
        advance(15500);
        assertNotNull("route callback reattaches without another screen transition",Audio.route);
        Audio.reads.clear();int before=service.sent;
        Audio.media=5;key();advance(100);
        assertEquals("volume broadcast reattached",Collections.singletonList(AudioManager.STREAM_MUSIC),Audio.reads);
        assertEquals(before+1,service.sent);
    }

    @Test public void screenReceiverRejectionAtServiceStartRecoversAcrossAnUnobservedWake(){
        Shadows.shadowOf((PowerManager)service.getSystemService(Context.POWER_SERVICE)).setIsInteractive(false);
        service.failScreen=true;
        start();
        assertTrue(Audio.reads.isEmpty());
        power(true);
        advance(15500);
        assertTrue("initial wake recovered even when its broadcast was missed",Audio.reads.size()>=6);
        Audio.reads.clear();
        power(false);advance(31000);
        assertTrue("reconnected screen receiver stops all display reads",Audio.reads.isEmpty());
    }

    @Test public void rebindDuringPowerOffTransitionCannotReenableDisplayWork(){
        start();
        service.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
        advance(5);
        // The receiver gets SCREEN_OFF before the power service changes its reported state.
        Audio.reads.clear();
        VolumeMonitor.placementChanged();
        assertFalse("stock/Amber host callback must defer its immediate draw",VolumeMonitor.screenVisible(service));
        key();advance(200);
        assertTrue("host rebind cannot resume audio sampling while screen-off propagates",Audio.reads.isEmpty());
        power(false);power(true);
        assertTrue("the following ordinary wake still publishes its snapshot",Audio.reads.size()>=6);
    }

    @Test public void aKeyAfterATemporaryReadFailureRefreshesBeforeTheIdleAudit(){
        start();Audio.failRead=true;Audio.media=2;key();advance(100);
        int before=service.sent;
        // One more physical key after the audio service becomes available.
        advance(2200);Audio.media=5;key();advance(600);
        assertEquals("the first recovered volume key is delivered",before+1,service.sent);
    }

    @Test public void severalUnchangedRouteAndRingerEventsDoNotRedrawEveryNativeWidget(){
        start();
        assertTrue(service.sent>0);
        int baseline=service.sent;
        for(int i=0;i<4;i++){
            Audio.route.onAudioDevicesAdded(new AudioDeviceInfo[0]);
            service.sendBroadcast(new Intent(AudioManager.RINGER_MODE_CHANGED_ACTION));
            advance(100);
        }
        assertEquals("unchanged snapshots should skip native redraws",baseline,service.sent);
        Audio.media=6;Audio.route.onAudioDevicesRemoved(new AudioDeviceInfo[0]);advance(100);
        assertEquals("a changed route volume is still delivered",baseline+1,service.sent);
        power(false);power(true);
        assertEquals("a new visibility epoch forces its recovery snapshot",baseline+2,service.sent);
    }
}

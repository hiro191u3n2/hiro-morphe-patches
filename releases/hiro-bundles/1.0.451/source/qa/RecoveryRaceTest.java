package app.hiro.volumeace;

import android.app.AlarmManager;
import android.app.Service;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.preference.PreferenceManager;
import java.time.Duration;
import org.junit.After;
import org.junit.Before;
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
@Config(manifest=Config.NONE,sdk=37,shadows={RecoveryRaceTest.Widgets.class, RecoveryRaceTest.Audio.class})
public class RecoveryRaceTest {
    public static class Host extends Service {
        @Override public IBinder onBind(Intent intent) {return null;}
    }
    @Implements(AppWidgetManager.class)
    public static class Widgets extends ShadowAppWidgetManager {
        static boolean placed;
        @Implementation protected int[] getAppWidgetIds(ComponentName widget) {
            return placed && widget.getClassName().endsWith(".bWidget") ? new int[]{24} : new int[0];
        }
    }
    @Implements(AudioManager.class)
    public static class Audio extends ShadowAudioManager {
        static int mediaReads;
        @Implementation protected int getStreamVolume(int stream) {
            if (stream == AudioManager.STREAM_MUSIC) mediaReads++;
            return super.getStreamVolume(stream);
        }
    }
    private Host old, replacement;
    private Context receiver;
    private int starts;
    private boolean deny;
    private final Handler main=new Handler(Looper.getMainLooper());
    private static void advance(long millis) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis));
    }
    @Before public void setup() {
        old=Robolectric.buildService(Host.class).create().get();
        receiver=new ContextWrapper(old.getApplicationContext()) {
            @Override public ComponentName startForegroundService(Intent intent) {
                starts++;
                if (deny) throw new IllegalStateException("Background service start denied");
                return intent.getComponent();
            }
            @Override public boolean stopService(Intent intent) { return true; }
        };
        PreferenceManager.getDefaultSharedPreferences(old).edit().clear().putBoolean("keep_widget_updated",true).commit();
        Shadows.shadowOf((PowerManager)old.getSystemService(Context.POWER_SERVICE)).setIsInteractive(true);
        Widgets.placed=true;
        VolumeMonitor.start(main,()->{},old);
        advance(100);
    }
    @After public void cleanup() {
        Widgets.placed=false;
        WidgetRecovery.stockWidgetEvent(receiver,new Intent(AppWidgetManager.ACTION_APPWIDGET_DISABLED));
        VolumeMonitor.stop(old);
        if (replacement!=null) VolumeMonitor.stop(replacement);
    }
    private void removeAndRestoreBeforeDestroy() {
        WidgetRecovery.stockWidgetEvent(receiver,new Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE));
        assertEquals("An active service is reused",0,starts);
        Widgets.placed=false;
        WidgetRecovery.stockWidgetEvent(receiver,new Intent(AppWidgetManager.ACTION_APPWIDGET_DISABLED));
        assertTrue("Original service is waiting for onDestroy",Shadows.shadowOf(old).isStoppedBySelf());
        Widgets.placed=true;
        WidgetRecovery.stockWidgetEvent(receiver,new Intent(AppWidgetManager.ACTION_APPWIDGET_ENABLED));
        assertEquals("Replacement widget must start its own service before old onDestroy",1,starts);
    }
    private void verifyVolumeKey() {
        advance(100);
        Audio.mediaReads=0;
        receiver.sendBroadcast(new Intent("android.media.VOLUME_CHANGED_ACTION")
                .putExtra("android.media.EXTRA_VOLUME_STREAM_TYPE",AudioManager.STREAM_MUSIC));
        advance(70);
        assertEquals("Replacement monitor hears the volume key",1,Audio.mediaReads);
    }
    @Test public void readditionBeforeDestroyRestartsServiceAndSurvivesOldCallback() {
        removeAndRestoreBeforeDestroy();
        replacement=Robolectric.buildService(Host.class).create().get();
        VolumeMonitor.start(main,()->{},replacement);
        VolumeMonitor.stop(old);
        verifyVolumeKey();
    }
    @Test public void deniedReplacementUsesApplicationMonitorAfterOldServiceDies() {
        deny=true;
        removeAndRestoreBeforeDestroy();
        VolumeMonitor.stop(old);
        verifyVolumeKey();
    }
    @Test public void queuedRetryDoesNotRestartAnAlreadyAcceptedServiceCommand() throws Exception {
        VolumeMonitor.stop(old);
        deny=true;
        WidgetRecovery.ensure(receiver);
        AlarmManager alarm=(AlarmManager)receiver.getSystemService(Context.ALARM_SERVICE);
        var outstanding=Shadows.shadowOf(alarm).getScheduledAlarms().get(0);
        Intent retry=Shadows.shadowOf(outstanding.operation).getSavedIntent();
        // Move to the deadline. The already queued alarm may be dispatched after a host callback.
        advance(outstanding.getTriggerAtMs() - android.os.SystemClock.elapsedRealtime());
        deny=false;
        WidgetRecovery.ensure(receiver);
        assertEquals("One denied and one accepted request",2,starts);
        alarm.cancel(outstanding.operation);
        outstanding.operation.send();
        new AmberWidget().onReceive(receiver,retry);
        assertEquals("The queued recovery must not reset the new service's volume baseline",2,starts);
        replacement=Robolectric.buildService(Host.class).create().get();
        VolumeMonitor.start(main,()->{},replacement);
        assertTrue("Successful attachment cancels any residual retry",
                Shadows.shadowOf(alarm).getScheduledAlarms().isEmpty());
        verifyVolumeKey();
    }

}

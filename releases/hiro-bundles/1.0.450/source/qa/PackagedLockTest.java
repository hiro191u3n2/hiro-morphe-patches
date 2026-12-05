package app.hiro.volumeace.qa;

import android.app.Service;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.content.res.Resources;
import android.media.AudioManager;
import android.os.Looper;
import android.preference.PreferenceManager;
import it.braincrash.volumeace.LockServicePro;
import java.time.Duration;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.RobolectricTestRunner;
import static org.junit.Assert.*;

/** The host service, its runnable, and every extension class are loaded from the final APK's DEX. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE, sdk=37)
public class PackagedLockTest {
    // Expose the actual APK resources to the original service's foreground-notification code.
    public static class HostService extends LockServicePro {
        private Resources apkResources;
        void installResources(String path) throws Exception {
            AssetManager assets=AssetManager.class.getConstructor().newInstance();
            assertTrue((Integer)AssetManager.class.getMethod("addAssetPath",String.class).invoke(assets,path)>0);
            Resources base=super.getResources();
            apkResources=new Resources(assets,base.getDisplayMetrics(),base.getConfiguration());
        }
        @Override public Resources getResources() {
            return apkResources==null ? super.getResources() : apkResources;
        }
        @Override public Context getApplicationContext() {
            Context base=super.getApplicationContext();
            if (apkResources==null || base==null) return base;
            return new ContextWrapper(base) {
                @Override public Resources getResources() { return apkResources; }
            };
        }
    }
    private ServiceController<HostService> controller;
    private HostService service;
    private AudioManager audio;
    private SharedPreferences prefs;
    private static final int RING=AudioManager.STREAM_RING, MEDIA=AudioManager.STREAM_MUSIC;

    private void tick() {Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(2500));}
    private void set(int ring,int media) {
        audio.setStreamVolume(RING,ring,0);
        audio.setStreamVolume(MEDIA,media,0);
    }
    private void expect(String why,int ring,int media) {
        assertEquals(why+" ring",ring,audio.getStreamVolume(RING));
        assertEquals(why+" media",media,audio.getStreamVolume(MEDIA));
    }
    @Before public void start() throws Exception {
        controller=Robolectric.buildService(HostService.class);
        service=controller.get();
        service.installResources(System.getProperty("va.apk"));
        prefs=PreferenceManager.getDefaultSharedPreferences(service);
        prefs.edit().clear().putBoolean("keep_widget_updated",false)
                .putBoolean("lock_ring",true).putBoolean("lock_media",true).commit();
        audio=(AudioManager)service.getSystemService(Context.AUDIO_SERVICE);
        audio.setRingerMode(AudioManager.RINGER_MODE_NORMAL);
        set(2,3);
        controller.create();
        assertEquals(Service.START_STICKY,service.onStartCommand(null,0,1));
        tick();
        expect("null intent startup captures current levels",2,3);
    }
    @After public void close() {
        if (service!=null && LockServicePro.p) controller.destroy();
    }
    @Test public void changingIndividualLocksWaitsForStockBaseline() {
        set(4,5);
        tick();
        expect("both original locks enforce their baselines",2,3);
        prefs.edit().putBoolean("lock_ring",false).commit();
        set(4,5);
        tick();
        expect("disabled ring and enabled media",4,3);
        prefs.edit().putBoolean("lock_ring",true).commit();
        set(5,6);
        tick();
        expect("old ring baseline remains retired in editor",5,3);
        assertEquals(Service.START_STICKY,service.onStartCommand(null,0,2));
        set(6,7);
        tick();
        expect("stock restart captures the new ring baseline",5,3);
        prefs.edit().putBoolean("lock_media",false).commit();
        set(6,7);
        tick();
        expect("enabled ring and disabled media",5,7);
        prefs.edit().putBoolean("lock_media",true).commit();
        set(6,8);
        tick();
        expect("old media baseline remains retired in editor",5,8);
        assertEquals(Service.START_STICKY,service.onStartCommand(null,0,3));
        set(6,9);
        tick();
        expect("stock restart captures the new media baseline",5,8);
    }
    @Test public void foregroundProfileEditingPreservesHostPause() {
        LockServicePro.q=true;
        set(5,8);
        tick();
        expect("foreground editor",5,8);
        assertTrue(LockServicePro.q);
        LockServicePro.q=false;
        tick();
        expect("leaving editor resumes original locks",2,3);
    }
}

package app.hiro.volumeace.qa;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Looper;
import android.preference.PreferenceManager;
import it.braincrash.volumeace.KnobActivity;
import it.braincrash.volumeace.LockServicePro;
import java.lang.reflect.Field;
import java.time.Duration;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowAudioManager;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE, sdk=37, shadows=PackagedEditorTest.RestrictedAudio.class)
public class PackagedEditorTest {
    private static final int RING=AudioManager.STREAM_RING, MEDIA=AudioManager.STREAM_MUSIC;
    @Implements(AudioManager.class)
    public static class RestrictedAudio extends ShadowAudioManager {
        static boolean denyRing, failRingRead;
        @Implementation @Override protected int getStreamVolume(int stream) {
            if(failRingRead && stream==RING)throw new IllegalStateException("ring read unavailable");
            return super.getStreamVolume(stream);
        }
        @Implementation @Override protected void setStreamVolume(int stream,int level,int flags) {
            if(denyRing && stream==RING)throw new SecurityException("DND denies ring change");
            super.setStreamVolume(stream,level,flags);
        }
        @Implementation @Override protected void setRingerMode(int mode) {
            if(denyRing)throw new SecurityException("DND denies mode change");
            super.setRingerMode(mode);
        }
    }
    private ServiceController<PackagedLockTest.HostService> controller;
    private PackagedLockTest.HostService service;
    private AudioManager audio;
    private void tick(){ Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(2500)); }
    @Before public void start() throws Exception {
        RestrictedAudio.denyRing=false; RestrictedAudio.failRingRead=false;
        controller=Robolectric.buildService(PackagedLockTest.HostService.class);
        service=controller.get();
        service.installResources(System.getProperty("va.apk"));
        PreferenceManager.getDefaultSharedPreferences(service).edit().clear().putBoolean("keep_widget_updated",false)
            .putBoolean("lock_ring",true).putBoolean("lock_media",true).commit();
        audio=(AudioManager)service.getSystemService(Context.AUDIO_SERVICE);
        audio.setRingerMode(AudioManager.RINGER_MODE_NORMAL);
        audio.setStreamVolume(RING,2,0);
        audio.setStreamVolume(MEDIA,3,0);
        controller.create();
        service.onStartCommand(null,0,1);
        tick();
    }
    @After public void close(){ RestrictedAudio.denyRing=false; RestrictedAudio.failRingRead=false; if(service!=null && LockServicePro.p)controller.destroy(); }
    private void field(Object o,String n,Object value)throws Exception {
        Field f=KnobActivity.class.getDeclaredField(n);f.setAccessible(true);f.set(o,value);
    }
    private void knob(int stream,int level)throws Exception {
        // The stock per-stream activity's input callback performs the real write, broadcasts then finishes.
        KnobActivity knob=Robolectric.buildActivity(KnobActivity.class).get();
        field(knob,"f",audio);
        field(knob,"e",stream);
        Class<?> cl=Class.forName("it.braincrash.volumeace.KnobActivity$a");
        var constructor=cl.getDeclaredConstructor(KnobActivity.class);constructor.setAccessible(true);
        var onRelease=cl.getDeclaredMethod("a",int.class);onRelease.setAccessible(true);
        onRelease.invoke(constructor.newInstance(knob),level);
        assertTrue(knob.isFinishing());
    }
    @Test public void singleKnobSetsOnlyTheSelectedLockTarget() throws Exception {
        // Another app changed ring since the last lock sweep. A media edit must not adopt that ring target.
        audio.setStreamVolume(RING,6,0);
        knob(MEDIA,8);
        tick();
        assertEquals("widget edit retained",8,audio.getStreamVolume(MEDIA));
        assertEquals("unrelated ring is still locked",2,audio.getStreamVolume(RING));
        knob(RING,5);
        tick();
        assertEquals(5,audio.getStreamVolume(RING));
        audio.setStreamVolume(RING,4,0); audio.setStreamVolume(MEDIA,4,0);
        tick();
        assertEquals(5,audio.getStreamVolume(RING));
        assertEquals(8,audio.getStreamVolume(MEDIA));
    }
    @Test public void unrelatedSnapshotFailureCannotBlockSingleKnobEdit() throws Exception {
        audio.setStreamVolume(RING,6,0);
        RestrictedAudio.failRingRead=true;
        knob(MEDIA,7);
        RestrictedAudio.failRingRead=false;
        tick();
        assertEquals(7,audio.getStreamVolume(MEDIA));
        assertEquals(2,audio.getStreamVolume(RING));
    }
    @Test public void refusingRingRestoreCannotDisableMediaLock() {
        audio.setStreamVolume(RING,5,0); audio.setStreamVolume(MEDIA,6,0);
        RestrictedAudio.denyRing=true;
        tick();
        assertEquals(5,audio.getStreamVolume(RING));
        assertEquals("media still enforced when ring is denied",3,audio.getStreamVolume(MEDIA));
        RestrictedAudio.denyRing=false;
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(18));
        assertEquals(2,audio.getStreamVolume(RING));
    }
    @Test public void refusingModeRestoreCannotDisableMediaLock() {
        audio.setRingerMode(AudioManager.RINGER_MODE_VIBRATE);
        audio.setStreamVolume(MEDIA,7,0);
        RestrictedAudio.denyRing=true;
        tick();
        assertEquals(AudioManager.RINGER_MODE_VIBRATE,audio.getRingerMode());
        assertEquals("media still enforced when ringer mode is denied",3,audio.getStreamVolume(MEDIA));
    }
}

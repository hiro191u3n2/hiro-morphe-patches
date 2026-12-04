package app.hiro.clocknext;

import android.content.Context;
import android.media.*;
import android.os.Looper;
import java.time.Duration;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadows.AudioDeviceInfoBuilder;
import org.robolectric.shadows.ShadowAudioManager;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,shadows={OutputVolumeTest.SwitchableOutput.class,OutputVolumeTest.OutputIdentity.class})
public class OutputVolumeTest {
    private static final int MEDIA=AudioManager.STREAM_MUSIC, ALARM=AudioManager.STREAM_ALARM;
    private Context context;
    private AlarmVolume volumes;
    @Implements(AudioDeviceInfo.class)
    public static class OutputIdentity{
        @RealObject AudioDeviceInfo real;
        static boolean redacted;
        static int port;
        @Implementation protected int getId(){return port;}
        @Implementation protected String getAddress(){
            if(real.getType()!=AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)return "";
            return redacted?"XX:XX:XX:XX:44:55":"00:11:22:33:44:55";
        }
    }
    @Implements(AudioManager.class)
    public static class SwitchableOutput extends ShadowAudioManager{
        static AudioDeviceInfo[] choices;
        static int selected;
        static int[][] levels;
        static int[] ceilings;
        static boolean sharedMute;
        static boolean muted;
        static int[] writes;
        @Implementation public List<AudioDeviceInfo> getAudioDevicesForAttributes(AudioAttributes attrs){
            return List.of(choices[selected]);
        }
        @Implementation public int getStreamVolume(int stream){return sharedMute && muted?0:levels[selected][stream];}
        @Implementation public int getStreamMaxVolume(int stream){return 15;}
        @Implementation public int getStreamMinVolume(int stream){return 0;}
        @Implementation public boolean isStreamMute(int stream){return sharedMute?muted:getStreamVolume(stream)==0;}
        @Implementation public void setStreamVolume(int stream,int requested,int flags){
            writes[selected]++;
            levels[selected][stream]=Math.min(requested,ceilings[selected]);
            if(sharedMute)muted=requested==0;
        }
        @Implementation public void adjustStreamVolume(int stream,int direction,int flags){
            writes[selected]++;
            if(sharedMute && stream==MEDIA)muted=direction==AudioManager.ADJUST_MUTE;
        }
        static void use(int output){
            selected=output;
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        }
    }
    @Before public void setup(){
        context=RuntimeEnvironment.getApplication();
        Context dp=context.createDeviceProtectedStorageContext();
        dp.getSharedPreferences("ring_volume",0).edit().clear().commit();
        dp.getSharedPreferences("ring_volume_recovery",0).edit().clear().commit();
        SwitchableOutput.choices=new AudioDeviceInfo[]{
            AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER).build(),
            AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP).build()};
        SwitchableOutput.selected=0;
        SwitchableOutput.sharedMute=false;SwitchableOutput.muted=false;
        SwitchableOutput.writes=new int[2];OutputIdentity.redacted=false;OutputIdentity.port=21;
        SwitchableOutput.levels=new int[2][12];SwitchableOutput.ceilings=new int[]{15,8};
        SwitchableOutput.levels[0][MEDIA]=5;SwitchableOutput.levels[1][MEDIA]=2;
        SwitchableOutput.levels[0][ALARM]=6;SwitchableOutput.levels[1][ALARM]=3;
        volumes=new AlarmVolume(context);
    }
    private void verifiedSamples(){for(int i=0;i<12;i++)volumes.raiseSelectedMusic();}
    @Test public void newOutputFadesToItsOwnLimitAndRestoresIndependentLevels(){
        verifiedSamples();assertEquals(15,SwitchableOutput.levels[0][MEDIA]);
        SwitchableOutput.use(1);verifiedSamples();
        assertEquals("selected music did not fade on the new device",8,SwitchableOutput.levels[1][MEDIA]);
        volumes.restore();assertEquals(2,SwitchableOutput.levels[1][MEDIA]);
        SwitchableOutput.use(0);
        assertEquals("original output should be restored when it returns",5,SwitchableOutput.levels[0][MEDIA]);
    }
    @Test public void stoppingBeforeAnotherSampleNeverWritesSpeakerVolumeToUnchangedHeadphones(){
        verifiedSamples();SwitchableOutput.use(1);
        volumes.restore();assertEquals("restore wrote the old speaker value into headphones",2,SwitchableOutput.levels[1][MEDIA]);
        SwitchableOutput.use(0);assertEquals(5,SwitchableOutput.levels[0][MEDIA]);
    }
    @Test public void toneMonitorRecognizesAQuietRerouteWithoutOverridingTheHardwareCeiling(){
        assertTrue(volumes.maximum(ALARM));SwitchableOutput.use(1);
        assertFalse("new audible route still needs its own volume preparation",volumes.audible(ALARM));
        for(int i=0;i<6;i++)volumes.maximum(ALARM);
        assertEquals(8,SwitchableOutput.levels[1][ALARM]);
        volumes.restore();assertEquals(3,SwitchableOutput.levels[1][ALARM]);
        SwitchableOutput.use(0);assertEquals(6,SwitchableOutput.levels[0][ALARM]);
    }
    @Test public void returningDeviceKeepsNewManualLevelIncludingDuringNextSnooze(){
        verifiedSamples();SwitchableOutput.use(1);volumes.restore();
        SwitchableOutput.levels[0][MEDIA]=4;
        SwitchableOutput.use(0);assertEquals(4,SwitchableOutput.levels[0][MEDIA]);
        volumes=new AlarmVolume(context);verifiedSamples();volumes.restore();
        assertEquals(4,SwitchableOutput.levels[0][MEDIA]);
    }
    @Test public void aLaterAppOpenCompletesTheRestoreAfterShortRetriesFinish(){
        verifiedSamples();SwitchableOutput.use(1);volumes.restore();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(12));
        SwitchableOutput.use(0);
        new AlarmVolume(context).restore();
        assertEquals(5,SwitchableOutput.levels[0][MEDIA]);
    }
    @Test public void untouchedMutedHeadphonesAreNotUnmutedOnStop(){
        SwitchableOutput.sharedMute=true;
        assertTrue(volumes.silenceUnverifiedMusic());SwitchableOutput.use(1);assertTrue(SwitchableOutput.muted);
        volumes.restore();assertTrue(SwitchableOutput.muted);assertEquals(2,SwitchableOutput.levels[1][MEDIA]);
        SwitchableOutput.use(0);assertEquals(5,SwitchableOutput.levels[0][MEDIA]);
    }
    @Test public void unexpectedMuteAcrossNewOutputsDefersToNormalToneFallback(){
        SwitchableOutput.sharedMute=true;
        assertTrue(volumes.silenceUnverifiedMusic());SwitchableOutput.use(1);
        volumes.prepareMusic();assertTrue(SwitchableOutput.muted);
        verifiedSamples();assertTrue(SwitchableOutput.muted);assertEquals(2,SwitchableOutput.levels[1][MEDIA]);
        volumes.restore();assertEquals(2,SwitchableOutput.levels[1][MEDIA]);
        SwitchableOutput.use(0);assertEquals(5,SwitchableOutput.levels[0][MEDIA]);
    }
    @Test public void independentlyMutedHeadphonesReceiveNoVolumeOrUnmuteCommandOnStop(){
        SwitchableOutput.levels[1][MEDIA]=0;
        assertTrue(volumes.silenceUnverifiedMusic());SwitchableOutput.use(1);
        volumes.restore();assertEquals(0,SwitchableOutput.writes[1]);assertEquals(0,SwitchableOutput.levels[1][MEDIA]);
        SwitchableOutput.use(0);assertEquals(5,SwitchableOutput.levels[0][MEDIA]);
    }
    @Test public void otherBluetoothPortWithSameRedactedAddressNeverReceivesAnOldRestore(){
        OutputIdentity.redacted=true;SwitchableOutput.use(1);verifiedSamples();
        assertEquals(8,SwitchableOutput.levels[1][MEDIA]);
        OutputIdentity.port=22;SwitchableOutput.levels[1][MEDIA]=7;int before=SwitchableOutput.writes[1];
        volumes.restore();assertEquals(before,SwitchableOutput.writes[1]);assertEquals(7,SwitchableOutput.levels[1][MEDIA]);
    }
}

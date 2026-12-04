package app.hiro.clocknext;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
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
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,shadows={VolumeWriteRecoveryTest.Faults.class,OutputVolumeTest.OutputIdentity.class})
public class VolumeWriteRecoveryTest {
    static final int MUSIC=AudioManager.STREAM_MUSIC,ALARM=AudioManager.STREAM_ALARM;
    private Context context;
    private AlarmVolume volumes;
    @Implements(AudioManager.class)
    public static class Faults extends OutputVolumeTest.SwitchableOutput {
        static boolean hideRoute,readsUnavailable,failAfterMute,switchAfterMax,failUnmute,delayMute;
        static int drop;
        @Implementation @Override public List<AudioDeviceInfo> getAudioDevicesForAttributes(AudioAttributes attrs){
            return hideRoute?List.of():super.getAudioDevicesForAttributes(attrs);
        }
        @Implementation @Override public int getStreamVolume(int stream){
            if(readsUnavailable)throw new IllegalStateException("route service restarting");
            return super.getStreamVolume(stream);
        }
        @Implementation @Override public boolean isStreamMute(int stream){
            if(readsUnavailable)throw new IllegalStateException("route service restarting");
            return super.isStreamMute(stream);
        }
        @Implementation @Override public void setStreamVolume(int stream,int requested,int flags){
            if(requested==drop || (delayMute && requested==0))return;
            super.setStreamVolume(stream,requested,flags);
            if(failUnmute && requested==5)muted=true;
            if(failAfterMute && requested==0)readsUnavailable=true;
            if(switchAfterMax && requested==15){selected=1;switchAfterMax=false;}
        }
        @Implementation @Override public void adjustStreamVolume(int stream,int direction,int flags){
            if(failUnmute)throw new IllegalStateException("second half of restore failed");
            if(delayMute && direction==AudioManager.ADJUST_MUTE)return;
            super.adjustStreamVolume(stream,direction,flags);
        }
    }
    @Before public void setup(){
        context=RuntimeEnvironment.getApplication();
        new OutputVolumeTest().setup();
        volumes=new AlarmVolume(context);
        Faults.hideRoute=Faults.readsUnavailable=Faults.failAfterMute=Faults.switchAfterMax=Faults.failUnmute=Faults.delayMute=false;
        Faults.drop=-1;
    }
    private void fade(){for(int i=0;i<7;i++)volumes.raiseSelectedMusic();}
    private void advance(){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(350));}
    @Test public void coldRestoreRecoversAnAppliedMuteWhoseReadbackFailed(){
        Faults.failAfterMute=true;
        volumes.silenceUnverifiedMusic();assertEquals(0,Faults.levels[0][MUSIC]);
        Faults.failAfterMute=Faults.readsUnavailable=false;
        new AlarmVolume(context).restore();
        assertEquals("the app left media silent after its own startup mute",5,Faults.levels[0][MUSIC]);
    }
    @Test public void coldRestoreDoesNotUseAnotherOutputsReadback(){
        Faults.switchAfterMax=true;
        volumes.maximum(ALARM);assertEquals(15,Faults.levels[0][ALARM]);
        assertEquals(3,Faults.levels[1][ALARM]);
        Faults.selected=0;
        new AlarmVolume(context).restore();assertEquals(6,Faults.levels[0][ALARM]);
    }
    @Test public void muteAcknowledgedAfterTheLastReadbackIsStillRestored(){
        Faults.delayMute=true;assertFalse(volumes.silenceUnverifiedMusic());
        assertEquals(5,Faults.levels[0][MUSIC]);
        Faults.delayMute=false;Faults.levels[0][MUSIC]=0;
        new AlarmVolume(context).restore();
        assertEquals(5,Faults.levels[0][MUSIC]);
    }
    @Test public void confirmedHardwareCeilingDoesNotClaimALaterManualMaximum(){
        Faults.selected=1;for(int i=0;i<12;i++)volumes.raiseSelectedMusic();
        assertEquals(8,Faults.levels[1][MUSIC]);
        Faults.ceilings[1]=15;Faults.levels[1][MUSIC]=15;
        new AlarmVolume(context).restore();assertEquals(15,Faults.levels[1][MUSIC]);
    }
    @Test public void refusedRestoreRespectsInterveningManualAdjustment(){
        fade();assertEquals(15,Faults.levels[0][MUSIC]);
        Faults.drop=5;volumes.restore(MUSIC);Faults.drop=-1;
        Faults.levels[0][MUSIC]=4;advance();
        assertEquals("a pending retry overwrote a later user choice",4,Faults.levels[0][MUSIC]);
    }
    @Test public void coldRestoreCompletesAnInterruptedUnmute(){
        Faults.sharedMute=true;fade();
        Faults.failUnmute=true;volumes.restore(MUSIC);assertTrue(Faults.muted);
        Faults.failUnmute=false;new AlarmVolume(context).restore(MUSIC);
        assertFalse("recovery forgot the original on a partial restore",Faults.muted);
        assertEquals(5,Faults.levels[0][MUSIC]);
    }
    @Test public void missingRoutingReportDoesNotCopyAnOldMuteOntoAnActiveKnownOutput(){
        Faults.hideRoute=true;Faults.levels[0][MUSIC]=0;fade();
        assertEquals(15,Faults.levels[0][MUSIC]);
        Faults.hideRoute=false;Faults.selected=1;fade();assertEquals(8,Faults.levels[1][MUSIC]);
        Faults.hideRoute=true;volumes.restore(MUSIC);
        assertEquals("the speaker's old zero was written onto headphones",8,Faults.levels[1][MUSIC]);
        Faults.hideRoute=false;advance();assertEquals(2,Faults.levels[1][MUSIC]);
    }
}

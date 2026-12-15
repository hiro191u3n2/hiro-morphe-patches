package app.zipper.knot;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import java.util.Arrays;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static app.zipper.knot.StudioFlags.*;
import static org.junit.Assert.*;

/** Exercise the real capture and playback hooks, including 44.1 kHz and short reads. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=37,manifest=Config.NONE)
public final class HiResTest {
    private static final int PREFIX=9, SUFFIX=11;
    private static final int COMMON=PEAK|AUTO_EQ|MUD|SIBILANCE|ROOM|LEVEL|ENV|EDGES|NATURAL;
    private static final CallProfile.Tuning FOCUS=new CallProfile.Tuning(6,6,
            CallProfile.NoiseMode.RNNOISE,false,false,COMMON|TXAI|WIND|BREATH,COMMON|RXAI|AIR,4);
    private static final CallProfile.Tuning OFF=new CallProfile.Tuning(0,0,
            CallProfile.NoiseMode.OFF,false,false);
    private final DuplexTest io=new DuplexTest();

    private static AudioRecord microphone(int rate) {
        return new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,rate,
                AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,8192);
    }

    // Alternating loud and soft vowels, with a separate sibilant component.
    // Deliberately unaligned byte offset and sentinels check the I/O contract.
    private static byte[] signal(int rate,int samples) {
        byte[] data=new byte[PREFIX+samples*2+SUFFIX];
        Arrays.fill(data,(byte)0x63);
        for (int i=0;i<samples;i++) {
            double t=2*Math.PI*i/rate;
            double level=(i*20/rate)%2==0?32000:1700;
            int x=(int)Math.round(level*(.52*Math.sin(190*t)+.30*Math.sin(570*t)
                    +.14*Math.sin(2090*t)+.04*Math.sin(3710*t)));
            data[PREFIX+2*i]=(byte)x;
            data[PREFIX+2*i+1]=(byte)(x>>8);
        }
        return data;
    }

    private static int sample(byte[] data,int i) {
        return (data[i]&255)|(data[i+1]<<8);
    }

    private static void checkOutput(byte[] original,byte[] result) {
        int peak=0, end=original.length-SUFFIX;
        for(int i=PREFIX;i<end;i+=2) peak=Math.max(peak,Math.abs(sample(result,i)));
        assertTrue("unexpected peak "+peak,peak>400 && peak<32767);
        assertFalse(Arrays.equals(original,result));
        for(int i=0;i<PREFIX;i++) assertEquals(original[i],result[i]);
        for(int i=end;i<original.length;i++) assertEquals(original[i],result[i]);
    }

    // Independent float reference at the native model rate. The frame queue emits
    // the previous frame, so processing should add no extra 10 ms of latency.
    private static byte[] reference(byte[] in,int flags,int strength,float gain) {
        RnNoise network=new RnNoise();
        float[] frame=new float[480];
        byte[] expected=in.clone();
        int different=0;
        for(int start=PREFIX;start<in.length-SUFFIX;start+=960) {
            for(int i=0;i<480;i++) {
                int p=start+2*i;
                int once=Math.round(frame[i]*gain);
                int twice=Math.round(Math.round(frame[i])*gain);
                if(once!=twice) different++;
                assertTrue(Math.abs(once)<26000); // well below the limiting knee
                expected[p]=(byte)once;
                expected[p+1]=(byte)(once>>8);
                frame[i]=sample(in,p);
            }
            network.process(frame,flags,strength);
        }
        assertTrue("exercise fractional model output",different>100);
        System.out.println("Double rounding reference differences per 8640 samples: "+different);
        return expected;
    }

    @Test public void aiSamplesStayFloatUntilTheFinalGainInBothDirections() throws Throwable {
        AudioTrack track=DuplexTest.track(48000,1);
        AudioRecord record=microphone(48000);
        VoiceEndpoint rx=VoiceEndpoint.from(track), tx=VoiceEndpoint.from(record);
        try {
            DuplexTest.ready(rx); DuplexTest.ready(tx);
            CallProfile.Tuning t=new CallProfile.Tuning(-6,-6,CallProfile.NoiseMode.RNNOISE,
                    false,false,TXAI|PEAK,RXAI|PEAK,2);
            byte[] src=signal(48000,480*18), captured=src.clone(), played=src.clone();
            int count=src.length-PREFIX-SUFFIX;
            tx.captured(captured,PREFIX,count,t,false);
            assertEquals(count,io.play(rx,t,src,PREFIX,count,played,count,null));
            assertArrayEquals("TX single rounding",reference(src,t.txFlags,t.strength,t.send),captured);
            assertArrayEquals("RX single rounding",reference(src,t.rxFlags,t.strength,t.receive),played);
        } finally {
            rx.close(); tx.close(); track.release(); record.release();
        }
    }

    @Test public void fragmentedDuplexMatchesOnePassAcrossRatesAndRouteChanges() throws Throwable {
        for(int rate:new int[]{8000,12000,16000,24000,32000,44100,48000,96000}) {
            int frame=rate/100;
            AudioTrack track=DuplexTest.track(rate,1);
            AudioRecord record=microphone(rate);
            VoiceEndpoint rx=VoiceEndpoint.from(track), tx=VoiceEndpoint.from(record);
            try {
                byte[] src=signal(rate,frame*21+frame/3+1), original=src.clone();
                int length=src.length-PREFIX-SUFFIX;
                byte[] expectedRx=src.clone(), expectedTx=src.clone();
                DuplexTest.ready(rx); DuplexTest.ready(tx);
                assertEquals(length,io.play(rx,FOCUS,src,PREFIX,length,expectedRx,length,null));
                tx.captured(expectedTx,PREFIX,length,FOCUS,false);
                assertTrue(rx.neuralActive && tx.neuralActive);
                checkOutput(original,expectedRx); checkOutput(original,expectedTx);

                // Pause while a partial AI frame and a filter tail are pending.
                rx.configureNoise(false,true,()->{}); tx.configureNoise(false,true,()->{});
                byte[] bypassRx=new byte[src.length], bypassTx=src.clone();
                assertEquals(src.length,io.play(rx,OFF,src,0,src.length,bypassRx,src.length,null));
                tx.captured(bypassTx,0,src.length,OFF,false);
                assertArrayEquals(original,bypassRx); assertArrayEquals(original,bypassTx);
                assertFalse(rx.neuralActive || tx.neuralActive);

                // A rejected or partially accepted tentative write must advance
                // only the accepted samples, even across multiple RNNoise frames.
                DuplexTest.ready(rx); DuplexTest.ready(tx);
                byte[] actualRx=src.clone(), actualTx=src.clone();
                int[] splits={1,frame-2,2,frame/3,frame+17,frame*2-1};
                for(int pos=PREFIX,step=0;pos<PREFIX+length;step++) {
                    int count=Math.min(2*(2*frame+7),PREFIX+length-pos);
                    int n=Math.min(count,2*splits[step%splits.length]);
                    if(step%4==0) {
                        assertEquals(-3,io.play(rx,FOCUS,src,pos,count,actualRx,-3,null));
                        assertEquals(0,io.play(rx,FOCUS,src,pos,count,actualRx,0,null));
                    }
                    assertEquals(n,io.play(rx,FOCUS,src,pos,count,actualRx,n,null));
                    tx.captured(actualTx,pos,n,FOCUS,false);
                    pos+=n;
                }
                assertArrayEquals("caller buffer "+rate,original,src);
                assertArrayEquals("playback "+rate,expectedRx,actualRx);
                assertArrayEquals("microphone "+rate,expectedTx,actualTx);
            } finally {
                rx.close(); tx.close(); track.release(); record.release();
            }
        }
    }
}

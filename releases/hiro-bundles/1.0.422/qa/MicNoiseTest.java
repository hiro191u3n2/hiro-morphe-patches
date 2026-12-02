package app.zipper.knot;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35,manifest=Config.NONE)
public class MicNoiseTest {
    @Test public void legacyOnMovesToModelAndExplicitOffSurvives(){
        Context ctx=RuntimeEnvironment.getApplication();
        SharedPreferences prefs=ctx.getSharedPreferences("migration422",0);
        prefs.edit().clear().putBoolean("speaker.noise",true).putBoolean("earpiece.noise",false).commit();
        CallProfile p=new CallProfile(prefs,null);
        p.select("speaker","speaker",true); assertEquals(CallProfile.NoiseMode.RNNOISE,p.noiseMode);
        p.select("earpiece","earpiece",false);assertEquals(CallProfile.NoiseMode.OFF,p.noiseMode);
        p.select("wired","wired",false);assertEquals(CallProfile.NoiseMode.RNNOISE,p.noiseMode);
        p.noiseMode=CallProfile.NoiseMode.DEVICE;p.save();
        p=new CallProfile(prefs,null);p.select("wired","wired",false);
        assertEquals(CallProfile.NoiseMode.DEVICE,p.tuning.noiseMode);
        p.select("speaker","speaker",true);assertEquals(CallProfile.NoiseMode.RNNOISE,p.noiseMode);
    }
    @Test public void partialReadsHaveSameAudioAsWholeStream(){
        for(int rate:new int[]{8000,16000,24000,32000,44100,48000,96000}){
            byte[] all=new byte[rate/2],chunked;
            new Random(rate).nextBytes(all);chunked=all.clone();
            new MicNoiseFilter(rate).process(all,0,all.length);
            MicNoiseFilter filter=new MicNoiseFilter(rate);
            for(int pos=0;pos<all.length;){
                int n=Math.min(138,all.length-pos);
                byte[] slice=new byte[n+10];Arrays.fill(slice,(byte)91);
                System.arraycopy(chunked,pos,slice,4,n);
                filter.process(slice,4,n);assertEquals(91,slice[3]);assertEquals(91,slice[n+4]);
                System.arraycopy(slice,4,chunked,pos,n);pos+=n;
            }
            assertArrayEquals("rate "+rate,all,chunked);
        }
        assertFalse(MicNoiseFilter.supports(48000,2));
        assertFalse(MicNoiseFilter.supports(22050,1));
    }
    @Test public void causalResamplerUnityAndAntiAliasing(){
        float[] input=new float[480], out=new float[160];MicNoiseFilter.RateConverter down=new MicNoiseFilter.RateConverter(480,160);
        Arrays.fill(input,2000f);down.convert(input,out);down.convert(input,out);
        for(float v:out)assertEquals(2000,v,0.1);
        for(int i=0;i<480;i++)input[i]=(float)(20000*Math.sin(2*Math.PI*12000*i/48000));
        down.convert(input,out);down.convert(input,out);
        for(float v:out)assertTrue(Math.abs(v)<15);
    }
    @Test public void actualCaptureSwitchClearsFramesAndPreservesBypass() throws Exception {
        AudioRecord record=new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,16000,
                AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,4096);
        VoiceEndpoint endpoint=VoiceEndpoint.from(record);assertNotNull(endpoint);assertTrue(endpoint.supportsNeural());
        CountDownLatch ready=new CountDownLatch(1); endpoint.configureNoise(true,false,ready::countDown);
        assertTrue(ready.await(10,TimeUnit.SECONDS));
        byte[] samples=new byte[3200];new Random(2).nextBytes(samples);byte[] reference=samples.clone();
        CallProfile.Tuning ai=new CallProfile.Tuning(0,0,CallProfile.NoiseMode.RNNOISE,false,false);
        endpoint.captured(samples,0,samples.length,ai,false);
        new MicNoiseFilter(16000).process(reference,0,reference.length);assertArrayEquals(reference,samples);
        assertTrue(endpoint.neuralActive);
        endpoint.configureNoise(false,false,()->{});assertFalse(endpoint.neuralActive);
        new Random(3).nextBytes(samples);reference=samples.clone();
        endpoint.captured(samples,0,samples.length,new CallProfile.Tuning(0,0,CallProfile.NoiseMode.OFF,false,false),false);
        assertArrayEquals(reference,samples);
        CountDownLatch second=new CountDownLatch(1);endpoint.configureNoise(true,true,second::countDown);
        assertTrue(second.await(10,TimeUnit.SECONDS));
        Arrays.fill(samples,(byte)0);endpoint.captured(samples,0,samples.length,ai,false);
        assertArrayEquals("no audio from previous mode or device",new byte[samples.length],samples);
        record.release();
    }
}

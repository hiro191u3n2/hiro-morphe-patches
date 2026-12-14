package app.zipper.knot;
import android.media.AudioTrack;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import io.github.libxposed.api.XposedInterface.Chain;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static app.zipper.knot.StudioFlags.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=37,manifest=Config.NONE)
public final class DuplexTest {
    final int fx=ENV|EDGES|NATURAL|PEAK|AUTO_EQ|MUD|ROOM|LEVEL|SIBILANCE;
    final CallProfile.Tuning high=new CallProfile.Tuning(1,-1,CallProfile.NoiseMode.RNNOISE,false,false,fx|TXAI|WIND,fx|RXAI,2);
    static AudioTrack track(int rate,int channels) {
        return new AudioTrack(AudioManager.STREAM_VOICE_CALL,rate,channels==1?AudioFormat.CHANNEL_OUT_MONO:AudioFormat.CHANNEL_OUT_STEREO,AudioFormat.ENCODING_PCM_16BIT,8192,AudioTrack.MODE_STREAM);
    }
    static void ready(VoiceEndpoint e) throws Exception {
        CountDownLatch r=new CountDownLatch(1);
        e.configureNoise(true,true,r::countDown);
        assertTrue(r.await(5,TimeUnit.SECONDS));
    }
    int play(VoiceEndpoint e,CallProfile.Tuning t,byte[] src,int pos,int num,byte[] dst,int accepted,Runnable beforeReturn) throws Throwable {
        Object[] request={src,pos,num};
        Chain chain=(Chain)Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{Chain.class},(p,m,args)->{
            if(m.getName().equals("getArg"))return request[(int)args[0]];
            Object[] call=args==null?request:(Object[])args[0];
            if(accepted>0)System.arraycopy(call[0],(int)call[1],dst,pos,accepted);
            if(beforeReturn!=null)beforeReturn.run();
            return accepted;
        });
        return (int)e.playback(chain,t);
    }
    @Test public void twoWayShortWritesZeroErrorAndPlaybackRestart() throws Throwable {
        roundTrip(high);
    }
    @Test public void focusShortWritesAndRestart() throws Throwable {
        roundTrip(new CallProfile.Tuning(6,3,CallProfile.NoiseMode.RNNOISE,false,false,
            fx|TXAI|WIND|BREATH,fx|RXAI|AIR,4));
    }
    private void roundTrip(CallProfile.Tuning high) throws Throwable {
        for(int rate:new int[]{16000,48000}) {
            AudioTrack a=track(rate,1);
            AudioRecord r=new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,8192);
            VoiceEndpoint ep=VoiceEndpoint.from(a), mic=VoiceEndpoint.from(r);
            ready(ep); ready(mic);
            byte[] x=new byte[rate/2], tx=x.clone(), got=x.clone();
            new Random(rate).nextBytes(x);new Random(rate+4).nextBytes(tx);
            byte[] original=x.clone(), expect=x.clone(), want=tx.clone();
            new MicNoiseFilter(rate).process(expect,0,x.length,high.rxFlags,high.strength);
            new VoiceStudio(rate,1,false).process(expect,0,x.length,high.rxFlags,high.strength,high.receive);
            new MicNoiseFilter(rate).process(want,0,x.length,high.txFlags,high.strength);
            new VoiceStudio(rate,1,true).process(want,0,x.length,high.txFlags,high.strength,high.send);
            int n=0;
            for(int pos=0;pos<x.length;n++){
                int amount=Math.min(x.length-pos,rate/25), accepted=Math.min(amount,2*(73+n%9*39));
                if(n%5==0)assertEquals(-2,play(ep,high,x,pos,amount,got,-2,null));
                if(n%7==0)assertEquals(0,play(ep,high,x,pos,amount,got,0,null));
                mic.captured(tx,pos,accepted,high,false);
                pos+=play(ep,high,x,pos,amount,got,accepted,null);
            }
            assertArrayEquals(want,tx);assertArrayEquals(original,x);assertArrayEquals(expect,got);
            assertTrue(ep.describe(),ep.describe().contains("AI　動作中"));
            assertTrue(mic.describe().contains(rate+" Hz"));
            ready(ep);
            byte[] zero=new byte[x.length];
            play(ep,high,zero,0,x.length,got,x.length,null);
            assertArrayEquals(zero,got);
            ep.close();mic.close();a.release();r.release();
        }
    }
    @Test public void switchingDuringWriteDoesNotCommitStaleHistory() throws Throwable {
        AudioTrack a=track(16000,1); VoiceEndpoint e=VoiceEndpoint.from(a);ready(e);
        byte[] x=new byte[4000], y=x.clone();new Random(2).nextBytes(x);
        play(e,high,x,0,x.length,y,302,()->e.configureNoise(false,true,()->{}));
        assertFalse(e.used);assertFalse(e.neuralActive);
        CallProfile.Tuning off=new CallProfile.Tuning(0,0,CallProfile.NoiseMode.OFF,false,false);
        play(e,off,x,0,x.length,y,x.length,null);assertArrayEquals(x,y);
        assertTrue(e.describe().contains("オフ"));
        e.close();a.release();
    }
    @Test public void stereoRemainsAudibleWithoutAIAndUnsupportedAirIsBypassed() throws Throwable {
        AudioTrack a=track(8000,2);VoiceEndpoint e=VoiceEndpoint.from(a);assertFalse(e.supportsNeural());
        e.configureNoise(true,true,()->fail());
        byte[] x=new byte[3200], y=x.clone();new Random(5).nextBytes(x);
        CallProfile.Tuning air=new CallProfile.Tuning(0,0,CallProfile.NoiseMode.OFF,false,false,0,RXAI|AIR,3);
        play(e,air,x,0,x.length,y,x.length,null);
        assertArrayEquals(x,y); assertTrue(e.describe().contains("AI　非対応")); assertTrue(e.describe().contains("声質補正　オフ"));
        e.close();a.release();
    }
}

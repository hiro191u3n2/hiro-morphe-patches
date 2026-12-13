package app.zipper.knot;

import java.util.Arrays;
import java.util.Random;
import org.junit.Test;
import static org.junit.Assert.*;
import static app.zipper.knot.StudioFlags.*;

public class VoiceStudioTest {
    private static final int[] RATES = {8000,12000,16000,24000,32000,44100,48000,96000,192000};
    private static final int ALL=AUTO_EQ|MUD|LEVEL|SIBILANCE|PEAK|ROOM|AIR|WIND|BREATH|EDGES|NATURAL;

    private static int sample(byte[] buf,int frame) {
        return (buf[2*frame]&255)|(buf[2*frame+1]<<8);
    }
    private static void put(byte[] buf,int frame,double value) {
        int x=(int)Math.round(value);
        buf[2*frame]=(byte)x;
        buf[2*frame+1]=(byte)(x>>8);
    }
    private static byte[] tone(int rate,double hz,double amplitude) {
        byte[] x=new byte[rate*2];
        for(int i=0;i<rate;i++) put(x,i,amplitude*Math.sin(2*Math.PI*hz*i/rate));
        return x;
    }
    private static double rms(byte[] x,int start,int end) {
        double total=0;
        for(int j=start;j<end;j++) {
            int v=sample(x,j); total+=(double)v*v;
        }
        return Math.sqrt(total/(end-start));
    }
    private static double amplitude(byte[] x,int rate,int hz) {
        double real=0,imag=0;
        for(int i=rate/2;i<rate;i++){
            double angle=2*Math.PI*i*hz/rate;
            real+=sample(x,i)*Math.cos(angle);
            imag+=sample(x,i)*Math.sin(angle);
        }
        return Math.hypot(real,imag)*4/rate;
    }
    private static byte[] run(byte[] x,boolean tx,int flags,int strength) {
        byte[] y=x.clone();
        new VoiceStudio(x.length/2,1,tx).process(y,0,y.length,flags,strength,1f);
        return y;
    }
    private static double ratio(byte[] x,boolean tx,int flags,int strength) {
        int r=x.length/2;
        return rms(run(x,tx,flags,strength),r/2,r)/rms(x,r/2,r);
    }

    @Test public void manualGainMatchesOldProcessorEvenOnFullScale() {
        for(int db=-12;db<=6;db++) {
            byte[] x=new byte[65536*2];
            for(int i=0;i<65536;i++) put(x,i,i-32768);
            byte[] y=x.clone();
            float gain=VoicePcm.gain(db);
            new VoicePcm(48000,1).process(x,0,x,0,x.length,gain,false,false);
            new VoiceStudio(48000,1,false).process(y,0,y.length,0,2,gain);
            assertArrayEquals(x,y);
        }
    }
    @Test public void byteExactSplitsCopyRollbackResetAndOffsets(){
        Random r=new Random(818);
        for(int rate:RATES) for(boolean tx:new boolean[]{false,true}) {
            int channels=tx?1:2;
            byte[] data=new byte[16066]; r.nextBytes(data);
            byte[] once=data.clone(), chunks=data.clone();
            VoiceStudio a=new VoiceStudio(rate,channels,tx), b=new VoiceStudio(rate,channels,tx);
            a.process(once,3,16061,ALL,3,1.1f);
            assertArrayEquals(Arrays.copyOf(data,3),Arrays.copyOf(once,3));
            for(int i=16063;i<16066;i++) assertEquals(data[i],once[i]);
            for(int i=3;i<16063;) {
                int n=Math.min(16063-i,2+2*r.nextInt(680));
                a.copyState(b);
                a.process(chunks,i,n,ALL,3,1.1f);
                b.copyState(a);
                a.process(data.clone(),3,100,ALL,3,1.1f);
                i+=n;
            }
            assertArrayEquals(once,chunks);
            b.reset(); b.process(data,3,16061,ALL,3,1.1f);
            assertArrayEquals(once,data);
        }
    }
    @Test public void silentChannelsAndLowNoiseNeverPump() {
        for(int rate:RATES) {
            byte[] x=tone(rate,550,15);
            assertArrayEquals(x,run(x,true,ALL,3));
            byte[] stereo=new byte[rate*4];
            for(int i=0;i<rate;i++) put(stereo,i*2,14000*Math.sin(i*.3));
            VoiceStudio a=new VoiceStudio(rate,2,false);
            a.process(stereo,0,stereo.length,ALL,3,1f);
            for(int i=0;i<rate;i++) assertEquals(0,sample(stereo,i*2+1));
            Arrays.fill(stereo,(byte)0);
            a.process(stereo,0,stereo.length,ALL,3,1f);
            assertEquals(0,rms(stereo,rate/2,rate*2),0.0);
        }
    }
    @Test public void noLevelPumpOnBroadbandHiss() {
        Random noise=new Random(0x716);
        for(int rate:RATES) {
            byte[] raw=new byte[rate*2];
            for(int i=0;i<rate;i++) put(raw,i,noise.nextGaussian()*840);
            double factor=ratio(raw,false,LEVEL,2);
            assertTrue("hiss ratio at "+rate+" Hz: "+factor,factor<=1.02);
        }
    }
    @Test public void controlledToneResponseAtMultipleRates() {
        for(int rate:RATES) {
            double quiet=ratio(tone(rate,750,1000),false,LEVEL,2);
            double loud=ratio(tone(rate,750,17000),false,LEVEL,2);
            double wind=ratio(tone(rate,42,5000),true,WIND,2);
            double sibilance=ratio(tone(rate,Math.min(5550,rate*.38),6000),false,SIBILANCE,2);
            double body=ratio(tone(rate,320,4000),false,MUD,2);
            double presence=ratio(tone(rate,1300,4000),false,AUTO_EQ,2);
            System.out.printf(java.util.Locale.ROOT,
                    "PCM %d Hz amplitude ratios / small %.3f loud %.3f rumble %.3f hiss %.3f body %.3f presence %.3f%n",
                    rate,quiet,loud,wind,sibilance,body,presence);
            assertTrue(quiet>1.11 && quiet<1.46);
            assertTrue(loud>.5 && loud<.9);
            assertTrue(wind<.50);
            assertTrue(sibilance<.8);
            assertTrue(body<.93);
            assertTrue(presence>1.015);
            byte[] normal=tone(rate,750,3200);
            assertEquals(1,ratio(normal,false,LEVEL,3),.01);
            assertTrue(ratio(normal,true,WIND,3)>.98);
        }
    }
    @Test public void cutsBreathAndProtectsOnsetsAndTails(){
        byte[] hiss=tone(48000,5400,550);
        assertTrue(ratio(hiss,true,BREATH,3)<.82);
        assertTrue(ratio(hiss,true,BREATH|NATURAL,3)>ratio(hiss,true,BREATH,3));
        int r=16000;
        byte[] utterance=tone(r,500,7600);
        for(int i=r/2;i<r;i++) put(utterance,i,sample(utterance,i)*.085);
        byte[] normal=run(utterance,true,ROOM,3);
        byte[] edges=run(utterance,true,ROOM|EDGES,3);
        assertEquals(rms(utterance,0,640),rms(normal,0,640),.001);
        assertTrue(rms(normal,9000,9300)<rms(edges,9000,9300)*.94);
        assertTrue(rms(edges,10500,10800)<rms(utterance,10500,10800)*.90);
    }
    @Test public void optionalHarmonicsAreBoundedAndRestrictedToWideRateRx(){
        for(int rate:RATES) {
            byte[] x=tone(rate,2270,5000);
            byte[] y=run(x,false,AIR,3);
            assertArrayEquals(x,run(x,true,AIR,3));
            if(rate<16000){assertArrayEquals(x,y);continue;}
            double harmonic=amplitude(y,rate,4540);
            assertTrue("harmonic amplitude at "+rate+" Hz: "+harmonic,harmonic>8 && harmonic<450);
            assertEquals(5000,amplitude(y,rate,2270),20);
        }
    }
    @Test public void togglesDoNotLeakOldAudio(){
        VoiceStudio proc=new VoiceStudio(48000,1,false);
        byte[] voice=tone(48000,2270,10000);
        proc.process(voice,0,voice.length,ALL,2,1f);
        byte[] plain=tone(48000,510,1300),original=plain.clone();
        proc.process(plain,0,plain.length,PEAK|ENV|RXAI,2,1f);
        assertArrayEquals(original,plain);
        Arrays.fill(plain,(byte)0);
        proc.process(plain,0,plain.length,ALL,2,1f);
        assertEquals(0,rms(plain,0,48000),0.0);
    }
    @Test public void strengthIncreasesGraduallyAndPeakIsSoft(){
        byte[] x=tone(48000,580,1000);
        double light=ratio(x,true,LEVEL,1), high=ratio(x,true,LEVEL,2), max=ratio(x,true,LEVEL,3);
        assertTrue(light>1 && light<high && high<max);
        byte[] same=new byte[2];
        put(same,0,32767);
        new VoiceStudio(16000,1,false).process(same,0,2,PEAK,2,1f);
        assertEquals(VoicePcm.limited(32767),sample(same,0));
    }
}

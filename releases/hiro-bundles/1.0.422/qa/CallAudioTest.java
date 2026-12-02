package app.zipper.knot;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.SeekBar;
import android.view.View;
import android.view.ViewGroup;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35,manifest=Config.NONE)
public class CallAudioTest {
    private static byte[] tone(double hz,int amplitude,int size) {
        byte[] out=new byte[size*2];
        for(int i=0;i<size;i++) {
            int value=(int)Math.round(amplitude*Math.sin(2*Math.PI*hz*i/16000));
            out[i*2]=(byte)value;out[i*2+1]=(byte)(value>>8);
        }
        return out;
    }
    private static double rms(byte[] in){
        double sum=0;
        for(int i=0;i+1<in.length;i+=2){int v=(in[i]&255)|(in[i+1]<<8);sum+=(double)v*v;}
        return Math.sqrt(sum/(in.length/2));
    }
    @Test public void baselineAndIndependentGain(){
        byte[] x=tone(1000,4000,801), y=new byte[x.length];
        VoicePcm p=new VoicePcm(16000,1);
        p.process(x,0,y,0,x.length,1,false,false);assertArrayEquals(x,y);
        for(int db=-12;db<=6;db++){
            p.process(x,0,y,0,x.length,VoicePcm.gain(db),false,false);
            assertEquals(db,20*Math.log10(rms(y)/rms(x)),0.02);
        }
        assertEquals(6,VoicePcm.bound(12));assertEquals(-12,VoicePcm.bound(-22));
    }
    @Test public void softKneeMonotonicAndNeverWraps(){
        int last=0;
        for(int i=0;i<=65536;i++){
            int v=VoicePcm.limited(i);
            assertTrue(v>=last && v<=32767);
            assertEquals(-v,VoicePcm.limited(-i),1);
            last=v;
        }
    }
    @Test public void voicePresenceAndLowNoise(){
        double[] ratio=new double[2];
        for(int i=0;i<2;i++){
            byte[] x=tone(i==0?100:2200,4000,10000),y=x.clone();
            new VoicePcm(16000,1).process(x,0,y,0,y.length,1,true,false);
            ratio[i]=rms(y)/rms(x);
        }
        assertTrue(ratio[0]<0.94 && ratio[1]>1.10);
        byte[] quiet=tone(800,55,4000), out=quiet.clone();
        new VoicePcm(16000,1).process(quiet,0,out,0,out.length,1,false,true);
        assertTrue(rms(out)<rms(quiet)*0.6);
    }
    @Test public void profilesSurviveReopenAndSeparatePeer(){
        Context c=RuntimeEnvironment.getApplication();
        SharedPreferences prefs=c.getSharedPreferences("test_audio",0);prefs.edit().clear().commit();
        String peer="u"+"1".repeat(32), other="u"+"2".repeat(32);
        CallProfile p=new CallProfile(prefs,peer);
        p.select("speaker","Speaker",true);p.tx=2;p.rx=5;p.trim=4;p.noiseMode=CallProfile.NoiseMode.DEVICE;p.echo=p.clarity=true;p.save();
        assertTrue(p.tuning.cancel);assertEquals(VoicePcm.gain(6),p.tuning.receive,0.001);
        p.select("earpiece","Earpiece",false);assertEquals(0,p.tx);assertFalse(p.tuning.cancel);
        assertEquals(4,p.trim);
        CallProfile reopened=new CallProfile(prefs,peer);reopened.select("speaker","Speaker",true);
        assertEquals(2,reopened.tx);assertEquals(CallProfile.NoiseMode.DEVICE,reopened.tuning.noiseMode);
        CallProfile second=new CallProfile(prefs,other);second.select("speaker","Speaker",true);
        assertEquals(0,second.trim);assertEquals(5,second.rx);
        assertFalse(prefs.getAll().keySet().toString().contains(peer));
        assertNull(new CallProfile(prefs,"").peer);
    }
    @Test public void partialWritesDoNotModifyCallerOrDoubleFilter() throws Throwable {
        AudioTrack a=new AudioTrack(AudioManager.STREAM_VOICE_CALL,16000,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT,4096,AudioTrack.MODE_STREAM);
        VoiceEndpoint ep=VoiceEndpoint.from(a); assertNotNull(ep);
        byte[] x=tone(2200,10000,163), original=x.clone(), expected=new byte[x.length];
        CallProfile.Tuning t=new CallProfile.Tuning(-4,3,CallProfile.NoiseMode.OFF,true,false);
        new VoicePcm(16000,1).process(x,0,expected,0,x.length,t.receive,true,false);
        byte[] actual=new byte[x.length];
        for (int start=0;start<x.length;){
            final int offset=start, count=x.length-start;
            XposedInterface.Chain chain=(XposedInterface.Chain)Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{XposedInterface.Chain.class},(proxy,method,args)->{
                if(method.getName().equals("getArg"))return new Object[]{x,offset,count}[(int)args[0]];
                Object[] request=(Object[])args[0];int accepted=Math.min(32,(int)request[2]);
                System.arraycopy(request[0],(int)request[1],actual,offset,accepted);return accepted;
            });
            start+=(int)ep.playback(chain,t);
        }
        assertArrayEquals(original,x);assertArrayEquals(expected,actual);
        a.release();
    }
    private static <T> List<T> views(View v,Class<T> type) {
        List<T> matches=new ArrayList<>(); if(type.isInstance(v))matches.add(type.cast(v));
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)matches.addAll(views(g.getChildAt(i),type));}
        return matches;
    }
    @Test public void incallPanelControlsAndTeardown(){
        Activity a=Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root=new FrameLayout(a);a.setContentView(root);
        CallAudioSession s=new CallAudioSession(a,new Object(),"u"+"d".repeat(32));
        CallAudioPanel.add(root,s); ((Button)root.getChildAt(0)).performClick();
        AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();assertTrue(d.isShowing());
        View decor=d.getWindow().getDecorView();assertEquals(3,views(decor,SeekBar.class).size());
        for(SeekBar b:views(decor,SeekBar.class))assertEquals(18,b.getMax());
        List<android.widget.RadioButton> modes=views(decor,android.widget.RadioButton.class);
        assertEquals(3,modes.size());
        for(int i:new int[]{1,2,0}) {
            modes.get(i).performClick();
            assertEquals(new CallProfile.NoiseMode[]{CallProfile.NoiseMode.RNNOISE,CallProfile.NoiseMode.DEVICE,CallProfile.NoiseMode.OFF}[i],s.profile.noiseMode);
        }
        List<CheckBox> boxes=views(decor,CheckBox.class);assertEquals(2,boxes.size());
        boxes.get(0).performClick();assertTrue(s.profile.clarity);
        s.profile.tx=-6;s.profile.rx=6;s.profile.trim=3;
        for(Button b:views(decor,Button.class))if(b.getText().toString().startsWith("音量を標準"))b.performClick();
        assertEquals(0,s.profile.tx);assertEquals(0,s.profile.rx);assertEquals(0,s.profile.trim);
        s.close();s.refresh();assertFalse(d.isShowing());assertNull(s.updateUi);
    }
}

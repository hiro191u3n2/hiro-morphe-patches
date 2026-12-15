package app.zipper.knot;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static app.zipper.knot.StudioFlags.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=37,manifest=Config.NONE)
public class StudioPanelTest {
    private SharedPreferences prefs() {
        SharedPreferences p=RuntimeEnvironment.getApplication().getSharedPreferences("studioTest",0);
        p.edit().clear().commit();return p;
    }
    @Test public void migrationBoundariesAndCustomReturn(){
        SharedPreferences storage=prefs();
        storage.edit().putInt("speaker.tx",-5).putString("speaker.noiseMode","off")
                .putBoolean("speaker.clarity",true).putBoolean("speaker.echo",true).commit();
        CallProfile p=new CallProfile(storage,null);
        p.select("speaker","S",true);
        assertEquals(CallProfile.CUSTOM,p.preset);
        assertEquals(0,p.tuning.rxFlags);assertEquals(0,p.tuning.txFlags);
        assertTrue(p.tuning.clear && p.tuning.cancel);assertEquals(-5,p.tx);
        p.choose(CallProfile.HIGH);p.save();
        assertFalse(p.tuning.clear);assertTrue((p.tuning.rxFlags&RXAI)!=0);
        assertEquals(CallProfile.NoiseMode.RNNOISE,p.tuning.noiseMode);
        p.choose(CallProfile.CUSTOM);p.save();
        assertEquals(CallProfile.NoiseMode.OFF,p.tuning.noiseMode);
        assertTrue(p.tuning.clear && p.tuning.cancel);
        p.select("wired","W",false);
        assertEquals(CallProfile.HIGH,p.preset);assertFalse(storage.contains("wired.custom.preset"));
        assertTrue((p.tuning.txFlags&TXAI)!=0 && (p.tuning.rxFlags&RXAI)!=0);
        assertEquals(0,p.tx);assertFalse(p.tuning.cancel);
        p.toggle(false,AIR,true);p.toggle(true,BREATH,true);p.metrics=true;p.save();
        p=new CallProfile(storage,null);p.select("wired","W",false);
        assertTrue(p.metrics);assertTrue((p.tuning.rxFlags&AIR)!=0 && (p.tuning.txFlags&BREATH)!=0);
        p.select("speaker","S",true);assertEquals(0,p.tuning.rxFlags);assertFalse(p.metrics);
    }
    @Test public void presetsTemporaryBypassAndLowLatency(){
        SharedPreferences storage=prefs();
        CallProfile p=new CallProfile(storage,null);
        for(int index=0;index<4;index++){
            p.choose(index);p.save();assertEquals(index,p.preset);
            assertEquals(0,p.tuning.rxFlags&AIR);assertEquals(0,p.tuning.txFlags&AIR);
            assertEquals(index==0?1:index==1?2:3,p.tuning.strength);
        }
        p.tx=4;p.rx=-3;p.toggle(true,LITE,true);p.save();
        assertEquals(CallProfile.NoiseMode.OFF,p.tuning.noiseMode);
        assertEquals(0,p.tuning.rxFlags&RXAI);assertEquals(0,p.tuning.txFlags&TXAI);
        assertTrue((p.tuning.txFlags&WIND)!=0);
        p.toggle(true,LITE,false);p.save();
        assertEquals(CallProfile.NoiseMode.RNNOISE,p.tuning.noiseMode);assertTrue((p.tuning.rxFlags&RXAI)!=0);
        p.bypass=true;p.save();
        assertEquals(0,p.tuning.rxFlags|p.tuning.txFlags);assertEquals(1f,p.tuning.receive,0);
        assertEquals(1f,p.tuning.send,0);assertFalse(p.tuning.clear || p.tuning.cancel);
        p=new CallProfile(storage,null);assertFalse(p.bypass);
        assertEquals(VoicePcm.gain(4),p.tuning.send,0);assertEquals(VoicePcm.gain(-3),p.tuning.receive,0);
    }
    private static <T> List<T> views(View v, Class<T> cls) {
        List<T> result=new ArrayList<>();if(cls.isInstance(v))result.add(cls.cast(v));
        if(v instanceof ViewGroup){
            ViewGroup parent=(ViewGroup)v;
            for(int i=0;i<parent.getChildCount();i++)result.addAll(views(parent.getChildAt(i),cls));
        }
        return result;
    }
    @Test public void controlsAndDismiss(){
        Activity activity=Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root=new FrameLayout(activity);activity.setContentView(root);
        CallAudioSession session=new CallAudioSession(activity,new Object(),null);
        CallAudioPanel.add(root,session);root.getChildAt(0).performClick();
        AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();assertTrue(dialog.isShowing());
        View d=dialog.getWindow().getDecorView();CallProfile p=session.profile;
        List<Spinner> options=views(d,Spinner.class);
        assertEquals(2,options.size());assertEquals(6,options.get(0).getCount());
        assertEquals(4,options.get(1).getCount());
        assertEquals(p.preset,options.get(0).getSelectedItemPosition());
        for(int index:new int[]{2,0,3,5,1}) {
            options.get(0).setSelection(index);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals(index,p.preset);
            if(index==5) {
                assertEquals(4,p.strength);
                assertEquals(3,options.get(1).getSelectedItemPosition());
                assertTrue((p.rxFlags&AIR)!=0);
            }
        }
        List<Switch> switches=views(d,Switch.class);
        assertEquals(25,switches.size());
        switches.get(0).performClick();assertTrue(p.bypass);
        switches.get(0).performClick();assertFalse(p.bypass);
        switches.get(1).performClick();assertEquals(0,p.tuning.rxFlags&RXAI);
        assertFalse(switches.get(3).isEnabled());
        switches.get(1).performClick();assertTrue(switches.get(3).isEnabled());
        switches.get(2).performClick();assertTrue(p.metrics);
        switches.get(3).performClick();assertEquals(0,p.tuning.rxFlags&RXAI);
        assertTrue((p.tuning.txFlags&TXAI)!=0);
        List<CheckBox> checks=views(d,CheckBox.class);checks.get(0).performClick();
        assertTrue(p.tuning.clear);assertEquals(0,p.tuning.rxFlags&(MUD|AUTO_EQ));
        switches.get(4).performClick();assertFalse(p.tuning.clear);
        session.close();session.refresh();assertFalse(dialog.isShowing());assertNull(session.updateUi);
    }
    @Test public void focusRoundTripKeepsManualGainAndOldCustom(){
        SharedPreferences storage=prefs();
        CallProfile p=new CallProfile(storage,null); p.select("speaker","S",true);
        p.choose(CallProfile.MAX);
        p.toggle(false,AIR,false);p.tx=6;p.rx=3;p.echo=true;p.metrics=true;p.save();
        int oldTx=p.txFlags,oldRx=p.rxFlags;
        assertEquals(CallProfile.CUSTOM,p.preset);
        p.choose(CallProfile.FOCUS);p.save();
        p=new CallProfile(storage,null);p.select("speaker","S",true);
        assertEquals(CallProfile.FOCUS,p.preset);
        assertEquals(4,p.strength);assertEquals(6,p.tx);assertEquals(3,p.rx);
        assertTrue(p.tuning.cancel && p.metrics);
        assertEquals(oldTx,p.txFlags);assertEquals(oldRx|AIR,p.rxFlags);
        p.bypass=true;p.save();
        assertEquals(0,p.tuning.rxFlags|p.tuning.txFlags);
        assertEquals(1f,p.tuning.receive,0);assertEquals(1f,p.tuning.send,0);
        p.bypass=false;p.save();
        assertEquals(4,p.tuning.strength);
        p.select("earpiece","E",false);assertEquals(CallProfile.HIGH,p.preset);
        p.select("speaker","S",true);assertEquals(4,p.strength);
        p.choose(CallProfile.CUSTOM);p.save();
        assertEquals(3,p.strength);assertEquals(oldRx,p.rxFlags);assertEquals(oldTx,p.txFlags);
        p.strength=4;p.save();
        p=new CallProfile(storage,null);p.select("speaker","S",true);
        assertEquals(4,p.strength);assertEquals(oldRx,p.rxFlags);
    }
}

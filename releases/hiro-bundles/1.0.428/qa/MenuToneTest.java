package app.zipper.knot;
import android.os.Looper;
import android.os.Handler;
import android.media.ToneGenerator;
import android.media.AudioManager;
import java.text.SimpleDateFormat;
import java.util.*;
import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, manifest=Config.NONE,shadows=MenuToneTest.LocalTone.class)
public class MenuToneTest {
    private static String time(long when){return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.getDefault()).format(new Date(when));}
    private static void message(String room,String id,String reader,String stamp) throws Exception {
        JSONObject rooms=SettingsStore.history.getJSONObject("c");
        if(!rooms.has(room))rooms.put(room,new JSONObject().put("m",new JSONObject()));
        rooms.getJSONObject(room).getJSONObject("m").put(id,new JSONObject().put("ct",stamp)
                    .put("r",new JSONObject().put(reader,new JSONObject().put("t",stamp))));
    }
    @Before public void reset() throws Exception {
        ReceiptMenu.clear();
        SettingsStore.history=new JSONObject().put("c",new JSONObject());
    }
    @Test public void selectedMessageOnly() throws Exception {
        String stamp=time(System.currentTimeMillis()-300000);
        message("uA","100","uA",stamp);
        ReceiptMenu.select("uA","100"); assertEquals("既読 "+stamp.substring(11,16),ReceiptMenu.label());
        ReceiptMenu.select("uA","101"); assertEquals("記録なし",ReceiptMenu.label());
        ReceiptMenu.select("uB","100"); assertEquals("記録なし",ReceiptMenu.label());
        ReceiptMenu.select("cGroup","100"); assertEquals("既読時刻を確認",ReceiptMenu.label());
        ReceiptMenu.select("rGroup","200"); assertEquals("既読時刻を確認",ReceiptMenu.label());
    }
    @Test public void expiredAndUnknown() throws Exception {
        message("uA","100","uA",time(System.currentTimeMillis()-TimeUnit.DAYS.toMillis(5)-1000));
        ReceiptMenu.select("uA","100"); assertEquals("記録なし",ReceiptMenu.label());
        assertFalse(SettingsStore.history.getJSONObject("c").has("uA"));
        ReceiptMenu.clear(); assertEquals("既読時刻を確認",ReceiptMenu.label());
    }
    @Test public void disconnectedOnceAndNeverConnected() {
        CallEndTone.State s=new CallEndTone.State();
        assertFalse(s.update(false,true)); assertFalse(s.update(false,false)); assertFalse(s.update(false,true));
        assertFalse(s.update(true,false)); assertFalse(s.update(true,false)); assertFalse(s.update(false,false));
        assertFalse(s.update(true,false)); assertTrue(s.update(false,true)); assertFalse(s.update(false,true));
        assertFalse(s.update(true,false)); assertTrue(s.update(false,true));
    }
    @Implements(ToneGenerator.class) public static class LocalTone {
        static int stream, volume, tone, duration, releases;
        @Implementation protected void __constructor__(int audioStreamType,int vol){stream=audioStreamType; volume=vol;}
        @Implementation protected boolean startTone(int id,int ms){tone=id;duration=ms;return true;}
        @Implementation protected void release(){releases++;}
    }
    @Test public void shortLocalToneReleasesOutput() throws Exception {
        Method play=CallEndTone.class.getDeclaredMethod("play",Handler.class);play.setAccessible(true);
        LocalTone.releases=0;
        play.invoke(null,new Handler(Looper.getMainLooper()));
        assertEquals(AudioManager.STREAM_VOICE_CALL,LocalTone.stream);assertEquals(55,LocalTone.volume);
        assertEquals(ToneGenerator.TONE_PROP_ACK,LocalTone.tone);assertEquals(150,LocalTone.duration);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(350,TimeUnit.MILLISECONDS);
        assertEquals(1,LocalTone.releases);
    }
}

package app.zipper.knot;
import android.app.Activity;
import android.content.Context;
import android.view.*;
import android.widget.*;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,manifest=Config.NONE)
public class ReceiptTest {
    private Activity a;
    private long now,cut;
    @Before public void setup() {
        a=Robolectric.buildActivity(Activity.class).setup().get();
        SettingsStore.ctx=a.getApplicationContext();
        now=System.currentTimeMillis()/1000*1000;
        cut=now-ReceiptRetention.WINDOW;
    }
    private static String date(long t) {return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.getDefault()).format(new Date(t));}
    private static JSONObject reader(long t)throws Exception{return new JSONObject().put("t",date(t)).put("n","reader");}
    private static JSONObject msg(JSONObject readers,long t)throws Exception{return new JSONObject().put("ct",date(t)).put("c","test").put("r",readers);}
    private static JSONObject room(JSONObject messages)throws Exception{return new JSONObject().put("m",messages);}
    @Test public void expiresIndividualReadersAndLegacyRooms()throws Exception {
        JSONObject reads=new JSONObject().put("past",reader(cut)).put("current",reader(cut+1000));
        JSONObject live=room(new JSONObject().put("1",msg(reads,cut-1234000)).put("2",msg(new JSONObject(),now)));
        live.put("rh",new JSONObject().put("past","1").put("current","1"));
        JSONObject expired=room(new JSONObject().put("4",msg(new JSONObject().put("a",reader(cut-1000)),cut-6000)));
        JSONObject rooms=new JSONObject().put("keep",live).put("drop",expired);
        JSONObject root=new JSONObject().put("c",rooms);
        ReceiptRetention.Result result=ReceiptRetention.prune(root,now);
        assertTrue(result.changed);assertEquals(cut+1000+ReceiptRetention.WINDOW,result.next);
        assertFalse(rooms.has("drop"));assertFalse(reads.has("past"));assertTrue(reads.has("current"));
        assertTrue(live.getJSONObject("rh").has("past"));
        assertTrue(ReceiptRetention.mark(live,"past",now,2));
        assertFalse(reads.has("past"));assertTrue(live.getJSONObject("m").getJSONObject("2").getJSONObject("r").has("past"));
        assertFalse(ReceiptRetention.prune(root,now).changed);
        assertTrue(ReceiptRetention.prune(root,now+1000).changed);
        assertFalse(live.getJSONObject("m").has("1"));assertTrue(live.getJSONObject("m").has("2"));
    }
    @Test public void migratesOldFileOnceAndRejectsOldReplay()throws Exception {
        JSONObject rooms=new JSONObject().put("old",room(new JSONObject().put("1",msg(new JSONObject().put("x",reader(cut-1000)),cut-1000))));
        SettingsStore.history=new JSONObject().put("c",rooms); SettingsStore.saves=0;
        assertSame(SettingsStore.history,ReceiptRetention.read());
        assertEquals(1,SettingsStore.saves);assertEquals(0,rooms.length());
        ReceiptRetention.read();assertEquals(1,SettingsStore.saves);
        assertFalse(ReceiptRetention.accept(cut-1000));assertTrue(ReceiptRetention.accept(now));
    }
    @Test public void persistsFirstObservedRangeAndExpiresWithoutReattribution() {
        try(IncomingReceipts data=new IncomingReceipts(a)) {
            data.record("a","one",10,now,now-900);
            assertEquals(now,data.lookup("a","one",10,0,now));
            assertEquals(0,data.lookup("a","one",8,now-1000,now));
            assertEquals(now,data.lookup("a","one",9,now-100,now));
            data.record("a","one",15,now+3000,now);
            data.record("a","one",15,now+6000,now);
            data.record("a","one",12,now+7000,now);
        }
        try(IncomingReceipts data=new IncomingReceipts(a)) {
            assertEquals(now+3000,data.lookup("a","one",12,0,now+8000));
            assertEquals(0,data.lookup("b","one",12,0,now+8000));
            assertEquals(0,data.lookup("a","two",12,0,now+8000));
            assertEquals(0,data.lookup("a","one",16,0,now+8000));
            long expiry=now+ReceiptRetention.WINDOW;
            assertEquals(0,data.lookup("a","one",10,0,expiry));
            data.expire(expiry);
            assertEquals(0,data.lookup("a","one",10,0,expiry));
            assertEquals(now+3000,data.lookup("a","one",11,0,expiry));
            data.clear("a","one");assertEquals(0,data.lookup("a","one",12,0,expiry));
        }
    }
    private MotionEvent touch(int action,int x,int y,int elapsed) {
        return MotionEvent.obtain(100,100+elapsed,action,x,y,0);
    }
    private static Field field(String name)throws Exception {Field f=ReceiptTap.class.getDeclaredField(name);f.setAccessible(true);return f;}
    @SuppressWarnings("unchecked")
    @Test public void tapKeepsSameMessageAndRejectsScrollLongPressAndRecycling()throws Exception {
        FrameLayout frame=new FrameLayout(a);View bubble=new View(a);frame.addView(bubble,new FrameLayout.LayoutParams(120,90));
        a.setContentView(frame);a.getWindow().getDecorView().measure(1073742304,1073742544);a.getWindow().getDecorView().layout(0,0,480,720);
        int[] xy=new int[2];bubble.getLocationOnScreen(xy);int x=xy[0]+20,y=xy[1]+15;
        Map<View,ReceiptTap.Row> map=(Map<View,ReceiptTap.Row>)field("rows").get(null);
        ReceiptTap.Row row=new ReceiptTap.Row("one",11,bubble);
        map.put(frame,row);
        assertNull(ReceiptTap.gesture(a,touch(0,x,y,0)));assertSame(row,ReceiptTap.gesture(a,touch(1,x,y,50)));
        ReceiptTap.gesture(a,touch(0,x,y,0));ReceiptTap.gesture(a,touch(2,x+90,y,10));assertNull(ReceiptTap.gesture(a,touch(1,x,y,60)));
        ReceiptTap.gesture(a,touch(0,x,y,0));assertNull(ReceiptTap.gesture(a,touch(1,x,y,1500)));
        ReceiptTap.gesture(a,touch(0,x,y,0));ReceiptTap.gesture(a,touch(3,x,y,1));assertNull(ReceiptTap.gesture(a,touch(1,x,y,60)));
        ReceiptTap.gesture(a,touch(0,x,y,0));map.put(frame,new ReceiptTap.Row("one",12,bubble));assertNull(ReceiptTap.gesture(a,touch(1,x,y,50)));
        assertNull(ReceiptTap.gesture(a,touch(0,x+180,y,0)));assertNull(ReceiptTap.gesture(a,touch(1,x+180,y,50)));
    }
    private static XposedInterface.Chain chain(Object... args) {
        return (XposedInterface.Chain) Proxy.newProxyInstance(ReceiptTest.class.getClassLoader(), new Class[]{XposedInterface.Chain.class},
                (proxy,method,params) -> method.getName().equals("getArgs") ? Arrays.asList(args) : null);
    }
    private static void flush()throws Exception {
        ((ScheduledExecutorService)field("io").get(null)).submit(()->{}).get(5,TimeUnit.SECONDS);
        ShadowLooper.idleMainLooper();
    }
    private void show(String room,long id)throws Exception {
        Method show=ReceiptTap.class.getDeclaredMethod("show",Activity.class,ReceiptTap.Row.class);show.setAccessible(true);
        show.invoke(null,a,new ReceiptTap.Row(room,id,new View(a)));flush();
    }
    @Test public void receiptToToastAndClear()throws Exception {
        field("started").setLong(null,now);field("listening").setBoolean(null,true);
        SettingsStore.enabled=true;
        ReceiptTap.sent(chain(1,"room","23"));flush();show("room",23);
        assertTrue(ShadowToast.getTextOfLatestToast().startsWith("自分の既読時刻"));
        SettingsStore.enabled=false;ReceiptTap.sent(chain(1,"room","24"));flush();show("room",24);
        assertTrue(ShadowToast.getTextOfLatestToast().contains("記録されていません"));
        SettingsStore.enabled=true;ReceiptTap.clear("room");flush();show("room",23);
        assertTrue(ShadowToast.getTextOfLatestToast().contains("記録されていません"));
    }
}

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
public class OutgoingReceiptTest {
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
    private MotionEvent touch(int action,int x,int y,int elapsed){return MotionEvent.obtain(100,100+elapsed,action,x,y,0);}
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
    @Test public void onlyOwnBubblesAreRegisteredAndRecycledIncomingIsRemoved() throws Exception {
        FrameLayout root=new FrameLayout(a);
        View bubble=new View(a); bubble.setId(1234);root.addView(bubble);
        field("bubbleIds").set(null,new int[]{1234});field("gridCells").set(null,new int[0]);
        LineVersion.Config.Unsend cfg=new LineVersion.Config.Unsend();
        cfg.methodGetItemView="view";cfg.methodGetCommonData="common";cfg.chatMessageIdField="serverId";
        class Holder {public View view(){return root;}}
        bg1.c model=new bg1.c();
        model.a="u_peer";model.serverId="100";
        class Item {public Object common(){return model;}}
        Holder holder=new Holder();Item item=new Item();
        XposedInterface.Chain chain=(XposedInterface.Chain)Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{XposedInterface.Chain.class},
                (proxy,method,args)->method.getName().equals("getThisObject")?holder:method.getName().equals("getArg")?item:null);
        Method bind=ReceiptTap.class.getDeclaredMethod("bindRow",XposedInterface.Chain.class,LineVersion.Config.Unsend.class);bind.setAccessible(true);
        Map<?,?> rows=(Map<?,?>)field("rows").get(null);
        model.m=false;bind.invoke(null,chain,cfg);ReceiptTap.Row row=(ReceiptTap.Row)rows.get(root);
        assertEquals("u_peer",row.room);assertEquals(100,row.id);
        model.m=true;bind.invoke(null,chain,cfg);assertFalse(rows.containsKey(root));
        model.m=null;bind.invoke(null,chain,cfg);assertFalse(rows.containsKey(root));
        model.m=false;model.a="m_openchat";bind.invoke(null,chain,cfg);assertFalse(rows.containsKey(root));
    }
    @Test public void retiresOnlyExpiredOwnReceiptCacheEntries() throws Exception {
        java.io.File dbFile=new java.io.File(a.getNoBackupFilesDir(),"knot_local_receipts_v1.db");
        Method expire=ReceiptTap.class.getDeclaredMethod("expireOldCache",Context.class,long.class);expire.setAccessible(true);
        expire.invoke(null,a,now);assertFalse(dbFile.exists());
        try(android.database.sqlite.SQLiteDatabase db=android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile,null)){
            db.execSQL("CREATE TABLE receipts(observed INTEGER)");db.execSQL("INSERT INTO receipts VALUES(?),(?)",new Object[]{cut,now-100});
        }
        expire.invoke(null,a,now);
        try(android.database.sqlite.SQLiteDatabase db=android.database.sqlite.SQLiteDatabase.openDatabase(dbFile.getPath(),null,0)){
            assertEquals(1,android.database.DatabaseUtils.queryNumEntries(db,"receipts"));
        }
        expire.invoke(null,a,now+ReceiptRetention.WINDOW);assertFalse(dbFile.exists());
    }
}

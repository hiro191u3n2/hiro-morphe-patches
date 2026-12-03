package app.zipper.knot;
import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Looper;
import android.os.Vibrator;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;
import jp.naver.line.android.activity.chathistory.ChatHistoryActivity;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,manifest=Config.NONE)
public class RoomCallTest {
    static final String CARD="hiro_room_recipient_card";
    public static final class Header extends TextView {
        public Header(Context context){super(context);}
        public String getTitleString(){return getText().toString();}
    }
    RoomRecipient callback; ChatHistoryActivity room; FrameLayout root; Header header;
    private static void advance(int ms){ShadowLooper.idleMainLooper(ms,TimeUnit.MILLISECONDS);}
    @Before public void setup(){
        room=Robolectric.buildActivity(ChatHistoryActivity.class).setup().get();
        SettingsStore.context=room.getApplicationContext(); Main.options=new KnotConfig();
        callback=new RoomRecipient(); root=room.findViewById(android.R.id.content);
        header=new Header(room);header.setId(ChatHistoryActivity.HEADER);header.setText("佐藤 美咲");
        root.addView(header,new FrameLayout.LayoutParams(240,60));
        root.measure(View.MeasureSpec.makeMeasureSpec(900,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1800,View.MeasureSpec.EXACTLY));
        root.layout(0,0,900,1800);
    }
    private LinearLayout card(){return (LinearLayout)root.getChildAt(root.getChildCount()-1);}
    @Test public void sameRoomReopensAndToggleDisables(){
        int before=root.getChildCount();callback.onActivityResumed(room);advance(5);
        assertEquals(before+1,root.getChildCount());LinearLayout c=card();
        assertEquals("佐藤 美咲",((TextView)c.getChildAt(1)).getText().toString());
        int color=((GradientDrawable)c.getBackground()).getColor().getDefaultColor();
        assertTrue((color>>>24)>0 && (color>>>24)<255);
        assertFalse(c.dispatchTouchEvent(MotionEvent.obtain(0,0,MotionEvent.ACTION_DOWN,10,10,0)));
        callback.onActivityPaused(room);assertEquals(before,root.getChildCount());
        callback.onActivityResumed(room);advance(10);assertEquals(before+1,root.getChildCount());
        advance(1750);assertEquals(before,root.getChildCount());
        Main.options.find(CARD).enabled=false;callback.onActivityResumed(room);advance(10);
        assertEquals(before,root.getChildCount());
    }
    @Test public void lateNameAndFastSwitch(){
        int before=root.getChildCount();header.setText("");callback.onActivityResumed(room);advance(60);
        assertEquals(before,root.getChildCount());callback.onActivityPaused(room);header.setText("新しい相手");
        callback.onActivityResumed(room);advance(100);
        assertEquals(before+1,root.getChildCount());assertEquals("新しい相手",((TextView)card().getChildAt(1)).getText().toString());
        callback.onActivityDestroyed(room);advance(3000);assertEquals(before,root.getChildCount());
    }
    @Test public void separateSwitchesAndLabels(){
        List<KnotConfig.Item> rows=new ArrayList<>();RoomRecipient.register(rows);CallEndTone.register(rows);
        assertEquals(4,rows.size());assertEquals(4,rows.stream().map(i->i.key).distinct().count());
        assertEquals("相手が通話に出た時に振動",CallEndTone.customText(-42911));assertEquals("通話が切れた時に振動",CallEndTone.customText(-42913));
    }
    @Test public void outgoingIncomingMissedAndReconnect(){
        CallVibration e=new CallVibration();
        assertEquals(0,e.update(null,false,false,true,false));assertEquals(0,e.update(null,false,false,false,false));
        assertEquals(0,e.update(null,false,false,true,false));
        assertEquals(1,e.update("a",true,true,false,true));assertEquals(0,e.update("a",true,true,false,true));
        assertEquals(0,e.update(null,false,false,false,false));assertEquals(0,e.update("a",true,true,false,true));
        assertEquals(2,e.update(null,false,false,true,false));assertEquals(0,e.update(null,false,false,true,false));
        assertEquals(0,e.update("b",true,true,false,false));assertEquals(2,e.update(null,false,false,true,false));
        assertEquals(0,e.update("group",false,true,false,false));assertEquals(0,e.update(null,false,false,true,false));
    }
    @Test public void initialReplayAndCallReplacement(){
        CallVibration e=new CallVibration();assertEquals(0,e.update("a",true,true,false,true));
        assertEquals(3,e.update("b",true,true,false,true));assertEquals(2,e.update(null,false,false,true,false));
    }
    @Test public void vibrationPatterns() throws Exception{
        var v=CallEndTone.class.getDeclaredMethod("vibrate",boolean.class);v.setAccessible(true);
        var motor=org.robolectric.Shadows.shadowOf((Vibrator)room.getSystemService(Context.VIBRATOR_SERVICE));motor.setHasVibrator(true);
        v.invoke(null,true);assertTrue(motor.isVibrating());assertEquals(90,motor.getMilliseconds());
        v.invoke(null,false);assertArrayEquals(new long[]{0,65,85,65},motor.getPattern());
    }
}

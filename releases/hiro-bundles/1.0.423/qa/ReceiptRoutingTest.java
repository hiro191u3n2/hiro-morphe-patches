package app.zipper.knot;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import app.zipper.knot.ui.MessageReadSheet;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35,manifest=Config.NONE)
public class ReceiptRoutingTest {
    private final Activity a=Robolectric.buildActivity(Activity.class).setup().get();
    private final Context themed=new ContextWrapper(a);
    private class RoutedGroup extends FrameLayout {
        int cancels;
        RoutedGroup(){super(themed);}
        @Override public boolean dispatchTouchEvent(MotionEvent event) {
            XposedInterface.Chain chain=(XposedInterface.Chain)Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class[]{XposedInterface.Chain.class},(p,m,args)->{
                    switch(m.getName()) {
                        case "getThisObject":return this;
                        case "getArg":return event;
                        case "proceed":
                            MotionEvent e=args==null ? event : (MotionEvent)((Object[])args[0])[0];
                            if(e.getActionMasked()==MotionEvent.ACTION_CANCEL) cancels++;
                            return super.dispatchTouchEvent(e);
                        default:throw new AssertionError(m);
                    }
                });
            try{return (Boolean)ReceiptTap.route(MessageList.class,chain);}
            catch(Throwable t){throw new AssertionError(t);}
        }
    }
    private class MessageList extends RoutedGroup {}
    private FrameLayout screen=new FrameLayout(a);
    private MessageList list=new MessageList();
    private RoutedGroup row=new RoutedGroup();
    private View bubble=new View(themed);
    private Map<View,ReceiptTap.Row> rows;
    private int x,y;
    private static Field field(String n) throws Exception {
        Field f=ReceiptTap.class.getDeclaredField(n);f.setAccessible(true);return f;
    }
    @Before @SuppressWarnings("unchecked") public void setup() throws Exception {
        SettingsStore.ctx=a.getApplicationContext(); SettingsStore.enabled=true;
        MessageReadSheet.calls=0; MessageReadSheet.last=null;
        rows=(Map<View,ReceiptTap.Row>)field("rows").get(null);
        rows.clear();
        list.setClickable(true);
        row.addView(bubble,new FrameLayout.LayoutParams(360,120));
        list.addView(row,new FrameLayout.LayoutParams(400,120));
        screen.addView(list,new FrameLayout.LayoutParams(420,300));
        a.setContentView(screen);
        layout();
        rows.put(row,new ReceiptTap.Row("test",11,bubble));
        int[] pt=new int[2];bubble.getLocationOnScreen(pt);x=pt[0]+45;y=pt[1]+45;
    }
    private void layout() {
        View decor=a.getWindow().getDecorView();
        decor.measure(0x400001e0,0x40000320);decor.layout(0,0,480,800);
    }
    private void send(int type,int dx,int elapsed) {
        MotionEvent e=MotionEvent.obtain(1000,1000+elapsed,type,x+dx,y,0);
        try{a.dispatchTouchEvent(e);}finally{e.recycle();}
    }
    private void tap(int dx){send(0,dx,0);send(1,dx,35);Shadows.shadowOf(Looper.getMainLooper()).idle();}
    @Test public void foregroundButtonsReceiveNativeClicksAboveASentBubble() {
        LinearLayout menu=new LinearLayout(a);
        Button voice=new Button(a),video=new Button(a);int[] clicks={0,0};
        voice.setText("音声通話");video.setText("ビデオ通話");
        voice.setOnClickListener(v->clicks[0]++);video.setOnClickListener(v->clicks[1]++);
        menu.addView(voice,new LinearLayout.LayoutParams(180,120));
        menu.addView(video,new LinearLayout.LayoutParams(180,120));
        screen.addView(menu,new FrameLayout.LayoutParams(360,120));layout();
        tap(0);tap(180);
        assertArrayEquals(new int[]{1,1},clicks);assertEquals(0,list.cancels);assertEquals(0,MessageReadSheet.calls);
        menu.setVisibility(View.GONE);
        tap(0);assertEquals("test/11",MessageReadSheet.last);assertEquals(1,MessageReadSheet.calls);
    }
    @Test public void passiveTextAndClickableMediaBothOpenTheirReceiptOnce() {
        tap(0);
        int[] clicked={0};bubble.setOnClickListener(v->clicked[0]++);
        tap(0);
        assertEquals(2,MessageReadSheet.calls);assertEquals(0,clicked[0]);assertEquals(2,list.cancels);
    }
    @Test public void nativeGesturesSettingsAndRebinding() {
        send(0,0,0);send(2,80,10);send(1,0,80);
        send(0,0,0);send(1,0,1100);
        send(0,0,0);send(3,0,5);send(1,0,35);
        send(0,0,0);send(MotionEvent.ACTION_POINTER_DOWN,0,5);send(1,0,35);
        send(0,0,0);rows.put(row,new ReceiptTap.Row("test",11,bubble));send(1,0,35);
        tap(330); // Inside the row, outside the bubble.
        SettingsStore.enabled=false;tap(0);SettingsStore.enabled=true;
        rows.remove(row);tap(0);
        assertEquals(0,MessageReadSheet.calls);
    }
    @Test public void childOverlayAndReplacedButtonSequencesStayNative() {
        // Overlapping child during layout animation. A passive child may fall through to the row.
        View other=new View(themed);list.addView(other,new FrameLayout.LayoutParams(360,120));layout();
        tap(0);assertEquals(0,MessageReadSheet.calls);
        list.removeView(other);
        send(0,0,0);list.removeView(row);send(1,0,35);
        assertEquals(0,MessageReadSheet.calls);
    }
    @Test public void albumPreservesTappedChildIdAndRejectsReboundPage() throws Exception {
        row.removeAllViews();
        LinearLayout grid=new LinearLayout(themed);row.addView(grid,new FrameLayout.LayoutParams(360,120));
        for(int i=0;i<2;i++){
            View cell=new View(themed);cell.setId(501+i);grid.addView(cell,new LinearLayout.LayoutParams(180,120));
        }
        field("gridCells").set(null,new int[]{501,502});
        ReceiptTap.Row album=new ReceiptTap.Row("test",0,row);album.album=Arrays.asList("21","22");rows.put(row,album);
        layout();tap(0);assertEquals("test/21",MessageReadSheet.last);
        tap(180);assertEquals("test/22",MessageReadSheet.last);
        send(0,180,0);album.album=Arrays.asList("21","23");send(1,180,35);
        assertEquals(2,MessageReadSheet.calls);
    }
}

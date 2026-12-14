package app.hiro.mxplay;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Insets;
import android.os.Looper;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE, sdk={36,37})
@LooperMode(LooperMode.Mode.PAUSED)
public final class QualityHudTest {
    private static final String LIVE = "シャープネス　有効（高画質）\n補間　動作中 120 fps\n入力 30  GPU 119.8 fps\n3840×2160 → 3840×2160";
    private ActivityController<Host> controller;
    private Host screen;
    private final AtomicInteger samples = new AtomicInteger();
    public static class Host extends Activity {
        boolean pip;
        @Override public boolean isInPictureInPictureMode() { return pip; }
    }

    @Before public void setup() {
        controller=Robolectric.buildActivity(Host.class).setup();
        screen=controller.get();
        screen.setContentView(new FrameLayout(screen));
        advance(0);
        window(screen, View.VISIBLE);
    }

    // The headless host has no compositor. Its attach state retains GONE
    // even after ActivityController.setup() makes the decor visible.
    private static void window(Activity a, int visibility) {
        FrameLayout d=decor(a);
        assertTrue(d.isAttachedToWindow());
        Object state=ReflectionHelpers.getField(d,"mAttachInfo");
        ReflectionHelpers.setField(state,"mWindowVisibility",visibility);
        d.dispatchWindowVisibilityChanged(visibility);
        assertEquals(visibility,d.getWindowVisibility());
    }

    @After public void finish() {
        QualityHud.update(screen,false,null);
        if (!screen.isDestroyed()) controller.pause().stop().destroy();
    }

    private static void advance(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private static FrameLayout decor(Activity a) { return (FrameLayout)a.getWindow().getDecorView(); }
    private static QualityHud hud(Activity a) {
        ViewGroup parent=decor(a);
        QualityHud found=null;
        for (int i=0; i<parent.getChildCount(); ++i) {
            View v=parent.getChildAt(i);
            if (v instanceof QualityHud) {
                assertNull("only one HUD",found);
                found=(QualityHud)v;
            }
        }
        return found;
    }

    private QualityHud show() {
        QualityHud.update(screen,true,()-> { samples.incrementAndGet();return LIVE; });
        advance(0);
        QualityHud v=hud(screen);
        assertNotNull(v);
        assertEquals(View.VISIBLE,v.getVisibility());
        assertEquals(LIVE,v.getText().toString());
        return v;
    }

    @Test public void coalesceDisableAndReuse() {
        QualityHud first=show();
        assertEquals(1,samples.get());
        CharSequence text=first.getText();
        for(int i=0;i<250;i++) {
            QualityHud.update(screen,true,()-> { samples.incrementAndGet();return LIVE; });
        }
        advance(999);
        assertSame(first,hud(screen));
        assertEquals(1,samples.get());
        advance(1);
        assertEquals(2,samples.get());
        assertSame(text,first.getText());
        advance(3000);
        assertEquals(5,samples.get());
        QualityHud.update(screen,false,null);
        assertNull(hud(screen));
        assertNull(first.getParent());
        advance(3500);
        assertEquals(5,samples.get());
        assertNotSame(first,show());
        QualityHud.update(screen,true,null);
        advance(3500);
        assertEquals(6,samples.get());
        assertNull(hud(screen));
    }

    @Test public void transparentToGesturesAndAccessibility() {
        QualityHud v=show();
        assertFalse(v.isFocusable());
        assertFalse(v.isClickable());
        assertFalse(v.isLongClickable());
        assertFalse(v.isSaveEnabled());
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO,v.getImportantForAccessibility());
        MotionEvent down=MotionEvent.obtain(0,20,MotionEvent.ACTION_DOWN,12f,15f,0);
        try {
            assertFalse(v.dispatchTouchEvent(down));
            assertFalse(v.dispatchGenericMotionEvent(down));
        } finally { down.recycle(); }
        FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)v.getLayoutParams();
        WindowInsets insets=v.getRootWindowInsets();
        Insets borders=insets==null ? Insets.NONE : insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
        assertTrue(p.leftMargin>borders.left && p.topMargin>borders.top);
        assertTrue(p.rightMargin>borders.right && p.bottomMargin>borders.bottom);
        assertTrue(v.getText() instanceof Spanned);
        Spanned s=(Spanned)v.getText();
        ForegroundColorSpan[] spans=s.getSpans(0,s.length(),ForegroundColorSpan.class);
        assertEquals(2,spans.length);
        for (ForegroundColorSpan span:spans) {
            int color=span.getForegroundColor();
            assertTrue(Color.green(color)>Color.red(color));
        }
    }

    @Test public void thermalStageSeparateFromMotion() {
        QualityHud v=show();
        String[] levels={"なし","軽度","中程度","高温"};
        int[] colors={0xFFD1D7DF,0xFFA8DDFF,0xFFFFD288,0xFFFF9A93};
        for(int i=0;i<levels.length;i++) {
            String expected="温度制限　"+levels[i];
            String sample="シャープネス　有効（軽量）\n補間　"+(i==3?"停止（高温）":"動作中 120fps目標・生成60コマ")+
                    "\n入力 60.0fps　GPU 120.0fps\n動き検出 最軽量\n"+expected+"\n2160×3840 → 2160×3840";
            QualityHud.update(screen,true,()->sample);
            advance(1000);
            Spanned text=(Spanned)v.getText();
            assertEquals(sample,text.toString());
            assertTrue(v.getMaxLines()>=6);
            int at=sample.indexOf(expected);
            ForegroundColorSpan[] spans=text.getSpans(at,at+expected.length(),ForegroundColorSpan.class);
            assertEquals(1,spans.length);
            assertEquals(colors[i],spans[0].getForegroundColor());
            assertEquals(at,text.getSpanStart(spans[0]));
            assertEquals(at+expected.length(),text.getSpanEnd(spans[0]));
        }
    }

    @Test public void priorityReadoutKeepsThermalAndDimensionsBelowSplitLegend() {
        QualityHud v=show();
        String sample="シャープネス　有効（高画質）\n補間　停止（左右比較）\n入力 30.0fps　GPU 30.0fps"
            +"\n補間の復帰判定中\n画質優先　最大・顔補正・5枚\n左 原画　右 補正・複数フレーム＋AI超解像"
            +"\n温度制限　なし\n360×640 → 1080×1920";
        QualityHud.update(screen,true,()->sample);
        advance(1000);
        assertTrue(v.getMaxLines()>=sample.split("\n").length+1);
        Spanned readout=(Spanned)v.getText();
        int at=sample.indexOf("温度制限");
        assertEquals(sample,readout.toString());
        assertEquals(1,readout.getSpans(at,at+4,ForegroundColorSpan.class).length);
    }

    @Test public void replaceSnapshotWithoutRestartingTimer() {
        QualityHud v=show();
        QualityHud.update(screen,true,()-> "シャープネス　有効\n補間　停止（熱）");
        advance(999);
        assertEquals(LIVE,v.getText().toString());
        advance(1);
        Spanned s=(Spanned)v.getText();
        assertTrue(s.toString().contains("停止"));
        ForegroundColorSpan[] spans=s.getSpans(0,s.length(),ForegroundColorSpan.class);
        int color=spans[1].getForegroundColor();
        assertTrue(Color.red(color)>Color.green(color));
        QualityHud.update(screen,true,()-> "シャープネス　有効\n補間　待機");
        advance(1000);
        assertTrue(v.getText().toString().contains("待機"));
        QualityHud.update(screen,true,()->null);
        advance(1000);
        assertNull(hud(screen));
        assertEquals(1,samples.get());
    }

    @Test public void stopOnErrorAndPip() {
        QualityHud.update(screen,true,()-> {samples.incrementAndGet(); throw new Exception();});
        advance(3000);
        assertNull(hud(screen));
        assertEquals(1,samples.get());
        show();
        screen.pip=true;
        advance(3000);
        assertNull(hud(screen));
        assertEquals(2,samples.get());
        screen.pip=false;
        show();
        QualityHud.update(screen,true,()-> {throw new NoSuchMethodError();});
        advance(3000);
        assertNull(hud(screen));
    }

    @Test public void oldOwnerCannotRemoveNewReadout() {
        QualityHud old=show();
        ActivityController<Host> next=Robolectric.buildActivity(Host.class).setup();
        try {
            Host other=next.get();
            window(other, View.VISIBLE);
            QualityHud.update(other,true,()->"補間　オフ");
            advance(0);
            assertNull(old.getParent());
            assertNull(hud(screen));
            QualityHud.update(screen,false,null);
            advance(2000);
            assertNotNull(hud(other));
            assertEquals(1,samples.get());
            QualityHud.update(other,false,null);
        } finally { next.pause().stop().destroy(); }
    }

    @Test public void avoidPendingReaderAfterCancellationOrDetach() {
        QualityHud.update(screen,true,()-> {samples.incrementAndGet();return LIVE;});
        QualityHud.update(screen,false,null);
        advance(2000);
        assertEquals(0,samples.get());
        QualityHud v=show();
        decor(screen).removeView(v);
        advance(3000);
        assertEquals(1,samples.get());
        assertNotSame(v,show());
        QualityHud.update(screen,true,()-> {
            QualityHud.update(screen,false,null);
            return LIVE;
        });
        advance(3000);
        assertNull(hud(screen));
    }

    @Test public void waitForFirstVisibleWindow() {
        window(screen,View.GONE);
        QualityHud.update(screen,true,()->{ samples.incrementAndGet();return LIVE; });
        advance(2200);
        assertEquals(0,samples.get());
        window(screen,View.VISIBLE);
        advance(2200);
        assertEquals(3,samples.get());
        assertEquals(View.VISIBLE,hud(screen).getVisibility());
    }

    @Test public void stopWhileWindowHidden() {
        QualityHud v=show();
        window(screen, View.INVISIBLE);
        advance(3000);
        assertEquals(1,samples.get());
        assertEquals(View.INVISIBLE,v.getVisibility());
        window(screen, View.VISIBLE);
        // Give the resumed window one traversal in addition to two full intervals.
        advance(2200);
        assertEquals(4,samples.get());
        screen.finish();
        advance(4000);
        assertNull(hud(screen));
        assertEquals(4,samples.get());
    }
}

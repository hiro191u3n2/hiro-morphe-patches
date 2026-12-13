package app.hiro.tiktokfeed.runtime;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.RelativeLayout.LayoutParams;
import java.time.Duration;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import static android.view.View.MeasureSpec.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Exercises the feed layout rule ABOVE the bottom anchor using the actual runtime extension.
 * The two colored regions mark the bottom of the text and a button in the right column.
 */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37}, manifest=Config.NONE, qualifiers="w400dp-h880dp-port-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class FeedPositionTest {
    static final int ROOT=0x7f0aa089, PANEL=0x7f0a8a97, ANCHOR=0x7f0a3e20;
    static final class Page {
        final FrameLayout host;
        final RelativeLayout root, panel;
        final LinearLayout anchor;
        final View title, button;
        final int w, h;
        final float scale;
        final Bitmap bitmap;
        int dp(int x) { return Math.round(scale*x); }
        Page(Activity a, boolean bind, int panelId) {
            host=new FrameLayout(a);
            root=new RelativeLayout(a);
            root.setId(ROOT);
            scale=a.getResources().getDisplayMetrics().density;
            w=dp(360);
            h=dp(780);
            bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            root.setBackgroundColor(Color.BLUE);
            host.addView(root,w,h);
            panel=new RelativeLayout(a);
            if(bind) FeedPosition.bind(panel); // ID arrives after construction in generated layouts.
            panel.setId(panelId);
            LayoutParams panelParams=new LayoutParams(-1,-1);
            panelParams.addRule(RelativeLayout.ABOVE,ANCHOR);
            root.addView(panel,panelParams);
            title=new View(a);
            title.setId(0x7f0a09ba);
            title.setBackgroundColor(Color.RED);
            LayoutParams lb=new LayoutParams(dp(168),dp(18));
            lb.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
            lb.bottomMargin=dp(5);
            panel.addView(title,lb);
            button=new View(a);
            button.setId(0x7f0a3e2c);
            button.setBackgroundColor(Color.GREEN);
            LayoutParams rb=new LayoutParams(dp(28),dp(24));
            rb.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
            rb.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
            rb.bottomMargin=dp(78);
            panel.addView(button,rb);
            anchor=new LinearLayout(a);
            anchor.setId(ANCHOR);
            LayoutParams footer=new LayoutParams(-1,-2);
            footer.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
            footer.bottomMargin=dp(47);
            root.addView(anchor,footer);
            a.setContentView(host);
        }
        void frame(int gap,boolean gone) {
            anchor.setVisibility(gone?View.GONE:View.VISIBLE);
            LayoutParams lp=(LayoutParams)anchor.getLayoutParams();
            lp.bottomMargin=dp(gap);
            anchor.setLayoutParams(lp);
            root.measure(makeMeasureSpec(w,EXACTLY),makeMeasureSpec(h,EXACTLY));
            root.layout(0,0,w,h);
            root.getViewTreeObserver().dispatchOnPreDraw();
        }
        void verify(int gap) {
            bitmap.eraseColor(Color.BLACK);
            root.draw(new Canvas(bitmap));
            int end=h-dp(gap);
            assertEquals("text",Color.RED,bitmap.getPixel(dp(12),end-dp(12)));
            assertEquals("controls",Color.GREEN,bitmap.getPixel(w-dp(14),end-dp(90)));
            assertEquals("video",Color.BLUE,bitmap.getPixel(w/2,h/2));
            if(gap==47) assertEquals("tab area",Color.BLUE,bitmap.getPixel(dp(12),h-dp(12)));
            assertEquals(View.VISIBLE,title.getVisibility());
            assertEquals(View.VISIBLE,button.getVisibility());
        }
    }
    static void exercise() {
        try (var controller=Robolectric.buildActivity(Activity.class).setup()) {
            Activity a=controller.get();
            for(int mode=0;mode<3;mode++) {
                boolean apply=mode!=0;
                boolean target=mode==2;
                Page page=new Page(a,apply,mode==1?PANEL+1:PANEL);
                assertTrue(page.root.isAttachedToWindow());
                page.frame(47,false);
                page.verify(47);
                for (int i=0;i<12;i++) {
                    float scroll=page.dp(9)*(i%3-1);
                    page.root.setTranslationY(scroll);
                    boolean gone=(i&1)==1;
                    page.frame(gone?47:0,gone);
                    page.verify(target?47:0);
                    page.frame(47,false);
                    page.verify(47);
                    assertEquals(scroll,page.root.getTranslationY(),0f);
                    assertEquals(0f,page.panel.getTranslationY(),0f);
                }
                for (int gap : new int[]{47,57}) {
                    page.frame(gap+48,false);
                    page.frame(gap,false);
                    page.verify(target ? gap+48 : gap);
                    page.frame(gap+48,false);
                    page.verify(gap+48);
                }
                page.frame(35,false);
                page.verify(35);
                page.frame(47,false);
                page.verify(47);
                page.frame(0,false);
                page.verify(target?47:0);
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(96));
                page.verify(0);
                page.frame(47,false);
                page.verify(47);
                page.bitmap.recycle();
                System.out.println("sdk="+Build.VERSION.SDK_INT+" density="+page.scale+" bind="+apply+" matched="+target+" transitions=14");
            }
        }
    }
    @Test public void clearAndRespectOtherTransitions() {
        try (var controller=Robolectric.buildActivity(Activity.class).setup()) {
            Page page=new Page(controller.get(),true,PANEL);
            page.frame(0,false);
            page.verify(0);
            page.frame(47,false);
            page.frame(0,false);
            page.verify(47);
            page.frame(0,false);
            page.verify(47);
            page.panel.setTranslationY(9f);
            page.frame(47,false);
            assertEquals(9f,page.panel.getTranslationY(),0f);
            page.frame(0,false);
            assertEquals(9f,page.panel.getTranslationY(),0f);
            page.panel.setTranslationY(0f);
            page.frame(47,false);
            page.frame(0,false);
            page.verify(47);
            page.root.removeView(page.panel);
            assertEquals(0f,page.panel.getTranslationY(),0f);
            page.root.addView(page.panel,0);
            page.frame(0,false);
            page.verify(0);
            page.frame(47,false);
            page.frame(4,false);
            page.verify(47);
            page.frame(47,false);
            page.verify(47);
            page.frame(14,false);
            page.verify(14);
            page.frame(0,false);
            page.verify(0);
            page.frame(68,false);
            page.frame(0,false);
            page.verify(0);
            page.frame(47,false);
            page.root.setId(ROOT+1);
            page.frame(0,false);
            page.verify(0);
            page.bitmap.recycle();
        }
    }
    @Test public void resizeAndLandscape() {
        try (var controller=Robolectric.buildActivity(Activity.class).setup()) {
            Page page=new Page(controller.get(),true,PANEL);
            page.frame(47,false);
            int wd=page.w;
            int ht=page.h+page.dp(47);
            page.root.measure(makeMeasureSpec(wd,EXACTLY),makeMeasureSpec(ht,EXACTLY));
            page.root.layout(0,0,wd,ht);
            assertEquals(0f,page.panel.getTranslationY(),0f);
            for(int gap : new int[]{47,0}) {
                LayoutParams lp=(LayoutParams)page.anchor.getLayoutParams();
                lp.bottomMargin=page.dp(gap);
                page.anchor.setLayoutParams(lp);
                page.root.measure(makeMeasureSpec(ht,EXACTLY),makeMeasureSpec(wd,EXACTLY));
                page.root.layout(0,0,ht,wd);
                assertEquals(wd-page.dp(gap),page.panel.getBottom());
                assertEquals(0f,page.panel.getTranslationY(),0f);
            }
            page.bitmap.recycle();
        }
    }
    @Test public void rootBottomAndWindow() {
        try (var controller=Robolectric.buildActivity(Activity.class).setup()) {
            Page page=new Page(controller.get(),true,PANEL);
            page.host.setId(0x7f0a9ddb);
            page.frame(47,false);
            int h=page.h+page.dp(47);
            page.root.measure(makeMeasureSpec(page.w, EXACTLY), makeMeasureSpec(h, EXACTLY));
            page.root.layout(0,0,page.w,h);
            page.verify(47);
            page.frame(47,false);
            page.verify(47);
            assertEquals(0f,page.panel.getTranslationY(),0f);
            page.bitmap.recycle();
        }
    }

    @Test public void recycledWidget() {
        try (var controller=Robolectric.buildActivity(Activity.class).setup()) {
            View widget=new View(controller.get());
            java.util.Map<View,Float> cached=new java.util.WeakHashMap<>();
            for (float previous : new float[]{0,-106,-54}) {
                for (float actual : new float[]{0,-106,-3,20}) {
                    for (float wanted : new float[]{-106,-54,0,18}) {
                        cached.put(widget,previous);
                        widget.setTranslationY(actual);
                        FeedPosition.reconcile(cached,widget,wanted);
                        boolean stale = previous==wanted && wanted<0 && actual==0;
                        assertEquals(!stale,cached.containsKey(widget));
                        assertEquals(actual,widget.getTranslationY(),0f);
                        if (stale) {
                            // The original writer applies its lift if the current
                            // offset agrees with the last value (default zero).
                            if (actual == cached.getOrDefault(widget,0f)) widget.setTranslationY(wanted);
                            assertEquals(wanted,widget.getTranslationY(),0f);
                        } else assertEquals(previous, cached.get(widget),0f);
                    }
                }
            }
        }
    }
    @Test public void mdpi() { exercise(); }
    @Test @Config(qualifiers="w400dp-h880dp-port-420dpi")
    public void highDensity() { exercise(); }
}

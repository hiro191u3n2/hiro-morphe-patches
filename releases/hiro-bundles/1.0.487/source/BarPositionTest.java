package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.*;
import static android.view.View.MeasureSpec.*;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import java.lang.reflect.Method;
import java.util.List;
import java.util.WeakHashMap;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

/**
 * Tests sliced extension methods. Mirrors the active transparent bar ordering
 * from applyTo in a portrait layout with no comment bar or unrelated overlays.
 * The pager uses weight=1, while its sibling holds the navigation gap.
 */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37},manifest=Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class BarPositionTest {
    static final int AREA=0x7f0aa089, ROOT=0x7f0a9ddb, COLUMN=0x7f0a9ea4, SPACER=0x7f0a0e95;
    static final int W=270, H=600;
    static final boolean FIX=Boolean.getBoolean("stableBar");
    static final int[] HEIGHTS={47,96,106,122,141};
    static final class Page {
        final LinearLayout column;
        final FrameLayout pager, layer, root;
        final View gap, bar;
        final Drawable originalBar;
        final Bitmap image=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
        final Canvas output=new Canvas(image);
        final Method lift;
        final int h;
        Page(Activity a,int h) throws Exception {
            this.h=h;
            VideoOverlayHider.HIDDEN_HERE=new WeakHashMap<View,Integer>();
            VideoOverlayHider.WIDGETS_LIFTED=new WeakHashMap<View,Float>();
            SeeThroughBottomBar.reset();
            lift=VideoOverlayHider.class.getDeclaredMethod("liftWidgetLayers",List.class,boolean.class,int.class,int.class);
            lift.setAccessible(true);
            root=new FrameLayout(a);
            column=new LinearLayout(a); column.setOrientation(LinearLayout.VERTICAL); column.setId(COLUMN);
            pager=new FrameLayout(a);
            FrameLayout cell=new FrameLayout(a); cell.setId(ROOT);
            layer=new FrameLayout(a); layer.setId(AREA);
            View video=new View(a); video.setBackgroundColor(Color.BLUE);
            View text=new View(a); text.setBackgroundColor(Color.RED);
            View button=new View(a); button.setBackgroundColor(Color.GREEN);
            gap=new View(a); gap.setId(SPACER); gap.setBackgroundColor(Color.DKGRAY);
            bar=new View(a); originalBar=new ColorDrawable(Color.BLACK); bar.setBackground(originalBar);
            layer.addView(text,new FrameLayout.LayoutParams(99,12,Gravity.BOTTOM|Gravity.LEFT));
            layer.addView(button,new FrameLayout.LayoutParams(24,24,Gravity.BOTTOM|Gravity.RIGHT));
            cell.addView(video,-1,-1);
            cell.addView(layer,-1,-1);
            pager.addView(cell,-1,-1);
            column.addView(pager,new LinearLayout.LayoutParams(-1,0,1));
            column.addView(gap,W,h);
            root.addView(column,W,H);
            root.addView(bar,new FrameLayout.LayoutParams(W,h,Gravity.BOTTOM));
            layout();
            assertEquals(h,gap.getHeight());
            assertEquals(H-h,pager.getHeight());
        }
        void layout() {
            root.measure(makeMeasureSpec(W,EXACTLY), makeMeasureSpec(H,EXACTLY));
            root.layout(0,0,W,H);
        }
        void activePass() throws Exception {
            // Read the actual predicate in each build. The first collapse flag
            // controls the column strip. The second one controls a separate spacer.
            boolean shrink=SeeThroughBottomBar.collapseAllowed();
            assertEquals(!FIX,shrink);
            assertEquals(shrink,SeeThroughBottomBar.collapseAllowed());
            lift.invoke(null,List.of(gap),true,AREA,ROOT);
            VideoOverlayHider.setHidden(gap,shrink);
            SeeThroughBottomBar.setBackgroundClear(bar,true,false);
            layout();
            assertEquals(FIX?View.VISIBLE:View.GONE,gap.getVisibility());
            assertEquals(FIX?H-h:H,pager.getHeight());
            assertTrue(SeeThroughBottomBar.holdsBackground());
            assertEquals(Color.TRANSPARENT,((ColorDrawable)bar.getBackground()).getColor());
        }
        int draw() {
            image.eraseColor(Color.BLACK);
            root.draw(output);
            int bottom=layer.getHeight()+Math.round(layer.getTranslationY());
            assertEquals(Color.RED,image.getPixel(29,bottom-6));
            assertEquals(Color.GREEN,image.getPixel(W-8,bottom-6));
            assertEquals(Color.BLUE,image.getPixel(W/2,H/2));
            // A clear tab surface shows the spacer or video beneath it.
            assertEquals(FIX?Color.DKGRAY:Color.BLUE,image.getPixel(W/2,H-6));
            return bottom-(H-h);
        }
        void reset() throws Exception {
            SeeThroughBottomBar.reset();
            lift.invoke(null,List.of(gap),false,AREA,ROOT);
            VideoOverlayHider.setHidden(gap,false);
            SeeThroughBottomBar.setBackgroundClear(bar,false,false);
            layout();
            assertSame(originalBar,bar.getBackground());
            assertEquals(0f,layer.getTranslationY(),0);
            assertEquals(H-h,pager.getHeight());
            assertFalse(SeeThroughBottomBar.holdsBackground());
            image.recycle();
        }
    }
    @Test public void transientDrop() throws Exception {
        int misses=0, at106=0, totals=0;
        try (var activity=Robolectric.buildActivity(Activity.class).setup()) {
            for (int h: HEIGHTS) {
                Page page=new Page(activity.get(),h);
                page.activePass();
                assertEquals(FIX?0:h,page.draw());
                page.activePass();
                assertEquals(0,page.draw());
                for (int i=0;i<16;i++) {
                    // Simulate a page resetting its layer after the layout lift,
                    // before another global-layout callback occurs.
                    page.activePass();
                    page.layer.setTranslationY(0f);
                    int displacement=page.draw();
                    assertEquals(FIX?0:h,displacement);
                    if (displacement!=0) {misses++; if(h==106) at106++;}
                    totals++;
                    page.activePass();
                    assertEquals(0,page.draw());
                }
                SeeThroughBottomBar.setBackgroundClear(page.bar,true,true);
                assertTrue(page.bar.getBackground().getClass().getName().endsWith("$FloatingBackground"));
                page.reset();
            }
        }
        System.out.println("api="+Build.VERSION.SDK_INT+" stable="+FIX+" drops="+misses+"/"+totals+" offset106px="+at106+"/16");
    }
}

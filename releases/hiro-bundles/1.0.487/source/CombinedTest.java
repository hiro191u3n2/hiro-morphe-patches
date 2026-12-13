package app.morphe.extension.tiktok.feed;
import static org.junit.Assert.*;
import static android.view.View.MeasureSpec.*;
import android.app.Activity;
import android.graphics.*;
import android.os.Build;
import android.os.Looper;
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
import static org.robolectric.Shadows.shadowOf;
import java.time.Duration;


@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37},manifest=Config.NONE,qualifiers="w400dp-h880dp-port-420dpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class CombinedTest {
    static final int AREA=0x7f0aa089, ROOT=0x7f0a9ddb, COLUMN=0x7f0a9ea4, SPACER=0x7f0a0e95, INFO=0x7f0a8a97;
    static final int W=270, H=800,h=106;
    static final boolean FIX=Boolean.getBoolean("stableBar");
    static void layout(View v) {
        v.measure(makeMeasureSpec(W,EXACTLY), makeMeasureSpec(H,EXACTLY));
        v.layout(0,0,W,H);
        v.getViewTreeObserver().dispatchOnPreDraw();
    }
    @Test public void overlap() throws Exception {
        try (var controller=Robolectric.buildActivity(Activity.class).setup()) {
            Activity a=controller.get();
            VideoOverlayHider.HIDDEN_HERE=new WeakHashMap<View,Integer>();
            VideoOverlayHider.WIDGETS_LIFTED=new WeakHashMap<View,Float>();
            SeeThroughBottomBar.reset();
            Method lift=VideoOverlayHider.class.getDeclaredMethod("liftWidgetLayers",List.class,boolean.class,int.class,int.class);
            lift.setAccessible(true);
            FrameLayout root=new FrameLayout(a);
            LinearLayout column=new LinearLayout(a); column.setOrientation(LinearLayout.VERTICAL); column.setId(COLUMN);
            FrameLayout pager=new FrameLayout(a);
            FrameLayout cell=new FrameLayout(a); cell.setId(ROOT);
            FrameLayout layer=new FrameLayout(a); layer.setId(AREA);
            FrameLayout info=new FrameLayout(a);
            try {
                Class<?> listener=Class.forName("app.hiro.tiktokfeed.runtime.FeedPosition");
                listener.getMethod("bind",View.class).invoke(null,info);
            } catch (ClassNotFoundException ignored) {
                if (!FIX) throw ignored;
            }
            info.setId(INFO);
            View video=new View(a); video.setBackgroundColor(Color.BLUE);
            View text=new View(a); text.setBackgroundColor(Color.RED);
            View button=new View(a); button.setBackgroundColor(Color.GREEN);
            View gap=new View(a); gap.setId(SPACER); gap.setBackgroundColor(Color.DKGRAY);
            info.addView(text,new FrameLayout.LayoutParams(99,12,Gravity.BOTTOM|Gravity.LEFT));
            info.addView(button,new FrameLayout.LayoutParams(24,24,Gravity.BOTTOM|Gravity.RIGHT));
            FrameLayout.LayoutParams infoLp=new FrameLayout.LayoutParams(-1,-1);
            infoLp.bottomMargin=Math.round(47f*a.getResources().getDisplayMetrics().density);
            layer.addView(info,infoLp);
            cell.addView(video,-1,-1); cell.addView(layer,-1,-1);
            pager.addView(cell,-1,-1);
            column.addView(pager,new LinearLayout.LayoutParams(-1,0,1));
            column.addView(gap,W,h);
            root.addView(column,W,H);
            a.setContentView(root);
            layout(a.getWindow().getDecorView());
            layout(root);
            assertEquals(H-h,pager.getHeight());
            assertEquals(0f,info.getTranslationY(),0);
            assertTrue(info.isAttachedToWindow());
            int initial=info.getHeight();
            assertEquals(H-h-infoLp.bottomMargin,initial);
            Bitmap bitmap=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(bitmap);
            List<View> strip=List.of(gap);
            lift.invoke(null,strip,true,AREA,ROOT);
            VideoOverlayHider.setHidden(gap,SeeThroughBottomBar.collapseAllowed());
            layout(root);
            System.out.printf("API%d first root y=%.1f child y=%.1f%n",Build.VERSION.SDK_INT,layer.getTranslationY(),info.getTranslationY());
            lift.invoke(null,strip,true,AREA,ROOT);
            int observed=info.getHeight()+Math.round(info.getTranslationY()+layer.getTranslationY());
            System.out.printf("API%d second root y=%.1f child y=%.1f final=%d shift=%d%n",Build.VERSION.SDK_INT,layer.getTranslationY(),info.getTranslationY(),observed,observed-initial);
            assertEquals(FIX?0:-h,observed-initial);
            root.draw(canvas);
            assertEquals(Color.RED,bitmap.getPixel(10,observed-6));
            assertEquals(Color.GREEN,bitmap.getPixel(W-8,observed-6));
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(96));
            assertEquals(0f,info.getTranslationY(),0);
            bitmap.recycle();
        }
    }
}

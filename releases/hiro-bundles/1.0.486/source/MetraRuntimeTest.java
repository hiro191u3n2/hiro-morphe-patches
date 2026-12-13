package hiro.test;
import static org.junit.Assert.*;
import android.app.Activity;
import android.graphics.*;
import android.os.Build;
import android.view.View;
import android.widget.*;
import java.util.List;
import java.util.WeakHashMap;
import java.lang.reflect.Method;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import app.morphe.extension.tiktok.feed.VideoOverlayHider;
import static android.view.View.MeasureSpec.*;
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37},manifest=Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class MetraRuntimeTest {
    static final int AREA=0x7f0aa089, ROOT=0x7f0a9ddb, COLUMN=0x7f0a9ea4, SPACER=0x7f0a0e95;
    static final int W=270,H=600;
    @Test public void lift() throws Exception {
       String variant=System.getProperty("metraVariant");
       boolean repaired="v1".equals(variant);
       int failures=0, missedAt106=0;
       Method lift=VideoOverlayHider.class.getDeclaredMethod("liftWidgetLayers",List.class,boolean.class,int.class,int.class);
       lift.setAccessible(true);
       try(var lifecycle=Robolectric.buildActivity(Activity.class).setup()) {
        Activity a=lifecycle.get();
        for(int h:new int[]{47,96,106,122,141}) {
         VideoOverlayHider.HIDDEN_HERE=new WeakHashMap<View,Integer>();
         VideoOverlayHider.WIDGETS_LIFTED=new WeakHashMap<View,Float>();
         LinearLayout column=new LinearLayout(a); column.setId(COLUMN); column.setOrientation(LinearLayout.VERTICAL);
         FrameLayout pager=new FrameLayout(a);
         FrameLayout cell=new FrameLayout(a); cell.setId(ROOT);
         FrameLayout layer=new FrameLayout(a);layer.setId(AREA);
         View video=new View(a); video.setBackgroundColor(Color.BLUE);
         View text=new View(a);text.setBackgroundColor(Color.RED);
         View button=new View(a);button.setBackgroundColor(Color.GREEN);
         View gap=new View(a); gap.setId(SPACER);
         layer.addView(text,new FrameLayout.LayoutParams(99,12,android.view.Gravity.BOTTOM|android.view.Gravity.LEFT));
         layer.addView(button,new FrameLayout.LayoutParams(24,24,android.view.Gravity.BOTTOM|android.view.Gravity.RIGHT));
         cell.addView(video,W,H);cell.addView(layer,W,H);
         pager.addView(cell,W,H);
         column.addView(pager,W,H-h);
         column.addView(gap,W,h);
         column.measure(makeMeasureSpec(W,EXACTLY),makeMeasureSpec(H,EXACTLY));column.layout(0,0,W,H);
         assertEquals(h,gap.getHeight());
         gap.setVisibility(View.GONE);
         pager.getLayoutParams().height=H;
         column.measure(makeMeasureSpec(W,EXACTLY),makeMeasureSpec(H,EXACTLY));column.layout(0,0,W,H);
         VideoOverlayHider.HIDDEN_HERE.put(gap,0);
         assertEquals(h,VideoOverlayHider.roomGained(gap),0);
         List<View> strips=List.of(gap);
         lift.invoke(null,strips,true,AREA,ROOT);
         assertEquals(-h,layer.getTranslationY(),0);
         Bitmap image=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
         Canvas canvas=new Canvas(image);
         for(int i=0;i<16;i++) {
          layer.setTranslationY(0);
          lift.invoke(null,strips,true,AREA,ROOT);
          int y=(int)layer.getTranslationY();
          if(y==0){ failures++; if(h==106)missedAt106++; }
          assertEquals(repaired?-h:0,y);
          column.draw(canvas);
          assertEquals(Color.RED,image.getPixel(29,H-6+y));
          assertEquals(Color.GREEN,image.getPixel(W-8,H-6+y));
          assertEquals(Color.BLUE,image.getPixel(W/2,H-6+y));
          lift.invoke(null,strips,true,AREA,ROOT);
          assertEquals(-h,layer.getTranslationY(),0);
         }
         layer.setTranslationY(30f);lift.invoke(null,strips,true,AREA,ROOT);assertEquals(30f,layer.getTranslationY(),0);
         layer.setTranslationY(0);lift.invoke(null,strips,true,AREA,ROOT);assertEquals(-h,layer.getTranslationY(),0);
         lift.invoke(null,strips,false,AREA,ROOT);assertEquals(0,layer.getTranslationY(),0);
         VideoOverlayHider.HIDDEN_HERE.clear();
         lift.invoke(null,strips,true,AREA,ROOT);assertEquals(0,layer.getTranslationY(),0);
         image.recycle();
        }
        System.out.println("sdk="+Build.VERSION.SDK_INT+" variant="+variant+" mispositioned="+failures+"/80 at106px="+missedAt106+"/16");
       }
    }
}

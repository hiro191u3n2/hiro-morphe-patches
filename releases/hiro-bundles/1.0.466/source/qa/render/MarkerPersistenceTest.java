package app.hiro.yradar;

import static org.junit.Assert.*;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.hardware.display.DisplayManager;
import android.os.CancellationSignal;
import android.os.PowerManager;
import android.view.Display;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.RemoteViews;
import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37},application=Application.class,shadows=RadarViewTest.Host.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MarkerPersistenceTest {
    private static Bitmap map(View host,int id){
        ImageView image=host.findViewById(id);
        return ((BitmapDrawable)image.getDrawable()).getBitmap();
    }
    @Test public void existingHomeViewRetainsUpdatedMarkerAfterFailure() throws Exception {
        Application app=RuntimeEnvironment.getApplication();
        Shadows.shadowOf(app.getSystemService(PowerManager.class)).setIsInteractive(true);
        Display display=app.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        Shadows.shadowOf(display).setState(Display.STATE_ON);
        int image=app.getResources().getIdentifier("hiro_radar_map","id",app.getPackageName());
        RadarViewTest.Host.delivered.clear();
        CancellationSignal signal=new CancellationSignal();
        int[] ids={22};
        LocalDateTime time=LocalDateTime.now(ZoneId.of("Asia/Tokyo"));
        RadarArea area=RadarArea.parse("35.68","139.76","テスト市","");
        Bitmap legacy=Bitmap.createBitmap(480,228,Bitmap.Config.ARGB_8888);
        legacy.eraseColor(0xFF118DFF);
        RadarRenderer.publish(app,ids,legacy,time,area,signal);
        View home=RadarViewTest.Host.delivered.get(22).apply(app,new FrameLayout(app));
        assertEquals(0xFF118DFF,map(home,image).getPixel(240,114));
        Method draw=RadarRenderer.class.getDeclaredMethod("annotate",Bitmap.class,String.class);
        draw.setAccessible(true);
        Bitmap updated=(Bitmap)draw.invoke(null,Bitmap.createBitmap(480,228,Bitmap.Config.ARGB_8888),area.label);
        RadarRenderer.publish(app,ids,updated,time,area,signal);
        RadarViewTest.Host.delivered.get(22).reapply(app,home);
        assertEquals(0xFFE8233B,map(home,image).getPixel(240,114));
        RadarViewTest.Host.delivered.clear();
        RadarRenderer.failure(app,ids,signal);
        RadarViewTest.Host.delivered.get(22).reapply(app,home);
        assertEquals(0xFFE8233B,map(home,image).getPixel(240,114));
        assertEquals(Color.WHITE,map(home,image).getPixel(252,114));
    }
}

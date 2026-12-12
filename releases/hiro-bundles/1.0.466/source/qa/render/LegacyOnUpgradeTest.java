package app.hiro.yradar;

import android.app.Application;
import android.appwidget.AppWidgetManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.hardware.display.DisplayManager;
import android.os.CancellationSignal;
import android.os.PowerManager;
import android.view.Display;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.RemoteViews;
import android.widget.TextView;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** An offline first refresh after updating must not restore the old image containing the white banner. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37}, application=Application.class, shadows=RadarViewTest.Host.class)
public class LegacyOnUpgradeTest {
    @Test public void hotLauncherViewAndOldCacheDoNotResurrectPreUpgradePixels() throws Exception {
        Application app=RuntimeEnvironment.getApplication();
        Shadows.shadowOf(app.getSystemService(PowerManager.class)).setIsInteractive(true);
        Display display=app.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        Shadows.shadowOf(display).setState(Display.STATE_ON);
        String pkg=app.getPackageName();
        int layout=app.getResources().getIdentifier("hiro_radar_widget","layout",pkg);
        int image=app.getResources().getIdentifier("hiro_radar_map","id",pkg);
        int time=app.getResources().getIdentifier("hiro_radar_time","id",pkg);
        int status=app.getResources().getIdentifier("hiro_radar_status","id",pkg);
        Bitmap old=Bitmap.createBitmap(80,40,Bitmap.Config.ARGB_8888);
        old.eraseColor(Color.WHITE);
        File oldFile=new File(app.getCacheDir(),"hiro_radar_latest_v1");
        try (DataOutputStream stream=new DataOutputStream(new FileOutputStream(oldFile))) {
            stream.writeUTF("2026-12-08T17:00"); stream.writeUTF("市川市");
            assertTrue(old.compress(Bitmap.CompressFormat.PNG,100,stream));
        }
        RemoteViews oldFrame=new RemoteViews(pkg,layout);
        oldFrame.setImageViewBitmap(image,old);
        oldFrame.setTextViewText(time,"17:00");
        oldFrame.setViewVisibility(status,View.GONE);
        View home=oldFrame.apply(app,new FrameLayout(app));
        RadarViewTest.Host.delivered.clear();
        RadarRenderer.failure(app,new int[]{72},new CancellationSignal());
        RemoteViews newFrame=RadarViewTest.Host.delivered.get(72);
        assertNotNull(newFrame);
        newFrame.reapply(app,home);
        assertNotEquals(View.VISIBLE,((ImageView)home.findViewById(image)).getVisibility());
        assertEquals("",((TextView)home.findViewById(time)).getText().toString());
        assertEquals(View.VISIBLE,home.findViewById(status).getVisibility());
    }
}

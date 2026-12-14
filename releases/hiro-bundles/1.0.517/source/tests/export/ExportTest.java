package app.hiro.mxplay;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.net.Uri;
import android.os.Looper;
import android.os.PowerManager;
import android.view.WindowManager;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowToast;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk={36,37})
@LooperMode(LooperMode.Mode.PAUSED)
public final class ExportTest {
    private ActivityController<Activity> control;
    private Activity host;
    private Uri local;
    @Before public void setup() {
        control=Robolectric.buildActivity(Activity.class).setup();
        host=control.get();
        local=Uri.parse("content://media/external/video/media/42");
    }
    @After public void teardown() {
        AlertDialog dlg=ShadowAlertDialog.getLatestAlertDialog();
        if (dlg!=null && dlg.isShowing()) dlg.dismiss();
        control.pause().stop().destroy();
    }
    @Test public void requiresExplicitConsentForLocalFileOrMediaItem() throws Exception {
        for (Uri uri:new Uri[]{local,Uri.parse("file:///sdcard/DCIM/example.mp4")}) {
            QualityExport.start(host,uri);
            AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
            assertTrue(dialog.isShowing());
            assertEquals("保存する",dialog.getButton(DialogInterface.BUTTON_POSITIVE).getText());
            dialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertFalse(dialog.isShowing());
            Field busy=QualityExport.class.getDeclaredField("busy");
            busy.setAccessible(true);
            assertFalse(((AtomicBoolean)busy.get(null)).get());
        }
    }
    @Test public void refusesUnknownAndRemoteUrisOrProtectedWindow() {
        for (String address:new String[]{"content://some.cloud/file/a","https://example.invalid/movie",
                                        "file://remote/a","content://media/external/file/44?x=1"}) {
            QualityExport.start(host,Uri.parse(address));
            assertTrue(ShadowToast.getTextOfLatestToast().contains("対象外"));
            assertNull(ShadowAlertDialog.getLatestAlertDialog());
        }
        host.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        QualityExport.start(host,local);
        assertEquals(5,ShadowToast.shownToastCount());
        assertNull(ShadowAlertDialog.getLatestAlertDialog());
    }
    @Test public void interruptOnCancelAndPowerLimits() throws Exception {
        Constructor<QualityExport> ctor=QualityExport.class.getDeclaredConstructor(Activity.class,Uri.class);
        ctor.setAccessible(true);
        Method check=QualityExport.class.getDeclaredMethod("check");
        check.setAccessible(true);
        Field flag=QualityExport.class.getDeclaredField("cancelled");
        flag.setAccessible(true);
        QualityExport export=ctor.newInstance(host,local);
        check.invoke(export);
        flag.setBoolean(export,true);
        try {check.invoke(export);fail();} catch (InvocationTargetException e) {
            assertTrue(e.getCause().getMessage().contains("中止"));
        }
        shadowOf(host.getSystemService(PowerManager.class)).setIsPowerSaveMode(true);
        try {check.invoke(ctor.newInstance(host,local));fail();} catch (InvocationTargetException e) {
            assertTrue(e.getCause().getMessage().contains("省電力"));
        }
    }
    @Test public void boundedPlanningPreservesAspectAndRotation() {
        assertArrayEquals(new int[]{1080,1920},QualityExport.outputSize(360,640));
        assertArrayEquals(new int[]{1920,1080},QualityExport.outputSize(1280,720));
        assertArrayEquals(new int[]{1080,1440},QualityExport.outputSize(480,640));
        assertArrayEquals(new int[]{1080,1080},QualityExport.outputSize(720,720));
        assertEquals(24000000,QualityExport.targetBitrate(1920,1080,60));
        assertEquals(4000000,QualityExport.targetBitrate(320,240,30));
        for (int[] size:new int[][]{{1920,1080},{16,16},{-1,0},{720,1920},{381,640},{320,641}})
            assertNull(QualityExport.outputSize(size[0],size[1]));
        for (int w=64;w<=720;w+=2) for(int h=w;h<=1536;h+=2) {
            int[] out=QualityExport.outputSize(w,h);
            assertNotNull(out);
            assertTrue(out[0]<=1080 && out[1]<=1920 && ((out[0]|out[1])&1)==0);
            assertTrue(Math.abs((long)w*out[1]-(long)h*out[0])<=h+w);
            assertTrue(out[0]<=3*w && out[1]<=3*h);
        }
    }
}

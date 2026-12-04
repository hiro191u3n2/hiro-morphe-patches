package app.hiro.clocknext;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.XmlResourceParser;
import android.net.Uri;
import java.io.InputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=37)
public class SideInstallTest {
    @Test public void launcherTimerAndWidgetResolveInNewPackage() throws Exception {
        Context c=RuntimeEnvironment.getApplication();
        String pkg=c.getPackageName();
        assertEquals("app.hiro.clocknext",pkg);
        PackageManager pm=c.getPackageManager();
        assertNotEquals("アラーム",pm.getApplicationLabel(c.getApplicationInfo()).toString());
        Intent launcher=pm.getLaunchIntentForPackage(pkg);
        assertNotNull(launcher);
        assertEquals(new ComponentName(c,MainActivity.class),launcher.getComponent());
        ActivityInfo ring=pm.getActivityInfo(new ComponentName(c,RingActivity.class),0);
        assertEquals(pkg+".ringing",ring.taskAffinity);
        assertTrue(ring.directBootAware);
        try(XmlResourceParser xml=c.getResources().getXml(R.xml.widget)) {
            while(xml.next()!=XmlResourceParser.START_TAG){}
            String name=xml.getAttributeValue("http://schemas.android.com/apk/res/android","configure");
            assertEquals(WidgetSetup.class.getName(),name);
            assertEquals(name,pm.getActivityInfo(new ComponentName(pkg,name),0).name);
        }
        assertEquals(pkg,pm.getServiceInfo(new ComponentName(c,PlaybackAccess.class),0).packageName);
    }
    @Test public void newClockResourceOpensViaItsOwnAuthority() throws Exception {
        Context c=RuntimeEnvironment.getApplication();
        Uri uri=new Uri.Builder().scheme("android.resource").authority(c.getPackageName())
                .appendPath(Integer.toString(R.raw.wake_tone)).build();
        try(InputStream in=c.getContentResolver().openInputStream(uri)){
            assertNotNull(in);byte[] header=new byte[12];assertEquals(12,in.read(header));
            assertEquals("RIFF",new String(header,0,4,"US-ASCII"));
            assertEquals("WAVE",new String(header,8,4,"US-ASCII"));
        }
    }
    @Test public void identicalUserAlarmIdsCreateIndependentPackageIntents() {
        Context c=RuntimeEnvironment.getApplication();
        Intent fresh=Timetable.identity(c,RingService.class,Timetable.FIRE,"same-alarm",123456L);
        assertEquals("app.hiro.clocknext.FIRE",fresh.getAction());
        assertEquals(new ComponentName("app.hiro.clocknext","app.hiro.clocknext.RingService"),fresh.getComponent());
        Intent old=new Intent(fresh).setAction("app.hiro.clock.FIRE").setComponent(new ComponentName("app.hiro.clock","app.hiro.clock.RingService"));
        PendingIntent original=PendingIntent.getForegroundService(c,7,old,PendingIntent.FLAG_IMMUTABLE);
        PendingIntent next=PendingIntent.getForegroundService(c,7,fresh,PendingIntent.FLAG_IMMUTABLE);
        assertNotEquals(original,next);next.cancel();
        assertNotNull(PendingIntent.getForegroundService(c,7,old,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_NO_CREATE));
    }
}

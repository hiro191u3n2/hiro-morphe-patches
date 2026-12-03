package app.hiro.volumeace;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.content.res.*;
import android.media.*;
import android.os.*;
import android.preference.PreferenceManager;
import android.view.*;
import android.widget.*;
import static org.junit.Assert.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.time.Duration;
import java.util.*;

@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=35)
public class VolumeTest {
    public static class TestService extends Service {
        @Override public IBinder onBind(Intent in){return null;}
    }
    private TestService service; private Handler h; private int reads;
    private Runnable stock; private SharedPreferences prefs;
    private void drain(int milliseconds) { Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(milliseconds)); }
    @Before public void init() {
        service=Robolectric.buildService(TestService.class).create().get();
        h=new Handler(Looper.getMainLooper());
        prefs=PreferenceManager.getDefaultSharedPreferences(service);
        prefs.edit().clear().putBoolean("keep_widget_updated",true).commit();
        Shadows.shadowOf((PowerManager)service.getSystemService(Context.POWER_SERVICE)).setIsInteractive(true);
        stock=new Runnable(){public void run(){reads++;VolumeMonitor.next(h,this,2500);}};
    }
    @After public void close() {VolumeMonitor.stop(service);}
    private void screen(boolean on){
        Shadows.shadowOf((PowerManager)service.getSystemService(Context.POWER_SERVICE)).setIsInteractive(on);
        service.sendBroadcast(new Intent(on?Intent.ACTION_SCREEN_ON:Intent.ACTION_SCREEN_OFF));drain(150);
    }
    @Test public void eventsFallbackSleepResumeAndStop() {
        VolumeMonitor.start(h,stock,service);drain(250);
        int start=reads;assertTrue(start>0);
        drain(500);assertEquals(start,reads);
        for(int i=0;i<6;i++)service.sendBroadcast(new Intent("android.media.VOLUME_CHANGED_ACTION"));
        drain(100);assertEquals(start+1,reads);
        drain(2500);assertEquals(start+2,reads);
        screen(false);int off=reads;
        assertFalse(VolumeMonitor.visible(true));drain(30000);
        service.sendBroadcast(new Intent("android.media.VOLUME_CHANGED_ACTION"));drain(150);
        assertEquals(off,reads);
        screen(true);assertTrue(VolumeMonitor.visible(true));assertTrue(reads>off);
        VolumeMonitor.start(h,stock,service);drain(250);int n=reads;drain(2500);assertEquals(n+1,reads);
        VolumeMonitor.stop(service);n=reads;drain(30000);assertEquals(n,reads);
    }
    @Test public void locksAndDisplayOnlyAtStartup(){
        for(String key:new String[]{"lock_ring","lock_media"}) {
            Shadows.shadowOf((PowerManager)service.getSystemService(Context.POWER_SERVICE)).setIsInteractive(false);
            prefs.edit().putBoolean(key,true).commit();
            VolumeMonitor.start(h,stock,service);drain(300);int n=reads;
            assertFalse(VolumeMonitor.visible(true));drain(5000);assertEquals(n+2,reads);
            VolumeMonitor.stop(service);prefs.edit().putBoolean(key,false).commit();
        }
        VolumeMonitor.start(h,stock,service);int n=reads;drain(30000);assertEquals(n,reads);
        screen(true);assertTrue(reads>n);
    }
    @Test public void sixRealRowsAndClicks() throws Exception {
        String name="it.braincrash.volumeace", path=System.getProperty("va.apk");
        Activity activity=Robolectric.buildActivity(Activity.class).setup().get();
        ApplicationInfo app=new ApplicationInfo();app.packageName=name;app.sourceDir=app.publicSourceDir=path;
        PackageInfo pkg=new PackageInfo();pkg.packageName=name;pkg.applicationInfo=app;
        Shadows.shadowOf(activity.getPackageManager()).installPackage(pkg);
        AssetManager assets=AssetManager.class.getConstructor().newInstance();
        assertTrue((Integer)AssetManager.class.getMethod("addAssetPath",String.class).invoke(assets,path)>0);
        Configuration cfg=new Configuration(activity.getResources().getConfiguration());
        cfg.setLocale(Locale.JAPANESE);
        Resources res=new Resources(assets,activity.getResources().getDisplayMetrics(),cfg);
        Resources.Theme theme=res.newTheme(); theme.applyStyle(android.R.style.Theme_Material,true);
        Context c=new ContextWrapper(activity) {
            @Override public String getPackageName(){return name;}
            @Override public Resources getResources(){return res;}
            @Override public Resources.Theme getTheme(){return theme;}
            @Override public AssetManager getAssets(){return assets;}
            @Override public ApplicationInfo getApplicationInfo(){return app;}
            @Override public Context createApplicationContext(ApplicationInfo a,int flags){return this;}
            @Override public Context createPackageContext(String s,int flags){return this;}
        };
        AudioManager audio=(AudioManager)c.getSystemService(Context.AUDIO_SERVICE);
        int[] streams={2,5,3,4,0,1};
        String[] keys={"ring","notification","media","alarm","voice","system"};
        String[] labels={"着信音","通知音","メディア","アラーム","通話音量","システム"};
        audio.setRingerMode(AudioManager.RINGER_MODE_NORMAL);
        for(int i=0;i<6;i++)audio.setStreamVolume(streams[i],i==2?4:i==3||i==4?audio.getStreamMaxVolume(streams[i]):0,0);
        RemoteViews rv=AmberWidget.render(c);
        View hierarchy=LayoutInflater.from(activity).cloneInContext(c).inflate(res.getLayout(AmberWidget.id(c,"layout","panel")),null);
        rv.reapply(c,hierarchy);
        assertEquals(11,((LinearLayout)hierarchy).getChildCount());
        for(int i=0;i<6;i++){
            assertEquals(labels[i],res.getString(AmberWidget.id(c,"string",keys[i])));
            TextView tv=hierarchy.findViewById(AmberWidget.id(c,"id","value_"+keys[i]));
            int volume=audio.getStreamVolume(streams[i]),max=audio.getStreamMaxVolume(streams[i]);
            String expected=volume==0 || audio.isStreamMute(streams[i]) ? "消音":Math.round(volume*100f/max)+"%";
            assertEquals(expected,tv.getText().toString());
            View row=hierarchy.findViewById(AmberWidget.id(c,"id","row_"+keys[i]));
            assertTrue(row.getContentDescription().toString().startsWith(labels[i]));
            assertTrue(row.hasOnClickListeners());
            assertNotNull(((ImageView)hierarchy.findViewById(AmberWidget.id(c,"id","bar_"+keys[i]))).getDrawable());
        }
    }
}

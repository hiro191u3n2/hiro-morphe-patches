package app.hiro.volumeace;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.res.AssetManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.media.AudioManager;
import android.preference.PreferenceManager;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.TextView;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowAppWidgetManager;
import org.robolectric.shadows.ShadowAudioManager;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=37,shadows={WidgetDisplayAuditTest.Host.class,WidgetDisplayAuditTest.Audio.class})
public class WidgetDisplayAuditTest {
    @Implements(AppWidgetManager.class)
    public static class Host extends ShadowAppWidgetManager {
        static int rejected, inventoryFailures, deliveries;
        static int[] amberIds;
        static final Map<Integer,RemoteViews> full=new HashMap<>(), partial=new HashMap<>();
        @Implementation protected int[] getAppWidgetIds(ComponentName provider){
            if(inventoryFailures>0){inventoryFailures--;throw new IllegalStateException("host unavailable");}
            return provider.getClassName().equals(AmberWidget.class.getName()) ? amberIds : new int[]{81};
        }
        @Implementation protected void updateAppWidget(int id,RemoteViews view) {
            deliveries++;
            if(id==rejected)throw new IllegalStateException("host failed for one widget");
            full.put(id,view);
        }
        @Implementation protected void partiallyUpdateAppWidget(int id,RemoteViews view) {
            if(id==rejected)throw new IllegalStateException("host failed for one widget");
            partial.put(id,view);
        }
    }
    @Implements(AudioManager.class)
    public static class Audio extends ShadowAudioManager {
        static int alarm, voice, media, failures;
        static boolean mute;
        @Implementation protected int getStreamMinVolume(int s){return s==4 ? 2 : s==0 ? 1 : 0;}
        @Implementation protected int getStreamMaxVolume(int s){return s==4 ? 6 : s==0 ? 5 : 10;}
        @Implementation protected int getStreamVolume(int s){
            if(failures>0){failures--;throw new IllegalStateException("audio server restarting");}
            return s==4 ? alarm : s==0 ? voice : s==3 ? media : 4;
        }
        @Implementation protected boolean isStreamMute(int s){return mute && s==0;}
    }
    private Activity activity;
    private int legacyBroadcasts;
    private boolean rejectBroadcast;
    private Context context(Locale language) throws Exception {
        String pkg="it.braincrash.volumeace", path=System.getProperty("va.apk");
        ApplicationInfo info=new ApplicationInfo(); info.packageName=pkg;info.sourceDir=info.publicSourceDir=path;
        PackageInfo installed=new PackageInfo();installed.packageName=pkg;installed.applicationInfo=info;
        Shadows.shadowOf(activity.getPackageManager()).installPackage(installed);
        AssetManager assets=AssetManager.class.getConstructor().newInstance();
        assertTrue((Integer)AssetManager.class.getMethod("addAssetPath",String.class).invoke(assets,path)>0);
        Configuration cfg=new Configuration(activity.getResources().getConfiguration());cfg.setLocale(language);
        Resources res=new Resources(assets,activity.getResources().getDisplayMetrics(),cfg);
        Resources.Theme theme=res.newTheme();theme.applyStyle(android.R.style.Theme_Material,true);
        return new ContextWrapper(activity) {
            @Override public Resources getResources(){return res;}
            @Override public Resources.Theme getTheme(){return theme;}
            @Override public AssetManager getAssets(){return assets;}
            @Override public String getPackageName(){return pkg;}
            @Override public ApplicationInfo getApplicationInfo(){return info;}
            // The test's app context also carries the package and resources of the signed APK.
            @Override public Context getApplicationContext(){return this;}
            @Override public Context createApplicationContext(ApplicationInfo a,int flags){return this;}
            @Override public Context createPackageContext(String name,int flags){return this;}
            @Override public void sendBroadcast(Intent i){
                if(rejectBroadcast)throw new IllegalStateException("broadcast unavailable");
                legacyBroadcasts++;
            }
        };
    }
    private View inflate(Context c){
        return LayoutInflater.from(activity).cloneInContext(c).inflate(AmberWidget.id(c,"layout","panel"),null);
    }
    private static String text(Context c,View v,String key){
        return ((TextView)v.findViewById(AmberWidget.id(c,"id",key))).getText().toString();
    }
    @Before public void init() {
        activity=Robolectric.buildActivity(Activity.class).setup().get();
        Shadows.shadowOf((android.os.PowerManager)activity.getSystemService(Context.POWER_SERVICE)).setIsInteractive(true);
        Shadows.shadowOf((android.app.KeyguardManager)activity.getSystemService(Context.KEYGUARD_SERVICE)).setKeyguardLocked(false);
        Host.amberIds=new int[]{71,72};Host.deliveries=0;
        Host.rejected=0;Host.inventoryFailures=0;Host.full.clear();Host.partial.clear();
        new AmberWidget().onDeleted(activity,new int[]{71,72});
        Audio.alarm=3;Audio.voice=1;Audio.media=5;Audio.failures=0;Audio.mute=false;
    }
    @Test public void alarmAndCallUseTheSameNonzeroMinimumAsTheSlider() throws Exception {
        Context c=context(Locale.JAPANESE);View v=inflate(c);VolumeLevels levels=new VolumeLevels();
        int[][] inputs={{2,1},{3,2},{4,3},{6,5}};
        int[] expected={0,25,50,100};
        for(int i=0;i<inputs.length;i++){
            Audio.alarm=inputs[i][0];Audio.voice=inputs[i][1];levels.read(c,VolumeLevels.ALL);
            AmberWidget.render(c,levels.percent,VolumeLevels.ALL,true).reapply(c,v);
            assertEquals(expected[i]+"%",text(c,v,"value_alarm"));
            assertEquals(expected[i]+"%",text(c,v,"value_voice"));
            assertEquals("通話音量 "+expected[i]+"%",v.findViewById(AmberWidget.id(c,"id","row_voice")).getContentDescription());
            assertEquals("50%",text(c,v,"value_media"));
        }
        Audio.mute=true;
        levels.read(c,VolumeLevels.maskForStream(0));
        AmberWidget.render(c,levels.percent,VolumeLevels.maskForStream(0),false).reapply(c,v);
        assertEquals("",text(c,v,"value_voice"));
        assertEquals("通話音量 消音",v.findViewById(AmberWidget.id(c,"id","row_voice")).getContentDescription());
    }
    @Test public void fullReapplyChangesVisibleTitlesTogetherWithSpokenLanguage() throws Exception {
        Context en=context(Locale.ENGLISH), jp=context(Locale.JAPANESE);
        int[] value={10,20,30,40,50,60};
        View v=inflate(en);
        AmberWidget.render(en,value,VolumeLevels.ALL,true).reapply(en,v);
        assertEquals("Notifications",text(en,v,"label_notification"));
        AmberWidget.render(jp,value,VolumeLevels.ALL,true).reapply(jp,v);
        assertEquals("通知音",text(jp,v,"label_notification"));
        assertEquals("通知音 20%",v.findViewById(AmberWidget.id(jp,"id","row_notification")).getContentDescription());
    }
    @Test public void rejectedInstanceCannotBlockSiblingsOrPreventAFutureFullRetry() throws Exception {
        Context c=context(Locale.JAPANESE);AppWidgetManager manager=AppWidgetManager.getInstance(c);
        PreferenceManager.getDefaultSharedPreferences(c).edit().putBoolean("keep_widget_updated",false).commit();
        AmberWidget provider=new AmberWidget();
        Host.rejected=71;
        provider.onUpdate(c,manager,new int[]{71,72});
        assertTrue("second placement must still receive full state",Host.full.containsKey(72));
        Host.rejected=0;Host.full.clear();Audio.media=8;
        AmberWidget.refresh(c);
        assertTrue(Host.full.containsKey(71));assertTrue(Host.partial.containsKey(72));
        Host.rejected=71;Host.full.clear();Host.partial.clear();Audio.media=7;
        AmberWidget.refresh(c);
        assertTrue(Host.partial.containsKey(72));
        Host.rejected=0;Host.partial.clear();
        AmberWidget.refresh(c);
        assertTrue("failed partial must recover by full update",Host.full.containsKey(71));
        assertTrue(Host.partial.isEmpty());
    }
    @Test public void stockActivityAndBindSurviveAudioInventoryAndBroadcastFailures() throws Exception {
        Context c=context(Locale.JAPANESE);AppWidgetManager manager=AppWidgetManager.getInstance(c);
        PreferenceManager.getDefaultSharedPreferences(c).edit().putBoolean("keep_widget_updated",false).commit();
        Intent original=new Intent("it.braincrash.volumeace.VOLUME_CHANGED").setClassName(c,"it.braincrash.volumeace.bWidget");
        Host.inventoryFailures=1;
        AmberWidget.forward(c,original);
        assertEquals("when the inventory is unknown deliver the original explicit broadcast",1,legacyBroadcasts);
        assertTrue(Host.full.containsKey(71));
        Host.partial.clear();Audio.media=6;rejectBroadcast=true;
        AmberWidget.forward(c,original);
        assertTrue("failure delivering to the legacy provider must not block Amber",Host.partial.containsKey(72));
        Audio.failures=1;
        new AmberWidget().onUpdate(c,manager,new int[]{71});
        Host.full.clear();AmberWidget.refresh(c);
        assertTrue("a failed bind is retried as a full bind",Host.full.containsKey(71));
    }
    @Test public void failedOptOutBindRetriesOnceForOnlyRemainingUnboundPlacements() throws Exception {
        Context c=context(Locale.JAPANESE);
        PreferenceManager.getDefaultSharedPreferences(c).edit().putBoolean("keep_widget_updated",false).commit();
        AppWidgetManager manager=AppWidgetManager.getInstance(c);
        AmberWidget provider=new AmberWidget();
        Host.amberIds=new int[]{71,72,73};
        provider.onUpdate(c,manager,new int[]{73});
        Host.full.clear();
        Audio.failures=1;
        provider.onUpdate(c,manager,new int[]{71,72});
        assertTrue(Host.full.isEmpty());
        Host.amberIds=new int[]{72,73};
        provider.onDeleted(c,new int[]{71});
        advance(1000);
        assertEquals(java.util.Set.of(72),Host.full.keySet());
        assertTrue(Host.partial.isEmpty());
        Host.full.clear();
        Host.rejected=72;
        int before=Host.deliveries;
        provider.onUpdate(c,manager,new int[]{72});
        advance(10000);
        assertEquals("one immediate attempt and one non-recurring retry",before+2,Host.deliveries);
    }
    @org.junit.After public void settleOneShotRetries(){advance(1000);}
    private void advance(long millis) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(millis));
    }
}

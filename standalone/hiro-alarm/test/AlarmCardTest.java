package app.hiro.clock;
import static org.junit.Assert.*;
import android.app.*;
import android.content.*;
import android.content.res.*;
import android.content.pm.*;
import android.view.*;
import android.widget.*;
import android.provider.MediaStore;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.File;

@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=35)
public class AlarmCardTest {
    @Test public void requestTargetsOnlyAppleAndKeepsJapaneseName() {
        Intent i=AppleMusicRequest.playlist("  朝の曲  ");
        assertEquals("com.apple.android.music",i.getPackage());
        assertEquals(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH,i.getAction());
        assertEquals("朝の曲",i.getStringExtra("query"));
        assertEquals("朝の曲",i.getStringExtra("android.intent.extra.playlist"));
        assertEquals("android.media.intent.focus.PLAYLIST",i.getStringExtra(MediaStore.EXTRA_MEDIA_FOCUS));
    }
    @Test(expected=IllegalArgumentException.class) public void blankPlaylistDoesNotPlayLastSong() {
        AppleMusicRequest.playlist("  ");
    }
    @Test public void bothStatesInHost() throws Exception {
        String pkg="app.hiro.clock", path=new File(System.getProperty("hiro.resource.apk", "work/build/resources.apk")).getAbsolutePath();
        Activity host=Robolectric.buildActivity(Activity.class).setup().get();
        ApplicationInfo info=new ApplicationInfo();info.packageName=pkg;info.sourceDir=info.publicSourceDir=path;
        PackageInfo pi=new PackageInfo();pi.packageName=pkg;pi.applicationInfo=info;
        Shadows.shadowOf(host.getPackageManager()).installPackage(pi);
        AssetManager assets=AssetManager.class.getConstructor().newInstance();
        assertTrue((Integer)AssetManager.class.getMethod("addAssetPath",String.class).invoke(assets,path)>0);
        Resources res=new Resources(assets,host.getResources().getDisplayMetrics(),host.getResources().getConfiguration());
        Resources.Theme theme=res.newTheme();theme.applyStyle(android.R.style.Theme_Material,true);
        Context ctx=new ContextWrapper(host){
            @Override public String getPackageName(){return pkg;}
            @Override public Resources getResources(){return res;}
            @Override public Resources.Theme getTheme(){return theme;}
            @Override public AssetManager getAssets(){return assets;}
            @Override public ApplicationInfo getApplicationInfo(){return info;}
            @Override public Context createPackageContext(String name,int flags){return this;}
        };
        PendingIntent edit=PendingIntent.getActivity(ctx,1,new Intent("app.hiro.clock.EDIT"),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent toggle=PendingIntent.getBroadcast(ctx,2,new Intent("app.hiro.clock.TOGGLE"),PendingIntent.FLAG_IMMUTABLE);
        for(boolean enabled:new boolean[]{true,false}){
            RemoteViews rv=AlarmCard.display(ctx,7,30,enabled,edit,toggle);
            View v=LayoutInflater.from(host).cloneInContext(ctx).inflate(res.getLayout(rv.getLayoutId()),null);
            rv.reapply(ctx,v);
            TextView time=v.findViewById(res.getIdentifier("hiro_alarm_time","id",pkg));
            TextView state=v.findViewById(res.getIdentifier("hiro_alarm_state","id",pkg));
            TextClock now=v.findViewById(res.getIdentifier("hiro_clock_now_time","id",pkg));
            assertEquals("07:30",time.getText().toString());
            assertEquals(enabled?"オン":"オフ",state.getText().toString());
            assertEquals(enabled?0xffffffff:0xffd1d3d5,time.getCurrentTextColor());
            assertEquals("HH:mm",now.getFormat24Hour().toString());
            assertTrue(v.findViewById(res.getIdentifier("hiro_alarm_toggle","id",pkg)).hasOnClickListeners());
        }
    }
}

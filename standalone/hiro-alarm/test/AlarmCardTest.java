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
        assertEquals("vnd.android.cursor.item/playlist",i.getStringExtra(MediaStore.EXTRA_MEDIA_FOCUS));
    }
    @Test(expected=IllegalArgumentException.class) public void blankPlaylistDoesNotPlayLastSong() {
        AppleMusicRequest.playlist("  ");
    }
    private static android.graphics.Rect bounds(ViewGroup root,View child){
        android.graphics.Rect r=new android.graphics.Rect(0,0,child.getWidth(),child.getHeight());
        root.offsetDescendantRectToMyCoords(child,r);
        return r;
    }
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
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
            long delay=167*3600000L+59*60000L+59000;
            long due=System.currentTimeMillis()+delay;
            RemoteViews rv=AlarmCard.display(ctx,7,30,enabled,due,edit,toggle);
            View v=LayoutInflater.from(host).cloneInContext(ctx).inflate(res.getLayout(rv.getLayoutId()),null);
            rv.reapply(ctx,v);
            TextView time=v.findViewById(res.getIdentifier("hiro_alarm_time","id",pkg));
            TextView state=v.findViewById(res.getIdentifier("hiro_alarm_state","id",pkg));
            Chronometer remaining=v.findViewById(res.getIdentifier("hiro_alarm_remaining","id",pkg));
            assertEquals("07:30",time.getText().toString());
            assertEquals(enabled?"オン":"オフ",state.getText().toString());
            assertEquals(enabled?0xffffffff:0xffd1d3d5,time.getCurrentTextColor());
            assertTrue(remaining.isCountDown());
            assertEquals(enabled?View.VISIBLE:View.GONE,remaining.getVisibility());
            assertEquals(enabled?delay:0,remaining.getBase()-android.os.SystemClock.elapsedRealtime(),10);
            if(enabled){
                assertEquals("あと %1$s",remaining.getFormat());
                remaining.setText("あと 167:59:59"); // Largest weekly value in the smallest host.
            }
            View toggleArea=v.findViewById(res.getIdentifier("hiro_alarm_toggle","id",pkg));
            assertTrue(toggleArea.hasOnClickListeners());
            View thumb=v.findViewById(res.getIdentifier("hiro_alarm_thumb","id",pkg));
            float d=res.getDisplayMetrics().density;
            for(int[] size:new int[][]{{120,48},{150,52},{180,76},{240,120}}){
                int w=Math.round(size[0]*d),h=Math.round(size[1]*d);
                v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
                v.layout(0,0,w,h);
                ViewGroup root=(ViewGroup)v;
                android.graphics.Rect digits=bounds(root,time),track=bounds(root,thumb);
                android.graphics.Rect clock=bounds(root,remaining),label=bounds(root,state);
                assertTrue("primary row height "+size[1]+" density "+d+" digits "+digits+" switch "+track+" clock "+clock+" label "+label,digits.height()>=track.height());
                assertEquals("switch centered on time "+size[1],digits.exactCenterY(),track.exactCenterY(),1);
                assertEquals("time content centered",android.view.Gravity.CENTER_VERTICAL,
                    time.getGravity() & android.view.Gravity.VERTICAL_GRAVITY_MASK);
                if(enabled)assertEquals("lower row aligned",clock.exactCenterY(),label.exactCenterY(),1);
                assertEquals("label stays under switch",track.exactCenterX(),label.exactCenterX(),1);
                android.graphics.Rect ink=new android.graphics.Rect();
                time.getPaint().getTextBounds("07:30",0,5,ink);
                float inkCenter=digits.top+time.getBaseline()+ink.exactCenterY();
                assertEquals("switch and visible digits",inkCenter,track.exactCenterY(),Math.max(2*d,time.getTextSize()*0.09f));
                if(enabled){
                    assertTrue("remaining time fits "+size[0],remaining.getPaint().measureText(remaining.getText().toString())<=clock.width()+1);
                    assertTrue("separate primary and secondary rows",digits.bottom<=clock.top+1);
                }
                assertTrue("label within card",label.bottom<=h && label.height()>0);
                assertTrue("switch and state tappable",bounds(root,toggleArea).contains(track)
                    && bounds(root,toggleArea).contains(label));
                assertTrue("time within edit area",digits.right<=bounds(root,toggleArea).left);
            }
        }
    }
}

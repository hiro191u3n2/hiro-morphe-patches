package app.hiro.clocknext;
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
    @Test public void alarmAndVibrationStatesFitAllHostSizes() throws Exception {
        String pkg="app.hiro.clocknext", path=new File(System.getProperty("hiro.resource.apk", "work/build/resources.apk")).getAbsolutePath();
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
        PendingIntent edit=PendingIntent.getActivity(ctx,1,new Intent("app.hiro.clocknext.EDIT"),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent toggle=PendingIntent.getBroadcast(ctx,2,new Intent("app.hiro.clocknext.TOGGLE"),PendingIntent.FLAG_IMMUTABLE);
        for(boolean enabled:new boolean[]{true,false}){
            for(boolean vibrate:new boolean[]{true,false}){
                RemoteViews rv=AlarmCard.withMinutes(ctx,7,30,enabled,vibrate,enabled?168*60:0,edit,toggle);
                View v=LayoutInflater.from(host).cloneInContext(ctx).inflate(res.getLayout(rv.getLayoutId()),null);
                rv.reapply(ctx,v);
                TextView time=v.findViewById(res.getIdentifier("hiro_alarm_time","id",pkg));
                ImageView icon=v.findViewById(res.getIdentifier("hiro_vibration_icon","id",pkg));
                Chronometer remaining=v.findViewById(res.getIdentifier("hiro_alarm_remaining","id",pkg));
                assertEquals("07:30",time.getText().toString());
                assertEquals(res.getIdentifier(vibrate?"widget_vibration_on":"widget_vibration_off","drawable",pkg),
                    Shadows.shadowOf(icon.getDrawable()).getCreatedFromResId());
                assertEquals(View.VISIBLE,icon.getVisibility());
                assertEquals(enabled?0xffffffff:0xffd1d3d5,time.getCurrentTextColor());

                assertEquals(enabled?View.VISIBLE:View.GONE,remaining.getVisibility());
                assertEquals(enabled?"あと 168時間":"",remaining.getText().toString());
                if(enabled)remaining.setText("あと 167時間59分"); // Longest weekly label in the smallest host.
                View toggleArea=v.findViewById(res.getIdentifier("hiro_alarm_toggle","id",pkg));
                assertTrue(toggleArea.hasOnClickListeners());
                assertEquals("アラーム "+(enabled?"オン":"オフ")+"、バイブレーション "+(vibrate?"オン":"オフ"),
                    toggleArea.getContentDescription());
                View thumb=v.findViewById(res.getIdentifier("hiro_alarm_thumb","id",pkg));
                float d=res.getDisplayMetrics().density;
                for(int[] size:new int[][]{{120,48},{150,52},{180,76},{240,120}}){
                    int w=Math.round(size[0]*d),h=Math.round(size[1]*d);
                    v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
                    v.layout(0,0,w,h);
                    ViewGroup root=(ViewGroup)v;
                    android.graphics.Rect digits=bounds(root,time),track=bounds(root,thumb);
                    android.graphics.Rect clock=bounds(root,remaining),symbol=bounds(root,icon);
                    assertTrue("primary row height "+size[1]+" density "+d+" digits "+digits+" switch "+track+" clock "+clock+" symbol "+symbol,digits.height()>=track.height());
                    assertEquals("switch centered on time "+size[1],digits.exactCenterY(),track.exactCenterY(),1);
                    assertEquals("time content centered",android.view.Gravity.CENTER_VERTICAL,
                        time.getGravity() & android.view.Gravity.VERTICAL_GRAVITY_MASK);
                    if(enabled)assertEquals("lower row aligned",clock.exactCenterY(),symbol.exactCenterY(),1);
                    assertEquals("vibration icon stays under switch",track.exactCenterX(),symbol.exactCenterX(),1);
                    android.graphics.Rect ink=new android.graphics.Rect();
                    time.getPaint().getTextBounds("07:30",0,5,ink);
                    float inkCenter=digits.top+time.getBaseline()+ink.exactCenterY();
                    assertEquals("switch and visible digits",inkCenter,track.exactCenterY(),Math.max(2*d,time.getTextSize()*0.09f));
                    if(enabled){
                        assertTrue("remaining time fits "+size[0]+" width="+clock.width()+" ink="+remaining.getPaint().measureText(remaining.getText().toString()),remaining.getPaint().measureText(remaining.getText().toString())<=clock.width()+1);
                        assertTrue("separate primary and secondary rows",digits.bottom<=clock.top+1);
                    }
                    assertTrue("icon within card",symbol.bottom<=h && symbol.height()>=17*d);
                    assertTrue("switch and state tappable",bounds(root,toggleArea).contains(track)
                        && bounds(root,toggleArea).contains(symbol));
                    assertTrue("time within edit area",digits.right<=bounds(root,toggleArea).left);
                }
            }
        }
    }
}

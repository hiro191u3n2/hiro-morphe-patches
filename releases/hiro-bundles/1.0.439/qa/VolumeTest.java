package app.hiro.volumeace;

import android.app.*;
import android.appwidget.*;
import org.robolectric.shadows.ShadowAppWidgetManager;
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
    @Implements(AudioManager.class)
    public static class MeasuredAudio extends org.robolectric.shadows.ShadowAudioManager {
        static final List<Integer> streams=new ArrayList<>(), maxima=new ArrayList<>();
        static final Map<Integer,Integer> overrides=new HashMap<>();
        static int modes;
        static AudioDeviceCallback route;
        @Implementation protected int getStreamVolume(int stream) {
            streams.add(stream);
            return overrides.containsKey(stream)?overrides.get(stream):super.getStreamVolume(stream);
        }
        @Implementation protected int getStreamMaxVolume(int stream) {maxima.add(stream);return super.getStreamMaxVolume(stream);}
        @Implementation protected int getRingerMode() {modes++;return super.getRingerMode();}
        @Implementation protected void registerAudioDeviceCallback(AudioDeviceCallback cb,Handler h){route=cb;}
        @Implementation protected void unregisterAudioDeviceCallback(AudioDeviceCallback cb){assertSame(route,cb);route=null;}
        static void resetCounts(){streams.clear();maxima.clear();modes=0;}
    }
    private void expectStreams(Integer... streams) {
        assertEquals(Arrays.asList(streams),MeasuredAudio.streams);
        assertEquals(Arrays.asList(streams),MeasuredAudio.maxima);
        MeasuredAudio.resetCounts();
    }
    private void broadcast(int stream) {
        service.sendBroadcast(new Intent("android.media.VOLUME_CHANGED_ACTION").putExtra("android.media.EXTRA_VOLUME_STREAM_TYPE",stream));
    }
    private void startMeasured(){
        MeasuredAudio.resetCounts();MeasuredAudio.overrides.clear();
        MeasuredAudio.overrides.put(3,1);
        VolumeMonitor.start(h,stock,service);drain(60);expectStreams(2,5,3,4,0,1);
    }
    @Test @Config(shadows=MeasuredAudio.class) public void targetedEventsAndAdaptiveCadence() {
        startMeasured();drain(14999);expectStreams();drain(1);expectStreams(2,5,3,4,0,1);
        MeasuredAudio.overrides.put(3,2);
        for(int i=0;i<5;i++)broadcast(3);
        drain(59);expectStreams();drain(1);
        assertEquals(0,MeasuredAudio.modes);expectStreams(3);
        for(int i=0;i<4;i++){
            drain(2499);expectStreams();drain(1);expectStreams(2,5,3,4,0,1);
        }
        // A missed broadcast must be picked up by the long-interval reconciliation.
        MeasuredAudio.overrides.put(3,3);
        drain(14999);expectStreams();drain(1);expectStreams(2,5,3,4,0,1);
        drain(2500);expectStreams(2,5,3,4,0,1);
        assertEquals("display-only monitoring must not run stock's six-stream sweep",0,reads);
    }
    @Test @Config(shadows=MeasuredAudio.class) public void ringerAliasBatchRouteAndUnknownStream(){
        startMeasured();
        service.sendBroadcast(new Intent(AudioManager.RINGER_MODE_CHANGED_ACTION));drain(62);
        assertEquals(1,MeasuredAudio.modes);expectStreams(2,5);
        service.sendBroadcast(new Intent("android.media.VOLUME_CHANGED_ACTION")
                .putExtra("android.media.EXTRA_VOLUME_STREAM_TYPE",4).putExtra("android.media.EXTRA_VOLUME_STREAM_TYPE_ALIAS",3));
        broadcast(0);drain(62);expectStreams(3,4,0);
        service.sendBroadcast(new Intent("android.media.STREAM_MUTE_CHANGED_ACTION")
                .putExtra("android.media.EXTRA_VOLUME_STREAM_TYPE",1));drain(62);expectStreams(1);
        broadcast(-1);drain(62);expectStreams(2,5,3,4,0,1);
        MeasuredAudio.route.onAudioDevicesAdded(new AudioDeviceInfo[0]);drain(62);expectStreams(2,5,3,4,0,1);
    }
    private void keyguard(boolean locked){
        Shadows.shadowOf((KeyguardManager)service.getSystemService(Context.KEYGUARD_SERVICE)).setKeyguardLocked(locked);
    }
    @Test @Config(shadows=MeasuredAudio.class) public void lockScreenPauseUnlockAndStop(){
        startMeasured();broadcast(3);
        keyguard(true);screen(false);screen(true);assertNull(MeasuredAudio.route);
        broadcast(3);drain(31000);expectStreams();
        keyguard(false);service.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));drain(60);
        assertNotNull(MeasuredAudio.route);expectStreams(2,5,3,4,0,1);
        // Losing visibility while already awake must cancel any queued read.
        broadcast(3);drain(10);keyguard(true);drain(100);expectStreams();assertNull(MeasuredAudio.route);
        VolumeMonitor.stop(service);VolumeMonitor.start(h,stock,service);drain(31000);expectStreams();
        keyguard(false);service.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));drain(60);expectStreams(2,5,3,4,0,1);
        VolumeMonitor.start(h,stock,service);drain(60);expectStreams(2,5,3,4,0,1);
        drain(15000);expectStreams(2,5,3,4,0,1);
        VolumeMonitor.stop(service);drain(31000);expectStreams();assertNull(MeasuredAudio.route);
    }
    @Test @Config(shadows=MeasuredAudio.class) public void audioLocksKeepIndependentCadence(){
        keyguard(true);
        for(String key:new String[]{"lock_ring","lock_media"}) {
            prefs.edit().putBoolean(key,true).commit();MeasuredAudio.resetCounts();
            VolumeMonitor.start(h,stock,service);drain(1);int n=reads;
            drain(5000);assertEquals(n+2,reads);expectStreams();
            screen(false);drain(5000);assertEquals(n+4,reads);expectStreams();
            VolumeMonitor.stop(service);prefs.edit().putBoolean(key,false).commit();screen(true);
        }
        VolumeMonitor.start(h,stock,service);int n=reads;drain(30000);assertEquals(n,reads);expectStreams();
        keyguard(false);service.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));drain(60);expectStreams(2,5,3,4,0,1);
    }
    @Implements(AppWidgetManager.class)
    public static class RecordingManager extends ShadowAppWidgetManager {
        static final Map<Integer,RemoteViews> full=new HashMap<>(), partial=new HashMap<>();
        static int[] placed={};
        @Implementation protected void updateAppWidget(int id,RemoteViews r){full.put(id,r);}
        @Implementation protected void partiallyUpdateAppWidget(int id,RemoteViews r){partial.put(id,r);}
        @Implementation protected int[] getAppWidgetIds(ComponentName provider){
            return provider.getClassName().equals(AmberWidget.class.getName()) ? placed : new int[0];
        }
    }
    private Activity activity;
    private Context fromApk(float scale) throws Exception {
        String name="it.braincrash.volumeace", path=System.getProperty("va.apk");
        activity=Robolectric.buildActivity(Activity.class).setup().get();
        ApplicationInfo app=new ApplicationInfo();app.packageName=name;app.sourceDir=app.publicSourceDir=path;
        PackageInfo pkg=new PackageInfo();pkg.packageName=name;pkg.applicationInfo=app;
        Shadows.shadowOf(activity.getPackageManager()).installPackage(pkg);
        AssetManager assets=AssetManager.class.getConstructor().newInstance();
        assertTrue((Integer)AssetManager.class.getMethod("addAssetPath",String.class).invoke(assets,path)>0);
        Configuration cfg=new Configuration(activity.getResources().getConfiguration());
        cfg.setLocale(Locale.JAPANESE);cfg.fontScale=scale;
        Resources res=new Resources(assets,activity.getResources().getDisplayMetrics(),cfg);
        Resources.Theme theme=res.newTheme(); theme.applyStyle(android.R.style.Theme_Material,true);
        return new ContextWrapper(activity) {
            @Override public String getPackageName(){return name;}
            @Override public Resources getResources(){return res;}
            @Override public Resources.Theme getTheme(){return theme;}
            @Override public AssetManager getAssets(){return assets;}
            @Override public ApplicationInfo getApplicationInfo(){return app;}
            @Override public Context createApplicationContext(ApplicationInfo a,int flags){return this;}
            @Override public Context createPackageContext(String s,int flags){return this;}
        };
    }
    private View inflate(Context c){
        return LayoutInflater.from(activity).cloneInContext(c).inflate(c.getResources().getLayout(AmberWidget.id(c,"layout","panel")),null);
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) public void sixRealRowsAndClicks() throws Exception {
      for(float scale:new float[]{1f,1.3f}){
        Context c=fromApk(scale);
        Resources res=c.getResources();
        AudioManager audio=(AudioManager)c.getSystemService(Context.AUDIO_SERVICE);
        int[] streams={2,5,3,4,0,1};
        String[] keys={"ring","notification","media","alarm","voice","system"};
        String[] labels={"着信音","通知音","メディア","アラーム","通話音量","システム"};
        audio.setRingerMode(AudioManager.RINGER_MODE_NORMAL);
        for(int i=0;i<6;i++)audio.setStreamVolume(streams[i],i==2?4:i==3||i==4?audio.getStreamMaxVolume(streams[i]):0,0);
        VolumeLevels sampled=new VolumeLevels();sampled.read(c,VolumeLevels.ALL);
        RemoteViews rv=AmberWidget.render(c,sampled.percent,63,true);
        View hierarchy=inflate(c);
        List<Intent> received=new ArrayList<>();
        rv.reapply(c,hierarchy,(view,pi,response)->{received.add(Shadows.shadowOf(pi).getSavedIntent());return true;});
        assertTrue(hierarchy.hasOnClickListeners());
        activity.setContentView(hierarchy);
        assertTrue(hierarchy.performClick());
        assertEquals("root click",1,received.size()); received.clear();
        assertEquals(6,((LinearLayout)hierarchy).getChildCount());
        for(int i=0;i<6;i++){
            assertEquals(labels[i],res.getString(AmberWidget.id(c,"string",keys[i])));
            TextView tv=hierarchy.findViewById(AmberWidget.id(c,"id","value_"+keys[i]));
            int volume=audio.getStreamVolume(streams[i]),max=audio.getStreamMaxVolume(streams[i]);
            String expected=volume==0 || audio.isStreamMute(streams[i]) ? "":Math.round(volume*100f/max)+"%";
            assertEquals(expected,tv.getText().toString());
            View row=hierarchy.findViewById(AmberWidget.id(c,"id","row_"+keys[i]));
            assertTrue(row.getContentDescription().toString().startsWith(labels[i]));
            assertFalse(row.hasOnClickListeners());
            assertNotNull(((ImageView)hierarchy.findViewById(AmberWidget.id(c,"id","bar_"+keys[i]))).getDrawable());
        }
        float density=res.getDisplayMetrics().density;
        for(int[] size:new int[][]{{88,138},{103,152},{122,180},{170,220}}) {
            int w=Math.round(size[0]*density),h=Math.round(size[1]*density);
            hierarchy.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
            hierarchy.layout(0,0,w,h);
            for(String key:keys){
                for(String prefix:new String[]{"label_","value_"}){
                    TextView tv=hierarchy.findViewById(AmberWidget.id(c,"id",prefix+key));
                    String where=size[0]+"x"+size[1]+"/"+scale+" "+tv.getText();
                    assertEquals(where,1,tv.getLineCount());
                    assertEquals(where,tv.getText().length(),tv.getLayout().getLineEnd(0));
                    assertTrue(where,tv.getPaint().measureText(tv.getText().toString())<=tv.getWidth()+1);
                    assertTrue(where+" height",tv.getLayout().getHeight()<=tv.getHeight()+1);
                }
            }
            for(int i=0;i<6;i++)tap(hierarchy,w/2,h*(2*i+1)/12);
            tap(hierarchy,1,1); tap(hierarchy,w-1,h-1);
        }
        assertEquals(32,received.size());
        for(Intent intent:received) {
            assertEquals("it.braincrash.volumeace.VolumeAce",intent.getComponent().getClassName());
            activity.setIntent(intent);assertEquals(0,AmberWidget.layoutForLaunch(activity,1));
        }
        activity.setIntent(new Intent(Intent.ACTION_MAIN));assertEquals(1,AmberWidget.layoutForLaunch(activity,1));
      }
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) public void blackSurfaceAndZeroTransitions() throws Exception {
        Context c=fromApk(1f);
        int mediaId=AmberWidget.id(c,"id","value_media");
        int mediaRow=AmberWidget.id(c,"id","row_media");
        View panel=inflate(c);
        View preview=LayoutInflater.from(activity).cloneInContext(c).inflate(c.getResources().getLayout(AmberWidget.id(c,"layout","preview")),null);
        for (View root:new View[]{panel,preview}) {
            android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(88,138,android.graphics.Bitmap.Config.ARGB_8888);
            bitmap.eraseColor(android.graphics.Color.MAGENTA);
            android.graphics.drawable.Drawable background=root.getBackground();
            background.setBounds(0,0,88,138);
            background.draw(new android.graphics.Canvas(bitmap));
            int[] pixels=new int[88*138];bitmap.getPixels(pixels,0,88,0,0,88,138);
            for(int pixel:pixels)assertEquals(android.graphics.Color.BLACK,pixel);
            assertEquals("",((TextView)root.findViewById(AmberWidget.id(c,"id","value_ring"))).getText().toString());
        }
        assertEquals("33%",((TextView)preview.findViewById(mediaId)).getText().toString());
        int[] values={-1,-1,33,100,100,-1};
        AmberWidget.render(c,values,63,true).reapply(c,panel);
        for(int level:new int[]{-1,67,0,33}){
            values[2]=level;
            AmberWidget.render(c,values,1<<2,false).reapply(c,panel);
            assertEquals(level>0?level+"%":"",((TextView)panel.findViewById(mediaId)).getText().toString());
            assertEquals("メディア "+(level<0?"消音":level+"%"),panel.findViewById(mediaRow).getContentDescription().toString());
            assertEquals("100%",((TextView)panel.findViewById(AmberWidget.id(c,"id","value_alarm"))).getText().toString());
        }
    }
    @Test @Config(shadows={RecordingManager.class,MeasuredAudio.class}) public void targetedSampleForPlacedWidgets() throws Exception {
        Context c=fromApk(1f); AppWidgetManager m=AppWidgetManager.getInstance(c);
        AmberWidget provider=new AmberWidget();provider.onDisabled(c);
        int[] ids={101,102};VolumeLevels levels=new VolumeLevels();
        RecordingManager.full.clear();RecordingManager.partial.clear();MeasuredAudio.overrides.clear();
        MeasuredAudio.overrides.put(3,1);MeasuredAudio.resetCounts();
        AmberWidget.sample(c,m,ids,false,VolumeLevels.ALL,levels);expectStreams(2,5,3,4,0,1);
        assertEquals(Set.of(101,102),RecordingManager.full.keySet());RecordingManager.full.clear();
        MeasuredAudio.overrides.put(3,0);
        AmberWidget.sample(c,m,ids,false,VolumeLevels.maskForStream(3),levels);expectStreams(3);
        assertEquals(Set.of(101,102),RecordingManager.partial.keySet());
        for(RemoteViews r:RecordingManager.partial.values()){
            assertEquals(3,r.getSequenceNumber());
            View view=inflate(c);r.reapply(c,view);
            assertEquals("メディア 消音",view.findViewById(AmberWidget.id(c,"id","row_media")).getContentDescription().toString());
            assertNull(view.findViewById(AmberWidget.id(c,"id","row_alarm")).getContentDescription());
        }
        RecordingManager.partial.clear();
        AmberWidget.sample(c,m,ids,false,VolumeLevels.maskForStream(3),levels);expectStreams(3);
        assertTrue(RecordingManager.partial.isEmpty());
        AmberWidget.sample(c,m,new int[]{101,102,103},false,VolumeLevels.maskForStream(3),levels);
        expectStreams(2,5,3,4,0,1);
        assertEquals(Set.of(103),RecordingManager.full.keySet());assertTrue(RecordingManager.partial.isEmpty());
        provider.onDisabled(c);
    }
    private void tap(View v,int x,int y){
        long now=SystemClock.uptimeMillis();
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
            MotionEvent e=MotionEvent.obtain(now,now,action,x,y,0);v.dispatchTouchEvent(e);e.recycle();
        }
        drain(20);
    }
    @Test @Config(shadows=RecordingManager.class) public void perInstancePartialAndRebind() throws Exception {
        Context c=fromApk(1); AppWidgetManager m=AppWidgetManager.getInstance(c);
        AmberWidget provider=new AmberWidget();provider.onDisabled(c);
        RecordingManager.full.clear();RecordingManager.partial.clear();RecordingManager.placed=new int[]{};
        AmberWidget.refresh(c);assertTrue(RecordingManager.full.isEmpty());
        RecordingManager.placed=new int[]{10,20};
        AmberWidget.refresh(c);assertEquals(2,RecordingManager.full.size());RecordingManager.full.clear();
        AmberWidget.refresh(c);assertTrue(RecordingManager.full.isEmpty());assertTrue(RecordingManager.partial.isEmpty());
        AudioManager audio=(AudioManager)c.getSystemService(Context.AUDIO_SERVICE);
        int max=audio.getStreamMaxVolume(3);
        audio.setStreamVolume(3,audio.getStreamVolume(3)==max?max-1:max,0);
        AmberWidget.refresh(c);assertEquals(2,RecordingManager.partial.size());assertTrue(RecordingManager.full.isEmpty());
        for(RemoteViews changes:RecordingManager.partial.values()){
            assertEquals(3,changes.getSequenceNumber());
            View v=inflate(c);changes.reapply(c,v);
            for(String key:new String[]{"ring","notification","alarm","voice","system"})
                assertEquals("",((TextView)v.findViewById(AmberWidget.id(c,"id","value_"+key))).getText().toString());
            assertFalse(((TextView)v.findViewById(AmberWidget.id(c,"id","value_media"))).getText().toString().isEmpty());
        }
        RecordingManager.partial.clear();AmberWidget.refresh(c);assertTrue(RecordingManager.partial.isEmpty());
        provider.onAppWidgetOptionsChanged(c,m,20,new Bundle());assertEquals(Set.of(20),RecordingManager.full.keySet());
        RecordingManager.full.clear();provider.onDeleted(c,new int[]{10});AmberWidget.refresh(c);
        assertEquals(Set.of(10),RecordingManager.full.keySet());assertTrue(RecordingManager.partial.isEmpty());
        RecordingManager.full.clear();provider.onDisabled(c);AmberWidget.refresh(c);assertEquals(2,RecordingManager.full.size());
    }
}

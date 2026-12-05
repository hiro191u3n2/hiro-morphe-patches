package app.hiro.volumeace;

import android.app.*;
import android.app.Service;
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

@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=35,shadows=VolumeTest.RecordingManager.class)
public class VolumeTest {
    public static class TestService extends Service {
        Context widgetContext;
        @Override public IBinder onBind(Intent in){return null;}
        @Override public Resources getResources(){return widgetContext==null ? super.getResources() : widgetContext.getResources();}
        @Override public String getPackageName(){return widgetContext==null ? super.getPackageName() : widgetContext.getPackageName();}

    }
    public static class TestPreferences extends android.preference.PreferenceActivity {}
    private TestService service; private Handler h; private int reads;
    private Runnable stock; private SharedPreferences prefs;
    private void drain(int milliseconds) { Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(milliseconds)); }
    @Before public void init() {
        RecordingManager.full.clear();
        RecordingManager.partial.clear();
        RecordingManager.placed=new int[0];
        RecordingManager.legacy=true;
        MeasuredAudio.resetCounts();
        MeasuredAudio.overrides.clear();
        MeasuredAudio.muted.clear();
        MeasuredAudio.failOnce=false;
        service=Robolectric.buildService(TestService.class).create().get();
        WidgetRecovery.started(service);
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
        static final Set<Integer> muted=new HashSet<>();
        static int modes;
        static boolean failOnce;
        static AudioDeviceCallback route;
        @Implementation protected int getStreamVolume(int stream) {
            streams.add(stream);
            if (failOnce) {
                failOnce=false;
                throw new IllegalStateException("Audio service unavailable");
            }
            return overrides.containsKey(stream)?overrides.get(stream):super.getStreamVolume(stream);
        }
        @Implementation protected int getStreamMaxVolume(int stream) {maxima.add(stream);return super.getStreamMaxVolume(stream);}
        @Implementation protected boolean isStreamMute(int stream) {return muted.contains(stream) || super.isStreamMute(stream);}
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
    @Test @Config(shadows={RecordingManager.class,MeasuredAudio.class}) public void targetedEventsAndAdaptiveCadence() {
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
    @Test @Config(shadows={RecordingManager.class,MeasuredAudio.class}) public void ringerAliasBatchRouteAndUnknownStream(){
        startMeasured();
        service.sendBroadcast(new Intent(AudioManager.RINGER_MODE_CHANGED_ACTION));drain(62);
        assertEquals(1,MeasuredAudio.modes);expectStreams(2,5,3,4,0,1);
        broadcast(2);drain(62);expectStreams(2,5);
        service.sendBroadcast(new Intent("android.media.VOLUME_CHANGED_ACTION")
                .putExtra("android.media.EXTRA_VOLUME_STREAM_TYPE",4).putExtra("android.media.EXTRA_VOLUME_STREAM_TYPE_ALIAS",3));
        broadcast(0);drain(62);expectStreams(3,4,0);
        service.sendBroadcast(new Intent("android.media.STREAM_MUTE_CHANGED_ACTION")
                .putExtra("android.media.EXTRA_VOLUME_STREAM_TYPE",1));drain(62);expectStreams(1);
        broadcast(-1);drain(62);expectStreams(2,5,3,4,0,1);
        MeasuredAudio.route.onAudioDevicesAdded(new AudioDeviceInfo[0]);drain(62);expectStreams(2,5,3,4,0,1);
    }
    @Test @Config(shadows={RecordingManager.class,MeasuredAudio.class}) public void ringerPolicyAndDoNotDisturbRefreshActualMutedStreams() throws Exception {
        service.widgetContext=fromApk(1f);
        PreferenceManager.getDefaultSharedPreferences(service).edit().putBoolean("keep_widget_updated",true).commit();
        int id=117;
        RecordingManager.placed=new int[]{id};
        AudioManager audio=(AudioManager)service.getSystemService(Context.AUDIO_SERVICE);
        for(int stream:VolumeLevels.STREAMS) MeasuredAudio.overrides.put(stream,3);
        VolumeMonitor.start(h,stock,service);
        drain(100);
        View view=inflate(service.widgetContext);
        RecordingManager.full.get(id).reapply(service.widgetContext,view);
        RecordingManager.full.clear();
        RecordingManager.partial.clear();
        audio.setRingerMode(AudioManager.RINGER_MODE_VIBRATE);
        MeasuredAudio.muted.add(AudioManager.STREAM_NOTIFICATION);
        MeasuredAudio.muted.add(AudioManager.STREAM_SYSTEM);
        service.sendBroadcast(new Intent(AudioManager.RINGER_MODE_CHANGED_ACTION));
        drain(100);
        applyLatest(id,view);
        TextView ring=view.findViewById(AmberWidget.id(service.widgetContext,"id","value_ring"));
        TextView notice=view.findViewById(AmberWidget.id(service.widgetContext,"id","value_notification"));
        TextView system=view.findViewById(AmberWidget.id(service.widgetContext,"id","value_system"));
        assertFalse("audible ring stays visible under per-stream routing",ring.getText().toString().isEmpty());
        assertEquals("",notice.getText().toString());
        assertEquals("",system.getText().toString());
        RecordingManager.partial.clear();
        MeasuredAudio.muted.clear();
        service.sendBroadcast(new Intent(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED));
        drain(100);
        applyLatest(id,view);
        assertFalse(system.getText().toString().isEmpty());
    }
    private void keyguard(boolean locked){
        Shadows.shadowOf((KeyguardManager)service.getSystemService(Context.KEYGUARD_SERVICE)).setKeyguardLocked(locked);
    }
    @Test @Config(shadows={RecordingManager.class,MeasuredAudio.class}) public void lockScreenPauseUnlockAndStop(){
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
    @Test @Config(shadows={RecordingManager.class,MeasuredAudio.class}) public void unlockAfterKeyguardAndBroadcastsSettle() {
        for (boolean presentDuringLock : new boolean[]{true,false}) {
            startMeasured();
            keyguard(true);
            screen(false);
            drain(60000);
            expectStreams();
            screen(true);
            if (presentDuringLock) service.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));
            drain(1200);
            expectStreams();
            keyguard(false);
            // No repeated SCREEN_ON/USER_PRESENT signal arrives when KeyguardManager catches up.
            drain(30000);
            assertTrue("unlocked widget resumes after late/missing USER_PRESENT",MeasuredAudio.streams.contains(3));
            MeasuredAudio.resetCounts();
            MeasuredAudio.overrides.put(3,2);
            broadcast(3);
            drain(100);
            assertTrue("volume key works after wake",MeasuredAudio.streams.contains(3));
            VolumeMonitor.stop(service);
        }
    }
    @Test @Config(shadows={RecordingManager.class,MeasuredAudio.class}) public void livePreferenceChangesRearmUpdatesAndLocks() {
        prefs.edit().putBoolean("keep_widget_updated",false).commit();
        VolumeMonitor.start(h,stock,service);
        drain(100);
        MeasuredAudio.resetCounts();
        prefs.edit().putBoolean("keep_widget_updated",true).commit();
        drain(200);
        assertTrue("enabling live updates rebuilds the snapshot",MeasuredAudio.streams.contains(3));
        prefs.edit().putBoolean("keep_widget_updated",false).commit();
        drain(100);
        MeasuredAudio.resetCounts();
        broadcast(3);
        drain(30000);
        expectStreams();
        prefs.edit().putBoolean("lock_media",true).commit();
        drain(5100);
        assertEquals("a new lock waits for the native service volume snapshot",0,reads);
        VolumeMonitor.start(h,stock,service);
        drain(5100);
        assertTrue("enabled lock runs after initial volume capture",reads>=2);
        prefs.edit().putBoolean("lock_media",false).commit();
        drain(100);
        int stopped=reads;
        drain(20000);
        assertEquals(stopped,reads);
    }
    @Test public void changingOneAudioLockInvalidatesOnlyItsStaleBaseline() {
        prefs.edit().putBoolean("lock_media",true).putBoolean("lock_ring",true).commit();
        VolumeMonitor.start(h,stock,service);
        drain(100);
        assertTrue(VolumeMonitor.ringLock(true));
        assertTrue(VolumeMonitor.mediaLock(true));
        prefs.edit().putBoolean("lock_ring",false).commit();
        drain(100);
        assertFalse(VolumeMonitor.ringLock(true));
        assertTrue(VolumeMonitor.mediaLock(true));
        prefs.edit().putBoolean("lock_ring",true).commit();
        drain(100);
        assertFalse("reenabling cannot reuse the previous ring level",VolumeMonitor.ringLock(true));
        assertTrue(VolumeMonitor.mediaLock(true));
        VolumeMonitor.start(h,stock,service);
        assertTrue(VolumeMonitor.ringLock(true));
        assertFalse(VolumeMonitor.ringLock(false));
        assertTrue(VolumeMonitor.mediaLock(true));
    }
    @Test @Config(shadows={RecordingManager.class,MeasuredAudio.class}) public void transientAudioFailureDoesNotBreakTheNextVolumeKey() {
        MeasuredAudio.failOnce=true;
        VolumeMonitor.start(h,stock,service);
        drain(100);
        MeasuredAudio.resetCounts();
        drain(31000);
        assertTrue("initial read is retried after audio service recovers",MeasuredAudio.streams.contains(3));
        MeasuredAudio.resetCounts();
        broadcast(3);
        drain(100);
        expectStreams(3);
    }
    @Test @Config(shadows={RecordingManager.class,MeasuredAudio.class}) public void oldServiceTeardownCannotStopItsSuccessor() {
        startMeasured();
        final TestService replacement=Robolectric.buildService(TestService.class).create().get();
        try {
            broadcast(3);
            VolumeMonitor.start(h,stock,replacement);
            VolumeMonitor.stop(service);
            drain(60);
            expectStreams(2,5,3,4,0,1);
            MeasuredAudio.overrides.put(3,2);
            broadcast(3);
            drain(60);
            expectStreams(3);
            VolumeMonitor.stop(replacement);
            drain(60000);
            expectStreams();
        } finally {
            VolumeMonitor.stop(replacement);
        }
    }
    @Test @Config(shadows={RecordingManager.class,MeasuredAudio.class}) public void audioLocksKeepIndependentCadence(){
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
        static boolean legacy;
        @Implementation protected void updateAppWidget(int id,RemoteViews r){full.put(id,r);}
        @Implementation protected void partiallyUpdateAppWidget(int id,RemoteViews r){partial.put(id,r);}
        @Implementation protected int[] getAppWidgetIds(ComponentName provider){
            if (provider.getClassName().equals(AmberWidget.class.getName())) return placed;
            return legacy && provider.getClassName().equals("it.braincrash.volumeace.bWidget") ? new int[]{17} : new int[0];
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
            assertTrue((intent.getFlags() & Intent.FLAG_ACTIVITY_CLEAR_TOP)!=0);
            assertEquals("dismiss stale slider dialogs on an existing task",0,intent.getFlags() & Intent.FLAG_ACTIVITY_SINGLE_TOP);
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
            assertEquals(level>=0?level+"%":"",((TextView)panel.findViewById(mediaId)).getText().toString());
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
    @Test @Config(shadows={RecordingManager.class,MeasuredAudio.class}) public void actualRenderedLevelRecoversAfterLatePowerAndUnlock() throws Exception {
        service.widgetContext=fromApk(1f);
        PreferenceManager.getDefaultSharedPreferences(service).edit().putBoolean("keep_widget_updated",true).commit();
        int id=330;
        RecordingManager.placed=new int[]{id};
        MeasuredAudio.overrides.clear();
        MeasuredAudio.overrides.put(3,1);
        VolumeMonitor.start(h,stock,service);
        drain(100);
        View view=inflate(service.widgetContext);
        assertNotNull(RecordingManager.full.get(id));
        RecordingManager.full.get(id).reapply(service.widgetContext,view);
        TextView media=view.findViewById(AmberWidget.id(service.widgetContext,"id","value_media"));
        String before=media.getText().toString();
        RecordingManager.full.clear();
        RecordingManager.partial.clear();
        keyguard(true);
        screen(false);
        MeasuredAudio.resetCounts();
        drain(10*60*1000);
        expectStreams();
        service.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));
        service.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));
        drain(6000);
        Shadows.shadowOf((PowerManager)service.getSystemService(Context.POWER_SERVICE)).setIsInteractive(true);
        drain(1800);
        expectStreams();
        MeasuredAudio.overrides.put(3,5);
        keyguard(false);
        drain(31000);
        applyLatest(id,view);
        int max=((AudioManager)service.getSystemService(Context.AUDIO_SERVICE)).getStreamMaxVolume(3);
        assertEquals(Math.round(500f/max)+"%",media.getText().toString());
        assertNotEquals(before,media.getText().toString());
        RecordingManager.full.clear();
        RecordingManager.partial.clear();
        MeasuredAudio.overrides.put(3,6);
        broadcast(3);
        drain(100);
        applyLatest(id,view);
        assertEquals(Math.round(600f/max)+"%",media.getText().toString());
    }
    private void applyLatest(int id,View view) {
        RemoteViews full=RecordingManager.full.get(id), partial=RecordingManager.partial.get(id);
        assertTrue("host receives updated RemoteViews",full!=null || partial!=null);
        if(full!=null) full.reapply(service.widgetContext,view);
        if(partial!=null) partial.reapply(service.widgetContext,view);
    }
    @Test @Config(shadows={RecordingManager.class,MeasuredAudio.class}) public void deferredResizeRebindsOnlyAffectedWidget() throws Exception {
        Context c=fromApk(1f);
        service.widgetContext=c;
        AppWidgetManager m=AppWidgetManager.getInstance(c);
        int[] ids={21,22};
        RecordingManager.placed=ids;
        PreferenceManager.getDefaultSharedPreferences(c).edit().putBoolean("keep_widget_updated",true).commit();
        PreferenceManager.getDefaultSharedPreferences(service).edit().putBoolean("keep_widget_updated",true).commit();
        AmberWidget provider=new AmberWidget();
        startMeasured();
        provider.onUpdate(c,m,ids);
        assertEquals(Set.of(21,22),RecordingManager.full.keySet());
        RecordingManager.full.clear();
        RecordingManager.partial.clear();
        screen(false);
        MeasuredAudio.resetCounts();
        provider.onAppWidgetOptionsChanged(c,m,22,new Bundle());
        expectStreams();
        assertTrue("host resize while asleep is deferred",RecordingManager.full.isEmpty());
        screen(true);
        assertEquals("wake snapshot rebinds only the resized host",Set.of(22),RecordingManager.full.keySet());
        assertTrue(RecordingManager.partial.isEmpty());
    }
    @Test public void activeEditorsPauseBothLocksThroughServiceRestart() {
        prefs.edit().putBoolean("lock_media",true).putBoolean("keep_widget_updated",false).commit();
        Activity first=Robolectric.buildActivity(Activity.class).setup().get();
        Activity second=Robolectric.buildActivity(Activity.class).setup().get();
        WidgetRecovery.editorOpened(first);
        WidgetRecovery.editorOpened(second);
        try {
            VolumeMonitor.start(h,stock,service);
            assertTrue(WidgetRecovery.pauseLocks(false));
            WidgetRecovery.editorClosed(first);
            assertTrue(WidgetRecovery.pauseLocks(false));
        } finally {
            WidgetRecovery.editorClosed(first);
            WidgetRecovery.editorClosed(second);
        }
        assertFalse(WidgetRecovery.pauseLocks(false));
        assertTrue(WidgetRecovery.pauseLocks(true));
    }
    @Test @Config(shadows=RecordingManager.class) public void merelyOpeningSettingsPreservesAutomaticDefault() {
        android.preference.PreferenceActivity screen=Robolectric.buildActivity(TestPreferences.class).setup().get();
        android.preference.PreferenceScreen list=screen.getPreferenceManager().createPreferenceScreen(screen);
        screen.setPreferenceScreen(list);
        android.preference.CheckBoxPreference keep=new android.preference.CheckBoxPreference(screen);
        keep.setKey("keep_widget_updated");
        list.addPreference(keep);
        SharedPreferences config=PreferenceManager.getDefaultSharedPreferences(screen);
        config.edit().remove("keep_widget_updated").commit();
        RecordingManager.placed=new int[]{77};
        WidgetRecovery.showAutomaticPreference(screen);
        assertTrue(keep.isChecked());
        assertTrue(keep.isPersistent());
        assertFalse("visiting settings does not turn off placement-based updates",config.contains("keep_widget_updated"));
        keep.setChecked(false);
        assertTrue(config.contains("keep_widget_updated"));
        WidgetRecovery.showAutomaticPreference(screen);
        assertFalse(keep.isChecked());
    }
    @Test @Config(shadows={RecordingManager.class,MeasuredAudio.class}) public void anEmptyHomeScreenDoesNotPollDespiteSavedOptIn() {
        RecordingManager.legacy=false;
        VolumeMonitor.start(h,stock,service);
        drain(60000);
        expectStreams();
        assertNull(MeasuredAudio.route);
        RecordingManager.legacy=true;
        VolumeMonitor.placementChanged();
        drain(100);
        expectStreams(2,5,3,4,0,1);
        RecordingManager.legacy=false;
        VolumeMonitor.placementChanged();
        drain(60000);
        expectStreams();
        assertNull(MeasuredAudio.route);
        assertTrue(prefs.getBoolean("keep_widget_updated",false));
    }
    @Test @Config(shadows=RecordingManager.class) public void widgetFollowsPlacementDefaultAndPreservesExplicitChoice() throws Exception {
        List<Intent> starts=new ArrayList<>(),stops=new ArrayList<>();
        Context c=new ContextWrapper(fromApk(1f)) {
            @Override public ComponentName startForegroundService(Intent i){starts.add(i);return i.getComponent();}
            @Override public boolean stopService(Intent i){stops.add(i);return true;}
        };
        SharedPreferences config=PreferenceManager.getDefaultSharedPreferences(c);
        RecordingManager.legacy=false;
        config.edit().clear().commit();
        AmberWidget p=new AmberWidget();
        AppWidgetManager manager=AppWidgetManager.getInstance(c);
        RecordingManager.placed=new int[]{91};
        p.onUpdate(c,manager,RecordingManager.placed);
        assertEquals(1,starts.size());
        assertFalse(config.contains("keep_widget_updated"));
        RecordingManager.placed=new int[0];
        p.onDisabled(c);
        assertEquals(1,stops.size());
        config.edit().putBoolean("lock_media",true).commit();
        p.onDisabled(c);
        assertEquals("keep user audio lock active",1,stops.size());
        config.edit().putBoolean("lock_media",false).putBoolean("keep_widget_updated",true).commit();
        RecordingManager.legacy=true;
        p.onDisabled(c);
        assertEquals("a placed stock widget with explicit opt-in still needs monitoring",1,stops.size());
        RecordingManager.legacy=false;
        p.onDisabled(c);
        assertEquals("explicit opt-in alone cannot keep an empty monitor alive",2,stops.size());
        assertTrue("removing widgets must preserve the preference",config.getBoolean("keep_widget_updated",false));
        config.edit().putBoolean("keep_widget_updated",false).commit();
        RecordingManager.placed=new int[]{93};
        p.onUpdate(c,manager,RecordingManager.placed);
        assertEquals("saved explicit opt-out survives re-placement",1,starts.size());
    }
    @Test @Config(shadows=RecordingManager.class) public void coldRecoveryAlarmIsNonwakingUniqueAndCancellable() throws Exception {
        int[] attempts={0};
        Context c=new ContextWrapper(fromApk(1f)) {
            // Only the OS alarm is carried into the simulated cold recipient.
            @Override public Context getApplicationContext(){return null;}
            @Override public ComponentName startForegroundService(Intent intent) {
                attempts[0]++;
                throw new SecurityException("background start restricted");
            }
            @Override public boolean stopService(Intent i){return true;}
        };
        RecordingManager.legacy=false;
        RecordingManager.placed=new int[]{55};
        SharedPreferences saved=PreferenceManager.getDefaultSharedPreferences(c);
        saved.edit().putBoolean("keep_widget_updated",true).commit();
        AlarmManager alarmService=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);
        org.robolectric.shadows.ShadowAlarmManager alarms=Shadows.shadowOf(alarmService);
        WidgetRecovery.ensure(c);
        WidgetRecovery.ensure(c);
        assertEquals(1,alarms.getScheduledAlarms().size());
        org.robolectric.shadows.ShadowAlarmManager.ScheduledAlarm first=alarms.getScheduledAlarms().get(0);
        assertEquals(AlarmManager.ELAPSED_REALTIME,first.getType());
        assertEquals(120000,first.getTriggerAtMs()-SystemClock.elapsedRealtime());
        Intent original=Shadows.shadowOf(first.operation).getSavedIntent();
        assertEquals(AmberWidget.class.getName(),original.getComponent().getClassName());
        assertEquals("app.hiro.volumeace.RETRY_MONITOR",original.getAction());
        // Consume the original system operation before invoking the cold manifest receiver.
        alarmService.cancel(first.operation);
        first.operation.send();
        int before=attempts[0];
        new AmberWidget().onReceive(c,original);
        assertEquals(before+1,attempts[0]);
        assertEquals(1,alarms.getScheduledAlarms().size());
        org.robolectric.shadows.ShadowAlarmManager.ScheduledAlarm second=alarms.getScheduledAlarms().get(0);
        assertEquals(240000,second.getTriggerAtMs()-SystemClock.elapsedRealtime());
        screen(false);
        Intent secondIntent=Shadows.shadowOf(second.operation).getSavedIntent();
        alarmService.cancel(second.operation);
        second.operation.send();
        new AmberWidget().onReceive(c,secondIntent);
        assertEquals("delivered while asleep does not restart the service",before+1,attempts[0]);
        assertEquals(480000,alarms.getScheduledAlarms().get(0).getTriggerAtMs()-SystemClock.elapsedRealtime());
        screen(true);
        WidgetRecovery.started(c);
        assertTrue("a successful service start cancels stored OS recovery work",alarms.getScheduledAlarms().isEmpty());
        WidgetRecovery.ensure(c);
        assertEquals(1,alarms.getScheduledAlarms().size());
        RecordingManager.placed=new int[0];
        new AmberWidget().onDisabled(c);
        assertTrue("last widget removal cancels an alarm from the previous process",alarms.getScheduledAlarms().isEmpty());
        assertTrue(saved.getBoolean("keep_widget_updated",false));
    }
    @Test @Config(shadows={RecordingManager.class,MeasuredAudio.class}) public void lockOnlyBootRecoverySurvivesColdScreenOffDelivery() throws Exception {
        int[] attempts={0};
        Context c=new ContextWrapper(fromApk(1f)) {
            @Override public Context getApplicationContext(){return null;}
            @Override public ComponentName startForegroundService(Intent intent) {
                attempts[0]++;
                throw new IllegalStateException("cold start restricted");
            }
            @Override public boolean stopService(Intent i){return true;}
        };
        RecordingManager.legacy=false;
        RecordingManager.placed=new int[0];
        SharedPreferences config=PreferenceManager.getDefaultSharedPreferences(c);
        config.edit().clear().putBoolean("lock_media",true).commit();
        screen(false);
        AlarmManager am=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);
        org.robolectric.shadows.ShadowAlarmManager alarms=Shadows.shadowOf(am);
        WidgetRecovery.startFromSystem(c,new Intent().setClassName(c,"it.braincrash.volumeace.LockServicePro"));
        assertEquals(1,alarms.getScheduledAlarms().size());
        org.robolectric.shadows.ShadowAlarmManager.ScheduledAlarm first=alarms.getScheduledAlarms().get(0);
        assertEquals(AlarmManager.ELAPSED_REALTIME,first.getType());
        Intent i=Shadows.shadowOf(first.operation).getSavedIntent();
        am.cancel(first.operation);
        first.operation.send();
        new AmberWidget().onReceive(c,i);
        assertEquals("user-selected audio lock may recover while the display sleeps",2,attempts[0]);
        assertEquals(1,alarms.getScheduledAlarms().size());
        expectStreams();
        config.edit().putBoolean("lock_media",false).commit();
        new AmberWidget().onDisabled(c);
        assertTrue(alarms.getScheduledAlarms().isEmpty());
    }
    @Test @Config(shadows=RecordingManager.class) public void placementRestartsEnabledServiceAfterBackgroundDenial() throws Exception {
        List<Intent> starts=new ArrayList<>();
        final boolean[] reject={true};
        Context c=new ContextWrapper(fromApk(1f)) {
            @Override public Context getApplicationContext() {return this;}
            @Override public ComponentName startForegroundService(Intent intent) {
                starts.add(intent);
                if (reject[0]) throw new IllegalStateException("Background FGS start denied");
                return intent.getComponent();
            }
            @Override public ComponentName startService(Intent intent) {
                fail("expected foreground-service start on this Android version");
                return null;
            }
        };
        AppWidgetManager m=AppWidgetManager.getInstance(c);
        AmberWidget provider=new AmberWidget();
        RecordingManager.placed=new int[]{93};
        SharedPreferences config=PreferenceManager.getDefaultSharedPreferences(c);
        config.edit().putBoolean("keep_widget_updated",false).commit();
        provider.onUpdate(c,m,RecordingManager.placed);
        assertTrue(starts.isEmpty());
        config.edit().putBoolean("keep_widget_updated",true).commit();
        provider.onUpdate(c,m,RecordingManager.placed);
        assertEquals("widget bootstraps the unstarted service",1,starts.size());
        drain(100);
        RecordingManager.partial.clear();
        AudioManager audio=(AudioManager)c.getSystemService(Context.AUDIO_SERVICE);
        int level=audio.getStreamVolume(3);
        audio.setStreamVolume(3,level==audio.getStreamMaxVolume(3) ? level-1 : level+1,0);
        broadcast(3);
        drain(100);
        assertTrue("fallback still updates the placed widget after denial",RecordingManager.partial.containsKey(93));
        reject[0]=false;
        provider.onAppWidgetOptionsChanged(c,m,93,new Bundle());
        assertEquals("a denied start may be retried",2,starts.size());
        provider.onUpdate(c,m,RecordingManager.placed);
        assertEquals("starts already in flight are coalesced",2,starts.size());
        for(Intent i:starts) assertEquals("it.braincrash.volumeace.LockServicePro",i.getComponent().getClassName());
        RecordingManager.placed=new int[0];
        VolumeMonitor.start(h,stock,service);
        drain(100);
        provider.onUpdate(c,m,new int[]{93});
        assertEquals("active monitor is not restarted",2,starts.size());
    }
}

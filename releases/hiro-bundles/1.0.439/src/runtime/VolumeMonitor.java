package app.hiro.volumeace;

import android.app.KeyguardManager;
import android.app.Service;
import android.appwidget.AppWidgetManager;
import android.content.*;
import android.media.*;
import android.os.*;
import android.preference.PreferenceManager;

public final class VolumeMonitor {
    private static final long FAST_MS=2500, IDLE_MS=15000, ACTIVE_MS=10000, COALESCE_MS=60;
    private static final String VOLUME="android.media.VOLUME_CHANGED_ACTION";
    private static final String MUTE="android.media.STREAM_MUTE_CHANGED_ACTION";
    private static final String STREAM="android.media.EXTRA_VOLUME_STREAM_TYPE";
    private static final String ALIAS="android.media.EXTRA_VOLUME_STREAM_TYPE_ALIAS";
    private static VolumeMonitor current;
    private final Service service;
    private final Handler handler;
    private final Runnable stock;
    private final SharedPreferences prefs;
    private final KeyguardManager keyguard;
    private final VolumeLevels levels=new VolumeLevels();
    private boolean interactive, listening, initialSync;
    private int pendingMask;
    private long activeUntil, nextAudit;
    private Object devices;
    private final Runnable audit=this::audit;
    private final Runnable events=this::processEvents;
    private final Runnable lockTick=this::runLock;
    private final Runnable unlockRetry=this::configure;

    private VolumeMonitor(Service s, Handler h, Runnable run) {
        service=s; handler=h; stock=run;
        prefs=PreferenceManager.getDefaultSharedPreferences(s);
        keyguard=(KeyguardManager)s.getSystemService(Context.KEYGUARD_SERVICE);
    }
    private boolean displayEnabled() {return prefs.getBoolean("keep_widget_updated",false);}
    private boolean canDisplay() {return interactive && !keyguard.isKeyguardLocked() && displayEnabled();}
    private boolean lock() {return prefs.getBoolean("lock_ring",false) || prefs.getBoolean("lock_media",false);}
    private boolean awake() {
        PowerManager power=(PowerManager)service.getSystemService(Context.POWER_SERVICE);
        return Build.VERSION.SDK_INT>=20 ? power.isInteractive() : power.isScreenOn();
    }
    private void register(BroadcastReceiver receiver, IntentFilter filter) {
        if (Build.VERSION.SDK_INT>=33) service.registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED);
        else service.registerReceiver(receiver,filter);
    }
    private final BroadcastReceiver screen=new BroadcastReceiver() {
        @Override public void onReceive(Context c,Intent i) {
            String action=i.getAction();
            interactive=!Intent.ACTION_SCREEN_OFF.equals(action) && awake();
            handler.removeCallbacks(unlockRetry);
            configure();
            if (Intent.ACTION_USER_PRESENT.equals(action) && interactive && keyguard.isKeyguardLocked())
                handler.postDelayed(unlockRetry,200);
        }
    };
    private final BroadcastReceiver change=new BroadcastReceiver() {
        @Override public void onReceive(Context c,Intent i) {
            if (AudioManager.RINGER_MODE_CHANGED_ACTION.equals(i.getAction())) {
                signal(VolumeLevels.RINGER_ROWS);
                return;
            }
            int mask=VolumeLevels.maskForStream(i.getIntExtra(STREAM,-1))
                    | VolumeLevels.maskForStream(i.getIntExtra(ALIAS,-1));
            signal(mask==0 ? VolumeLevels.ALL : mask);
        }
    };
    public static boolean start(Handler handler,Runnable run,Service service) {
        if (current!=null) stop(current.service);
        VolumeMonitor m=new VolumeMonitor(service,handler,run);
        current=m;
        IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        m.register(m.screen,filter);
        m.interactive=m.awake();
        m.configure();
        if (m.lock()) handler.post(m.lockTick);
        return true;
    }
    private void configure() {
        if (current!=this) return;
        if (!canDisplay()) {
            if (listening) {
                listening=false;
                if (devices!=null) {Routes.detach(this,devices);devices=null;}
                service.unregisterReceiver(change);
            }
            handler.removeCallbacks(audit);
            handler.removeCallbacks(events);
            pendingMask=0;activeUntil=0;nextAudit=0;
        } else if (!listening) {
            IntentFilter filter=new IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION);
            filter.addAction(VOLUME);filter.addAction(MUTE);
            register(change,filter);listening=true;
            initialSync=true;
            // Include the initial route and sticky ringer callbacks in the unlock snapshot.
            handler.postDelayed(audit,COALESCE_MS);
            if (Build.VERSION.SDK_INT>=23) devices=Routes.attach(this);
        }
    }
    private boolean monitorReady() {
        if (current!=this || !listening) return false;
        if (canDisplay()) return true;
        configure();
        return false;
    }
    static boolean displayPaused() {
        VolumeMonitor m=current;
        return m!=null && m.displayEnabled() && !m.canDisplay();
    }
    private void signal(int mask) {
        if (!monitorReady() || initialSync) return;
        if (pendingMask==0) handler.postDelayed(events,COALESCE_MS);
        pendingMask|=mask;
    }
    private void processEvents() {
        int mask=pendingMask;pendingMask=0;
        if (mask==0 || !monitorReady()) return;
        if (((mask & VolumeLevels.RINGER_ROWS)!=0 && prefs.getBoolean("lock_ring",false))
                || ((mask & VolumeLevels.maskForStream(AudioManager.STREAM_MUSIC))!=0 && prefs.getBoolean("lock_media",false)))
            runLock();
        sample(mask,mask==VolumeLevels.ALL);
        scheduleAudit();
    }
    private void audit() {
        nextAudit=0;
        if (!monitorReady()) return;
        sample(VolumeLevels.ALL,initialSync);
        initialSync=false;
        scheduleAudit();
    }
    private void sample(int mask,boolean forceLegacy) {
        AppWidgetManager manager=AppWidgetManager.getInstance(service);
        int[] ids=manager.getAppWidgetIds(new ComponentName(service,AmberWidget.class));
        boolean changed=AmberWidget.sample(service,manager,ids,false,mask,levels);
        if (changed && !initialSync) activeUntil=SystemClock.uptimeMillis()+ACTIVE_MS;
        if (changed || forceLegacy) {
            for (String cls:new String[]{"bWidget","mWidget","sWidget"}) {
                Intent update=new Intent("it.braincrash.volumeace.VOLUME_CHANGED")
                        .setClassName(service,"it.braincrash.volumeace."+cls);
                AmberWidget.sendIfPlaced(service,update);
            }
        }
    }
    private void scheduleAudit() {
        long now=SystemClock.uptimeMillis();
        long at=now<activeUntil ? Math.min(now+FAST_MS,activeUntil) : now+IDLE_MS;
        // A stream of button presses must not push back the full reconciliation.
        if (nextAudit!=0 && nextAudit<=at) return;
        handler.removeCallbacks(audit);nextAudit=at;
        handler.postAtTime(audit,at);
    }
    private void runLock() {
        if (current!=this || !lock()) return;
        stock.run();
    }
    public static boolean next(Handler h,Runnable task,long millis) {
        VolumeMonitor m=current;
        if (m!=null && m.handler==h && m.stock==task && m.lock()) {
            h.removeCallbacks(m.lockTick);
            return h.postDelayed(m.lockTick,millis);
        }
        return false;
    }
    // While managed, the stock runnable is used exclusively for the original audio locks.
    public static boolean visible(boolean stockUpdate) {return current==null && stockUpdate;}
    public static void deliver(Context c,Intent i) {
        VolumeMonitor m=current;
        if (m==null) {
            if (i.getComponent()!=null && "it.braincrash.volumeace.bWidget".equals(i.getComponent().getClassName()))
                AmberWidget.forward(c,i);
            else AmberWidget.sendIfPlaced(c,i);
        }
    }
    public static void stop(Service s) {
        VolumeMonitor m=current;
        if (m==null || m.service!=s) return;
        m.interactive=false;
        m.configure();
        m.handler.removeCallbacks(m.lockTick);
        m.handler.removeCallbacks(m.unlockRetry);
        s.unregisterReceiver(m.screen);
        current=null;
    }
    private static final class Routes extends AudioDeviceCallback {
        private final VolumeMonitor monitor;
        Routes(VolumeMonitor m) { monitor=m; }
        static Object attach(VolumeMonitor m) {
            Routes r=new Routes(m);
            ((AudioManager)m.service.getSystemService(Context.AUDIO_SERVICE)).registerAudioDeviceCallback(r,m.handler);
            return r;
        }
        static void detach(VolumeMonitor m,Object r) {
            ((AudioManager)m.service.getSystemService(Context.AUDIO_SERVICE)).unregisterAudioDeviceCallback((Routes)r);
        }
        @Override public void onAudioDevicesAdded(AudioDeviceInfo[] d) {monitor.signal(VolumeLevels.ALL);}
        @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] d) {monitor.signal(VolumeLevels.ALL);}
    }
}

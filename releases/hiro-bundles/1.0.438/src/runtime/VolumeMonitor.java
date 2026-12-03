package app.hiro.volumeace;

import android.app.Service;
import android.content.*;
import android.media.*;
import android.os.*;
import android.preference.PreferenceManager;

public final class VolumeMonitor {
    private static VolumeMonitor current;
    private final Service service;
    private final Handler handler;
    private final Runnable stock;
    private final SharedPreferences prefs;
    private boolean interactive, listening, eventPending, forceRefresh, delivered;
    private Object devices;
    private final Runnable tick=this::runTick;

    private VolumeMonitor(Service service, Handler handler, Runnable stock) {
        this.service=service; this.handler=handler; this.stock=stock;
        prefs=PreferenceManager.getDefaultSharedPreferences(service);
    }
    private boolean display() {return interactive && prefs.getBoolean("keep_widget_updated",false);}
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
            interactive=Intent.ACTION_SCREEN_ON.equals(i.getAction());
            configure();
        }
    };
    private final BroadcastReceiver change=new BroadcastReceiver() {
        @Override public void onReceive(Context c,Intent i) { signal(); }
    };
    public static boolean start(Handler handler,Runnable run,Service service) {
        stop(service);
        VolumeMonitor m=new VolumeMonitor(service,handler,run);
        current=m;
        IntentFilter f=new IntentFilter(Intent.ACTION_SCREEN_ON);f.addAction(Intent.ACTION_SCREEN_OFF);
        m.register(m.screen,f);
        m.interactive=m.awake();
        m.configure();
        return true;
    }
    private void configure() {
        handler.removeCallbacks(tick);
        eventPending=false;forceRefresh=false;
        if (display() && !listening) {
            IntentFilter f=new IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION);
            f.addAction("android.media.VOLUME_CHANGED_ACTION");
            f.addAction("android.media.STREAM_MUTE_CHANGED_ACTION");
            register(change,f);listening=true;
            if (Build.VERSION.SDK_INT>=23) devices=Routes.attach(this);
        } else if (!display() && listening) {
            unlisten();
        }
        if (display()) { forceRefresh=true;handler.post(tick); }
        else if (lock()) handler.post(tick);
    }
    private void signal() {
        if (!display() || eventPending || current!=this) return;
        eventPending=true;forceRefresh=true;
        handler.removeCallbacks(tick);
        handler.postDelayed(tick,60);
    }
    private void runTick() {
        if (current!=this || (!display() && !lock())) return;
        boolean force=forceRefresh;forceRefresh=false;eventPending=false;delivered=false;
        stock.run(); // The original lock implementation and saved snapshots remain authoritative.
        if (force && display() && !delivered) {
            String pkg=service.getPackageName();
            for (String cls:new String[]{"bWidget","mWidget","sWidget"})
                AmberWidget.sendIfPlaced(service,new Intent("it.braincrash.volumeace.VOLUME_CHANGED").setClassName(pkg,"it.braincrash.volumeace."+cls));
            AmberWidget.refresh(service);
        }
    }
    public static boolean next(Handler h,Runnable task,long millis) {
        VolumeMonitor m=current;
        if (m!=null && m.handler==h && m.stock==task && (m.display() || m.lock())) {
            h.removeCallbacks(m.tick);return h.postDelayed(m.tick,millis);
        }
        return false;
    }
    public static boolean visible(boolean stockUpdate) {
        return stockUpdate && (current==null || current.interactive);
    }
    public static void deliver(Context c,Intent i) {
        VolumeMonitor m=current;
        if (m!=null && !m.display()) return;
        if (i.getComponent()!=null && i.getComponent().getClassName().equals("it.braincrash.volumeace.bWidget")) {
            if (m!=null) m.delivered=true;
            AmberWidget.forward(c,i);
        } else AmberWidget.sendIfPlaced(c,i);
    }
    private void unlisten() {
        if (devices!=null) {Routes.detach(this,devices);devices=null;}
        service.unregisterReceiver(change);listening=false;
    }
    public static void stop(Service s) {
        VolumeMonitor m=current;
        if (m==null || m.service!=s) return;
        current=null;
        m.handler.removeCallbacks(m.tick);
        if (m.listening) m.unlisten();
        s.unregisterReceiver(m.screen);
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
        @Override public void onAudioDevicesAdded(AudioDeviceInfo[] d) {monitor.signal();}
        @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] d) {monitor.signal();}
    }
}

package app.hiro.volumeace;

import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.app.Service;
import android.appwidget.AppWidgetManager;
import android.content.*;
import android.media.*;
import android.os.*;
import android.preference.PreferenceManager;
import android.util.Log;

public final class VolumeMonitor {
    private static final long FAST_MS=2500, IDLE_MS=15000, ACTIVE_MS=10000, COALESCE_MS=60;
    private static final String[] LEGACY_WIDGETS={"bWidget","mWidget","sWidget"};
    private static final String VOLUME="android.media.VOLUME_CHANGED_ACTION";
    private static final String MUTE="android.media.STREAM_MUTE_CHANGED_ACTION";
    private static final String STREAM="android.media.EXTRA_VOLUME_STREAM_TYPE";
    private static final String ALIAS="android.media.EXTRA_VOLUME_STREAM_TYPE_ALIAS";
    private static VolumeMonitor current;
    private final Context owner;
    private final Handler handler;
    private final Runnable stock;
    private final SharedPreferences prefs;
    private final KeyguardManager keyguard;
    private final PowerManager power;
    private final VolumeLevels levels=new VolumeLevels();
    private boolean screenOn, requested, listening, screenAttached, receiverAttached, initialSync, reportingFailure;
    private boolean ringArmed, mediaArmed, lockFailureLogged;
    private boolean awaitingPower, offPending, demandPending, stopping;
    private long visibilityDelay;
    private static final long FIRST_CHECK_MS=200;
    private int pendingMask;
    private long activeUntil, nextAudit, retrySampleAfter;
    private long registrationDelay=FAST_MS;
    private Object devices;
    private final Runnable audit=this::audit;
    private final Runnable events=this::processEvents;
    private final Runnable lockTick=this::runLock;
    private final Runnable checkVisibility=this::configure;
    private final Runnable retryRegistration=this::reconnect;
    private final SharedPreferences.OnSharedPreferenceChangeListener preferencesChanged=(pref,key)->{
        if (current!=this) return;
        if (key==null || "keep_widget_updated".equals(key)) placementChanged();
        if (key==null || "lock_ring".equals(key) || "lock_media".equals(key)) updateLocks();
    };

    private VolumeMonitor(Context s, Handler h, Runnable run) {
        owner=s; handler=h; stock=run;
        prefs=PreferenceManager.getDefaultSharedPreferences(s);
        keyguard=(KeyguardManager)s.getSystemService(Context.KEYGUARD_SERVICE);
        power=(PowerManager)s.getSystemService(Context.POWER_SERVICE);
    }
    /** Stock widgets keep the original opt-in. An Amber placement opts in until explicitly disabled. */
    public static boolean displayRequested(Context c) {
        Boolean requested=readDemand(c);
        // Once started, the service reconciles an unavailable widget host and stops if unnecessary.
        return requested==null || requested;
    }
    static boolean noDisplayNeeded(Context c) { return Boolean.FALSE.equals(readDemand(c)); }
    private static Boolean readDemand(Context c) {
        SharedPreferences prefs=PreferenceManager.getDefaultSharedPreferences(c);
        boolean explicitlyEnabled=prefs.getBoolean("keep_widget_updated",false);
        if (!explicitlyEnabled && prefs.contains("keep_widget_updated")) return false;
        try {
            AppWidgetManager manager=AppWidgetManager.getInstance(c);
            if (manager==null) return null;
            if (manager.getAppWidgetIds(new ComponentName(c,AmberWidget.class)).length>0) return true;
            if (explicitlyEnabled) for (String cls:LEGACY_WIDGETS) {
                if (manager.getAppWidgetIds(new ComponentName(c,"it.braincrash.volumeace."+cls)).length>0) return true;
            }
            return false;
        } catch (RuntimeException temporarilyUnavailable) {
            return null;
        }
    }
    static boolean running() {return current!=null && current.stock!=null && !current.stopping;}
    static void serviceStopping() {
        if (current!=null && current.stock!=null) current.stopping=true;
    }
    static void placementChanged() {
        VolumeMonitor m=current;
        if (m==null) return;
        m.demandPending=true;
        if (!m.offPending && awake(m.power)) m.screenOn=true;
        m.resetVisibilityCheck();
        m.configure();
    }
    private static boolean awake(PowerManager power) {
        return power!=null && (Build.VERSION.SDK_INT>=20 ? power.isInteractive() : power.isScreenOn());
    }
    static boolean screenVisible(Context c) {
        if (current!=null && current.offPending) return false;
        KeyguardManager keyguard=(KeyguardManager)c.getSystemService(Context.KEYGUARD_SERVICE);
        return awake((PowerManager)c.getSystemService(Context.POWER_SERVICE)) && keyguard!=null && !keyguard.isKeyguardLocked();
    }
    private boolean canDisplay() {return requested && screenOn && awake(power) && keyguard!=null && !keyguard.isKeyguardLocked();}
    private boolean lock() {return ringArmed || mediaArmed;}
    // A newly enabled lock needs the baseline the stock service captures when leaving Settings.
    // Turning a lock off discards its old baseline, even if the other lock keeps running.
    public static boolean ringLock(boolean stockFlag) {
        return stockFlag && (!running() || current.ringArmed);
    }
    public static boolean mediaLock(boolean stockFlag) {
        return stockFlag && (!running() || current.mediaArmed);
    }
    private boolean tryRegister(BroadcastReceiver receiver, IntentFilter filter) {
        try {
            if (Build.VERSION.SDK_INT>=33) owner.registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED);
            else owner.registerReceiver(receiver,filter);
            return true;
        } catch (RuntimeException unavailable) {
            if (registrationDelay==FAST_MS) Log.w("VolumeAceWidget","Broadcast registration will be retried",unavailable);
            return false;
        }
    }
    private void unregister(BroadcastReceiver receiver) {
        try { owner.unregisterReceiver(receiver); }
        catch (RuntimeException unavailable) { Log.w("VolumeAceWidget","Broadcast receiver removal failed",unavailable); }
    }
    private final BroadcastReceiver screen=new BroadcastReceiver() {
        @Override public void onReceive(Context c,Intent i) {
            String action=i.getAction();
            if (current!=VolumeMonitor.this) return;
            screenOn=!Intent.ACTION_SCREEN_OFF.equals(action);
            awaitingPower=screenOn;
            offPending=!screenOn;
            resetVisibilityCheck();
            configure();
        }
    };
    private final BroadcastReceiver change=new BroadcastReceiver() {
        @Override public void onReceive(Context c,Intent i) {
            if (AudioManager.RINGER_MODE_CHANGED_ACTION.equals(i.getAction()) ||
                    NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED.equals(i.getAction())) {
                signal(VolumeLevels.ALL);
                return;
            }
            int mask=VolumeLevels.maskForStream(i.getIntExtra(STREAM,-1))
                    | VolumeLevels.maskForStream(i.getIntExtra(ALIAS,-1));
            signal(mask==0 ? VolumeLevels.ALL : mask);
        }
    };
    public static boolean start(Handler handler,Runnable run,Service service) {
        if (current!=null) current.detach();
        VolumeMonitor m=new VolumeMonitor(service,handler,run);
        m.attach();
        WidgetRecovery.started(service);
        return true;
    }
    /** Keep observing while the process is alive if Android defers a foreground-service start. */
    static void fallback(Context context) {
        // The old service has already been stopped but its onDestroy may run after this broadcast.
        if (current!=null && current.stopping) current.detach();
        if (current!=null) {
            placementChanged();
            return;
        }
        Context app=context.getApplicationContext();
        if (app!=null && displayRequested(app))
            new VolumeMonitor(app,new Handler(Looper.getMainLooper()),null).attach();
    }
    private void attach() {
        current=this;
        screenOn=awake(power);
        demandPending=true;
        ringArmed=stock!=null && prefs.getBoolean("lock_ring",false);
        mediaArmed=stock!=null && prefs.getBoolean("lock_media",false);
        prefs.registerOnSharedPreferenceChangeListener(preferencesChanged);
        resetVisibilityCheck();
        configure();
        updateLocks();
    }
    private void resetVisibilityCheck() {
        handler.removeCallbacks(checkVisibility);
        visibilityDelay=FIRST_CHECK_MS;
    }
    private void reconnect() {
        if (current!=this) return;
        // Power may have changed while the screen receiver was absent.
        if (!screenAttached) { screenOn=awake(power); awaitingPower=false; }
        configure();
    }
    private void configure() {
        if (current!=this) return;
        handler.removeCallbacks(checkVisibility);
        handler.removeCallbacks(retryRegistration);
        if (!screenAttached) {
            IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            screenAttached=tryRegister(screen,filter);
        }
        boolean physicallyOn=awake(power);
        if (physicallyOn) awaitingPower=false;
        else {
            offPending=false;
            if (!awaitingPower) screenOn=false;
        }
        if (demandPending) {
            Boolean demand=readDemand(owner);
            if (demand!=null) {
                requested=demand;
                demandPending=false;
                if (!requested) {
                    boolean needsLocks=WidgetRecovery.locksRequested(owner);
                    if (!needsLocks) WidgetRecovery.cancelRetry(owner);
                    if (stock==null) { detach(); return; }
                    if (!needsLocks && !stopping) {
                        stopping=true;
                        ((Service)owner).stopSelf();
                    }
                }
            }
        }
        // SCREEN_ON / USER_PRESENT may precede either system state by an arbitrary interval.
        // These Handler checks never wake the CPU. SCREEN_OFF cancels the pending check.
        boolean visible=screenOn && physicallyOn && keyguard!=null && !keyguard.isKeyguardLocked();
        if (screenOn && (demandPending || (requested && !visible))) {
            handler.postDelayed(checkVisibility,visibilityDelay);
            visibilityDelay=Math.min(IDLE_MS,2*visibilityDelay);
        }
        if (requested && visible) listen();
        else pauseDisplay();
        if (!screenAttached || (listening && (!receiverAttached || (Build.VERSION.SDK_INT>=23 && devices==null)))) {
            handler.postDelayed(retryRegistration,registrationDelay);
            registrationDelay=Math.min(IDLE_MS,2*registrationDelay);
        } else registrationDelay=FAST_MS;
    }
    private void listen() {
        if (!listening) {
            listening=true;
            initialSync=true;
            handler.postDelayed(audit,COALESCE_MS);
        }
        if (!receiverAttached) {
            IntentFilter filter=new IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION);
            filter.addAction(VOLUME);
            filter.addAction(MUTE);
            if (Build.VERSION.SDK_INT>=23) filter.addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED);
            receiverAttached=tryRegister(change,filter);
        }
        if (Build.VERSION.SDK_INT>=23 && devices==null) {
            try { devices=Routes.attach(this); }
            catch (RuntimeException e) {
                if (registrationDelay==FAST_MS) Log.w("VolumeAceWidget","Audio route registration will be retried",e);
            }
        }
    }
    private void pauseDisplay() {
        listening=false;
        if (devices!=null) {
            try { Routes.detach(this,devices); }
            catch (RuntimeException e) { Log.w("VolumeAceWidget","Audio route callback removal failed",e); }
            devices=null;
        }
        if (receiverAttached) {
            unregister(change);
            receiverAttached=false;
        }
        handler.removeCallbacks(audit);
        handler.removeCallbacks(events);
        pendingMask=0;
        activeUntil=0;
        nextAudit=0;
    }
    private boolean monitorReady() {
        if (current!=this || !listening) return false;
        if (canDisplay()) return true;
        // Force a fresh initial audit if visibility changes back between the two observations.
        pauseDisplay();
        configure();
        return false;
    }
    private void signal(int mask) {
        if (!monitorReady()) return;
        if (initialSync) {
            // Signals during the first snapshot are coalesced. After a failed read, a
            // new volume key can bring the full retry forward without hammering the audio service.
            if (reportingFailure && nextAudit!=0)
                scheduleAuditAt(Math.max(retrySampleAfter,SystemClock.uptimeMillis()+COALESCE_MS));
            return;
        }
        if (pendingMask==0) handler.postDelayed(events,COALESCE_MS);
        pendingMask|=mask;
    }
    private void processEvents() {
        int mask=pendingMask;pendingMask=0;
        if (mask==0 || !monitorReady()) return;
        if (((mask & VolumeLevels.RINGER_ROWS)!=0 && ringArmed)
                || ((mask & VolumeLevels.maskForStream(AudioManager.STREAM_MUSIC))!=0 && mediaArmed))
            runLock();
        sampleSafely(mask,false);
        scheduleAudit();
    }
    private void audit() {
        nextAudit=0;
        if (!monitorReady()) return;
        if (sampleSafely(VolumeLevels.ALL,initialSync)) initialSync=false;
        scheduleAudit();
    }
    private boolean sampleSafely(int mask,boolean forceLegacy) {
        try {
            sample(mask,forceLegacy);
            reportingFailure=false;
            return true;
        } catch (RuntimeException e) {
            // Widget / audio services may become temporarily unavailable after a system restart.
            // Reconcile all streams and retry delivery, including legacy widgets, on the next audit.
            levels.initialized=false;
            initialSync=true;
            if (!reportingFailure) Log.w("VolumeAceWidget","Volume read or widget delivery failed; retrying",e);
            reportingFailure=true;
            retrySampleAfter=SystemClock.uptimeMillis()+FAST_MS;
            return false;
        }
    }
    private void sample(int mask,boolean forceLegacy) {
        AppWidgetManager manager=AppWidgetManager.getInstance(owner);
        int[] ids=manager.getAppWidgetIds(new ComponentName(owner,AmberWidget.class));
        boolean changed=AmberWidget.sample(owner,manager,ids,false,mask,levels);
        if (changed && !initialSync) activeUntil=SystemClock.uptimeMillis()+ACTIVE_MS;
        if (changed || forceLegacy) {
            for (String cls:LEGACY_WIDGETS) {
                Intent update=new Intent("it.braincrash.volumeace.VOLUME_CHANGED")
                        .setClassName(owner,"it.braincrash.volumeace."+cls);
                AmberWidget.sendPlaced(owner,update);
            }
        }
    }
    private void scheduleAudit() {
        long now=SystemClock.uptimeMillis();
        long at=now<activeUntil ? Math.min(now+FAST_MS,activeUntil) : now+IDLE_MS;
        scheduleAuditAt(at);
    }
    private void scheduleAuditAt(long at) {
        // A stream of button presses must not push back the full reconciliation.
        if (nextAudit!=0 && nextAudit<=at) return;
        handler.removeCallbacks(audit);nextAudit=at;
        handler.postAtTime(audit,at);
    }
    private void updateLocks() {
        ringArmed &= prefs.getBoolean("lock_ring",false);
        mediaArmed &= prefs.getBoolean("lock_media",false);
        handler.removeCallbacks(lockTick);
        if (stock!=null && lock()) handler.post(lockTick);
    }
    private void runLock() {
        if (current!=this || stock==null || !lock()) return;
        try {
            stock.run();
            lockFailureLogged=false;
        } catch (SecurityException | IllegalStateException e) {
            // Audio policy can refuse a restore while Do Not Disturb or an output route changes.
            // The stock runnable schedules itself only after a successful restore.
            if (!lockFailureLogged) Log.w("VolumeAceWidget","Audio lock temporarily unavailable",e);
            lockFailureLogged=true;
            handler.removeCallbacks(lockTick);
            handler.postDelayed(lockTick,IDLE_MS);
        }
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
        if (m!=null && m.owner==s) m.detach();
    }
    private void detach() {
        pauseDisplay();
        handler.removeCallbacks(lockTick);
        handler.removeCallbacks(checkVisibility);
        prefs.unregisterOnSharedPreferenceChangeListener(preferencesChanged);
        handler.removeCallbacks(retryRegistration);
        if (screenAttached) {
            unregister(screen);
            screenAttached=false;
        }
        current=null;
    }
    private static final class Routes extends AudioDeviceCallback {
        private final VolumeMonitor monitor;
        Routes(VolumeMonitor m) { monitor=m; }
        static Object attach(VolumeMonitor m) {
            Routes r=new Routes(m);
            ((AudioManager)m.owner.getSystemService(Context.AUDIO_SERVICE)).registerAudioDeviceCallback(r,m.handler);
            return r;
        }
        static void detach(VolumeMonitor m,Object r) {
            ((AudioManager)m.owner.getSystemService(Context.AUDIO_SERVICE)).unregisterAudioDeviceCallback((Routes)r);
        }
        @Override public void onAudioDevicesAdded(AudioDeviceInfo[] d) {monitor.signal(VolumeLevels.ALL);}
        @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] d) {monitor.signal(VolumeLevels.ALL);}
    }
}

package app.hiro.clock;

import android.app.*;
import android.content.*;
import android.os.*;
import java.util.List;

public final class RingService extends Service {
    static final String CHANNEL="wake_v1";
    static final String RETRY_MUSIC="app.hiro.clock.RETRY_MUSIC";
    static final int NOTICE=730;
    static final String OVER_APPS="musicAlarmScreenOverApps";
    static boolean showOverApps(Context c){
        return Timetable.prefs(c).getBoolean(OVER_APPS,false) && android.provider.Settings.canDrawOverlays(c);
    }
    static RingService instance;
    Alarm current;
    WakeAudio sound;
    PowerManager.WakeLock lock;
    final Handler handler=new Handler(Looper.getMainLooper());
    private Runnable wakeCheck;
    private final BroadcastReceiver screenOn=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){cancelWakeCheck();}
    };
    final Runnable expire=()->{if(current!=null)finishAlarm(false);};
    static boolean active(String id,long stamp){return instance!=null && instance.current!=null && id.equals(instance.current.id)&&stamp==instance.current.ringing;}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onCreate(){
        super.onCreate();instance=this;new AlarmVolume(this).restore();
        registerAlarmChannel(this);
    }
    static void registerAlarmChannel(Context c){
        NotificationChannel ch=new NotificationChannel(CHANNEL,"アラーム",NotificationManager.IMPORTANCE_HIGH);
        ch.setSound(null,null);ch.enableVibration(false);ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        c.getSystemService(NotificationManager.class).createNotificationChannel(ch);
    }
    @Override public int onStartCommand(Intent i,int flags,int startId){
        String action=i==null?null:i.getAction();
        if(Timetable.FIRE.equals(action)){
            boolean accepted=Timetable.fire(this,i.getStringExtra("id"),i.getLongExtra("stamp",0),System.currentTimeMillis());
            if(!accepted && current==null)startForeground(NOTICE,new Notification.Builder(this,CHANNEL)
                .setSmallIcon(R.drawable.mark).setContentTitle("アラーム").build());
        }else if(i!=null && (Timetable.STOP.equals(action)||Timetable.SNOOZE.equals(action))){
            Timetable.finish(this,i.getStringExtra("id"),i.getLongExtra("stamp",0),Timetable.SNOOZE.equals(action),System.currentTimeMillis());
        }
        sync();return current==null?START_NOT_STICKY:START_STICKY;
    }
    static void postSync(){
        RingService s=instance;
        if(s!=null)s.handler.post(()->{if(instance==s)s.sync();});
    }
    void sync(){
        Alarm timer=Countdown.read(this).ringingAlarm();
        Alarm live=current==null?null:Timetable.occurrence(this,current.id);
        if(live!=null && live.ringing==current.ringing){
            showWaitingTimer(timer);
            return;
        }
        clean();
        long now=System.currentTimeMillis();
        List<Alarm> alarms=Timetable.all(this);
        if(timer!=null)alarms.add(timer);
        for(Alarm a:alarms){
            if(a.ringing<=0)continue;
            if(now-a.ringing>=Timetable.MAX_RING)Timetable.finish(this,a.id,a.ringing,false,now);
            else if(current==null || a.ringing<current.ringing)current=a;
        }
        if(current==null){stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();return;}
        lock=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"HiroAlarm:Ringing");
        lock.acquire(Timetable.MAX_RING+2000);
        sound=new WakeAudio(this,current);
        boolean isTimer=Countdown.ID.equals(current.id);
        boolean asleep=screenAsleep();
        if(!isTimer && asleep && showOverApps(this))scheduleWakeCheck(current);
        startForeground(isTimer?TimerNotifications.FINISHED_ID:NOTICE,notification(true));
        showWaitingTimer(timer);
        Page visible=Page.foreground();
        if(!isTimer && !asleep && visible!=null && (!(visible instanceof RingActivity) ||
            !((RingActivity)visible).shows(current.id,current.ringing))){
            try{visible.startActivity(ringIntent(this,current));}catch(RuntimeException unavailable){/* Notification is already posted. */}
        }
        else if(!isTimer && !asleep && visible==null && !current.playlist.isEmpty() && showOverApps(this)
                && !TimerNotifications.lockedOrAsleep(this)){
            // The user enabled the visible ringing screen for music alarms while another app is open.
            try{startActivity(ringIntent(this,current));}catch(RuntimeException unavailable){/* The alarm notification remains actionable. */}
        }
        getSystemService(VibratorManager.class).getDefaultVibrator().vibrate(
            VibrationEffect.createWaveform(new long[]{0,350,300,350,2600},0),
            new VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_ALARM).build());
        sound.start();
        handler.postDelayed(expire,Math.max(1000,Timetable.MAX_RING-(now-current.ringing)));
    }
    private boolean screenAsleep(){
        if(!getSystemService(PowerManager.class).isInteractive())return true;
        android.view.Display display=getSystemService(android.hardware.display.DisplayManager.class).getDisplay(android.view.Display.DEFAULT_DISPLAY);
        if(display==null)return false;
        int state=display.getState();
        return state==android.view.Display.STATE_OFF || state==android.view.Display.STATE_DOZE ||
                state==android.view.Display.STATE_DOZE_SUSPEND;
    }
    private void scheduleWakeCheck(Alarm alarm){
        // A normal full-screen notification gets the first opportunity to wake the display.
        registerReceiver(screenOn,new IntentFilter(Intent.ACTION_SCREEN_ON),RECEIVER_NOT_EXPORTED);
        wakeCheck=()->{
            cancelWakeCheck();
            if(current!=alarm || !screenAsleep() || !showOverApps(this))return;
            NotificationManager manager=getSystemService(NotificationManager.class);
            NotificationChannel channel=manager.getNotificationChannel(CHANNEL);
            if(!manager.areNotificationsEnabled() || (Build.VERSION.SDK_INT>=34 && !manager.canUseFullScreenIntent()) ||
                    channel==null || channel.getImportance()<NotificationManager.IMPORTANCE_HIGH ||
                    channel.getLockscreenVisibility()==Notification.VISIBILITY_SECRET ||
                    manager.getCurrentInterruptionFilter()!=NotificationManager.INTERRUPTION_FILTER_ALL)return;
            Alarm live=Timetable.occurrence(this,alarm.id);
            if(live==null || live.ringing!=alarm.ringing)return;
            try{startActivity(ringIntent(this,alarm));}catch(RuntimeException unavailable){/* The alarm remains in the notification shade. */}
        };
        handler.postDelayed(wakeCheck,1500);
    }
    private void cancelWakeCheck(){
        if(wakeCheck==null)return;
        handler.removeCallbacks(wakeCheck);wakeCheck=null;
        unregisterReceiver(screenOn);
    }
    // The timer's Stop action must be available even while an earlier alarm owns the speaker.
    long waitingTimerStamp;
    private void showWaitingTimer(Alarm timer){
        if(timer==null){waitingTimerStamp=0;return;}
        if(!Countdown.ID.equals(current.id) && timer.ringing!=waitingTimerStamp &&
                System.currentTimeMillis()-timer.ringing<Timetable.MAX_RING){
            getSystemService(NotificationManager.class).notify(TimerNotifications.FINISHED_ID,TimerNotifications.finished(this,timer));
            waitingTimerStamp=timer.ringing;
        }
    }
    PendingIntent action(String action){
        return PendingIntent.getService(this,0,Timetable.identity(this,RingService.class,action,current.id,current.ringing),Timetable.FLAGS);
    }
    static Intent ringIntent(Context c,Alarm alarm){
        return Timetable.identity(c,RingActivity.class,"ring",alarm.id,alarm.ringing)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }
    Notification notification(boolean show){
        if(Countdown.ID.equals(current.id))return TimerNotifications.finished(this,current);
        PendingIntent open=PendingIntent.getActivity(this,0,ringIntent(this,current),Timetable.FLAGS);
        String message=current.playlist.isEmpty()?"アラーム":sound!=null && sound.state==WakeAudio.Result.TONE?
            "通常音 · "+sound.fallbackReason:"Apple Music  ·  "+current.playlist;
        Notification.Builder n=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.mark)
            .setContentTitle(current.time()+"  アラーム").setContentText(message).setContentIntent(open)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setCategory(Notification.CATEGORY_ALARM).setVisibility(Notification.VISIBILITY_PUBLIC).setOngoing(true)
            .setOnlyAlertOnce(!show);
        n.addAction(new Notification.Action.Builder(null,"5分スヌーズ",action(Timetable.SNOOZE)).build());
        n.addAction(new Notification.Action.Builder(null,"停止",action(Timetable.STOP)).build());
        if(!current.playlist.isEmpty() && sound!=null && (sound.state==WakeAudio.Result.TONE ||
                (sound.state==WakeAudio.Result.WAITING && sound.controller==null))){
            PendingIntent retry=PendingIntent.getActivity(this,0,ringIntent(this,current).setAction(RETRY_MUSIC),Timetable.FLAGS);
            n.addAction(new Notification.Action.Builder(null,"登録曲を再生",retry).build());
        }
        // Scope the Android 15+ creator opt-in to the system's immutable alarm-screen intent.
        Bundle options=Build.VERSION.SDK_INT>=35?ActivityOptions.makeBasic()
                .setPendingIntentCreatorBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                .toBundle():null;
        PendingIntent fullScreen=PendingIntent.getActivity(this,1,ringIntent(this,current),Timetable.FLAGS,options);
        n.setFullScreenIntent(fullScreen,true);
        return n.build();
    }
    void refreshNotification(){
        if(current==null || Countdown.ID.equals(current.id))return;
        getSystemService(NotificationManager.class).notify(NOTICE,notification(false));
        Page visible=Page.foreground();
        if(visible instanceof RingActivity)((RingActivity)visible).updateMusicStatus();
    }
    void retryMusic(String id,long stamp){
        if(!active(id,stamp) || current.playlist.isEmpty() || sound==null)return;
        if(sound.state==WakeAudio.Result.WAITING){sound.requestFromControls();return;}
        if(sound.state!=WakeAudio.Result.TONE)return;
        sound.end();
        sound=new WakeAudio(this,current);
        refreshNotification();sound.start(true);
    }
    void finishAlarm(boolean snooze){
        if(current!=null)Timetable.finish(this,current.id,current.ringing,snooze,System.currentTimeMillis());sync();
    }
    void clean(){
        cancelWakeCheck();
        handler.removeCallbacks(expire);
        if(sound!=null){sound.end();sound=null;}
        if(current!=null)getSystemService(VibratorManager.class).getDefaultVibrator().cancel();
        if(lock!=null && lock.isHeld())lock.release();
        lock=null;current=null;
    }
    @Override public void onDestroy(){handler.removeCallbacksAndMessages(null);clean();if(instance==this)instance=null;super.onDestroy();}
}

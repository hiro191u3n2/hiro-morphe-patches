package app.hiro.clocknext;

import android.app.*;
import android.content.*;
import android.os.*;
import java.util.List;

public final class RingService extends Service {
    static final String CHANNEL="wake_v1";
    static final String RETRY_MUSIC="app.hiro.clocknext.RETRY_MUSIC";
    static final int NOTICE=730;
    private static final java.util.Comparator<Alarm> QUEUE_ORDER=java.util.Comparator
        .comparingLong(Alarm::firedAt).thenComparing(a->Countdown.ID.equals(a.id)).thenComparing(a->a.id);
    private static final java.util.Comparator<Alarm> PLAY_ORDER=java.util.Comparator
        .comparing((Alarm a)->a.soundSince==Alarm.WAITING_FOR_SPEAKER)
        .thenComparing(QUEUE_ORDER);
    static final String WAKE_PANEL="screenOffAlarmControls";
    static final String OVER_APPS="musicAlarmScreenOverApps";
    // Existing installations may have enabled this second attempt for a sleeping screen.
    static boolean legacyWakeRetry(Context c){
        return Timetable.flag(c,OVER_APPS,false) && android.provider.Settings.canDrawOverlays(c);
    }
    static boolean useWakePanel(Context c){
        boolean enabled=Timetable.flag(c,WAKE_PANEL,true);
        return enabled && android.provider.Settings.canDrawOverlays(c);
    }
    static RingService instance;
    Alarm current;
    WakeAudio sound;
    PowerManager.WakeLock lock;
    final Handler handler=new Handler(Looper.getMainLooper());
    static final int RETRIED_NOTICE=734;
    private int timedNotice=NOTICE;
    private boolean musicNoticePending;
    private boolean firstCommand=true;
    private boolean vibrating;
    private AlarmScreenWake screenWake;
    final Runnable expire=()->{if(current!=null){Timetable.expire(this,current,System.currentTimeMillis());sync();}};
    static boolean speakerBusy(){return instance!=null && instance.current!=null;}
    static Alarm speakerBeforeDelivery(Context c,long now){
        if(speakerBusy()){
            Alarm current=instance.current;
            Alarm live=Timetable.occurrence(c,current.id);
            if(live!=null && live.ringing==current.ringing && Timetable.canResumeSound(c,live,now))return live;
        }
        // A FIRE command can recreate the service before its old speaker has been restored.
        Alarm owner=null;
        List<Alarm> saved=Timetable.all(c);
        Alarm timer=Countdown.read(c).ringingAlarm();
        if(timer!=null)saved.add(timer);
        for(Alarm candidate:saved){
            if(candidate.ringing<=0 || !Timetable.canResumeSound(c,candidate,now))continue;
            if(owner==null || PLAY_ORDER.compare(candidate,owner)<0)owner=candidate;
        }
        return owner;
    }
    static void migrateLegacyQueue(Context c){
        List<Alarm> waiting=Timetable.all(c);
        Alarm timer=Countdown.read(c).ringingAlarm();
        if(timer!=null)waiting.add(timer);
        waiting.removeIf(a->a.ringing<=0 || a.soundSince!=Alarm.WAITING_FOR_SPEAKER ||
            a.waitWindow>0 || a.waitUntil<=0 || a.soundDeadline<=0);
        waiting.sort(QUEUE_ORDER);
        // Old releases gave all waiters behind the same speaker its single recovery deadline.
        // Work backwards so even an interrupted upgrade preserves earlier positions.
        for(int i=waiting.size()-1;i>=0;i--){
            Alarm a=waiting.get(i);
            long preceding=0;
            for(int j=0;j<i;j++){
                Alarm other=waiting.get(j);
                if(other.soundBoot==a.soundBoot && Math.abs(other.soundDeadline-a.soundDeadline)<1000 &&
                        Math.abs(other.waitUntil-a.waitUntil)<1000)preceding+=other.ringDuration();
            }
            a.waitWindow=2*Timetable.MAX_RING+preceding;
            a.waitUntil+=preceding;
            a.soundDeadline+=preceding;
            storeWaiting(c,a);
        }
    }
    private static void storeWaiting(Context c,Alarm a){
        if(Countdown.ID.equals(a.id))Countdown.updateWait(c,a);else Timetable.store(c,a);
    }
    private static RingActivity focusedControls(Alarm alarm){
        Page page=Page.foreground();
        return alarm!=null && alarm.wakeScreen && page instanceof RingActivity &&
            ((RingActivity)page).shows(alarm.id,alarm.ringing)?(RingActivity)page:null;
    }
    private static boolean sameClockSlot(Alarm first,Alarm second){
        return first!=null && first.wakeScreen && !Countdown.ID.equals(first.id) &&
            !Countdown.ID.equals(second.id) && first.firedAt()==second.firedAt();
    }
    boolean waitingForSameScreen(Alarm owner){
        if(focusedControls(owner)==null || !active(owner.id,owner.ringing))return false;
        return waitingBehind(this,owner,System.currentTimeMillis()).stream()
            .anyMatch(next->next.wakeScreen && sameClockSlot(owner,next));
    }
    static void prepareDelivery(Context c,Alarm incoming,long now,long soundStart){
        Alarm speaker=speakerBeforeDelivery(c,now);
        if(speaker==null){
            incoming.soundSince=soundStart;
            incoming.rememberSoundClock(c,now);
            return;
        }
        // Android dispatches equal-time reservations separately. The first alarm can
        // already have lit the lock screen when the next FIRE arrives for that same slot.
        if(!incoming.wakeScreen && sameClockSlot(speaker,incoming) &&
                (TimerNotifications.lockedOrAsleep(c) || focusedControls(speaker)!=null))incoming.wakeScreen=true;
        List<Alarm> queue=waitingBehind(c,speaker,now);
        queue.add(incoming);
        assignWaits(c,speaker,now,queue,incoming);
    }

    private static List<Alarm> waitingBehind(Context c,Alarm speaker,long now){
        List<Alarm> queue=Timetable.all(c);
        Alarm timer=Countdown.read(c).ringingAlarm();
        if(timer!=null)queue.add(timer);
        queue.removeIf(a->a.id.equals(speaker.id) || a.ringing<=0 ||
            a.soundSince!=Alarm.WAITING_FOR_SPEAKER || !Timetable.canResumeSound(c,a,now));
        return queue;
    }

    private static void assignWaits(Context c,Alarm speaker,long now,List<Alarm> queue,Alarm incoming){
        if(queue.isEmpty())return;
        queue.sort(QUEUE_ORDER);
        long elapsed=SystemClock.elapsedRealtime();
        int boot=Countdown.bootCount(c);
        long remaining=Math.max(0,speaker.ringDuration()-speaker.soundAge(c,now));
        for(Alarm a:queue){
            // Each pending occurrence gets its recovery window after every preceding turn.
            long window=remaining+Timetable.MAX_RING;
            remaining+=a.ringDuration();
            if(a!=incoming && a.soundSince==Alarm.WAITING_FOR_SPEAKER && a.waitWindow>0 &&
                    a.soundBoot==boot && Math.abs(a.soundDeadline-(elapsed+window))<1000)continue;
            a.soundSince=Alarm.WAITING_FOR_SPEAKER;
            a.waitWindow=window;a.waitUntil=now+window;a.soundDeadline=elapsed+window;a.soundBoot=boot;
            if(a!=incoming)storeWaiting(c,a);
        }
    }

    static boolean active(String id,long stamp){return instance!=null && instance.current!=null && id.equals(instance.current.id)&&stamp==instance.current.ringing;}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onCreate(){
        super.onCreate();instance=this;new AlarmVolume(this).restore();
        migrateLegacyQueue(this);
    }
    static void registerAlarmChannel(Context c){
        NotificationChannel ch=new NotificationChannel(CHANNEL,"アラーム",NotificationManager.IMPORTANCE_HIGH);
        ch.setSound(null,null);ch.enableVibration(false);ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        c.getSystemService(NotificationManager.class).createNotificationChannel(ch);
    }
    @Override public int onStartCommand(Intent i,int flags,int startId){
        // Another start can reach a service after an earlier promotion was refused.
        instance=this;
        String action=i==null?null:i.getAction();
        boolean restoring=firstCommand || (current==null && (i==null || Reconcile.RESUME_RINGING.equals(action)));
        firstCommand=false;
        if(Timetable.FIRE.equals(action)){
            Timetable.fire(this,i.getStringExtra("id"),i.getLongExtra("stamp",0),System.currentTimeMillis());
        }else if(i!=null && (Timetable.STOP.equals(action)||Timetable.SNOOZE.equals(action))){
            Timetable.finish(this,i.getStringExtra("id"),i.getLongExtra("stamp",0),Timetable.SNOOZE.equals(action),System.currentTimeMillis());
        }
        sync(Timetable.FIRE.equals(action) || Reconcile.RESUME_RINGING.equals(action));
        // Android may restart us with a new FIRE or a delayed control after consuming
        // a different one-shot delivery. Repair saved reservations after handling that command.
        if(restoring && instance==this)Reconcile.restore(this,null);
        if(RETRY_MUSIC.equals(action))retryMusic(i.getStringExtra("id"),i.getLongExtra("stamp",0));
        return current==null?START_NOT_STICKY:START_STICKY;
    }
    static void postSync(){
        RingService s=instance;
        if(s!=null)s.handler.post(()->{if(instance==s)s.sync();});
    }
    void sync(){sync(false);}
    private void sync(boolean foregroundStart){
        Countdown countdown=Countdown.read(this);
        Alarm timer=countdown.ringingAlarm();
        Alarm live=current==null?null:Timetable.occurrence(this,current.id);
        long now=System.currentTimeMillis();
        if(live!=null && live.ringing==current.ringing && Timetable.canResumeSound(this,live,now)){
            current.vibrate=live.vibrate;
            setVibrating(current.vibrate);
            assignWaits(this,live,now,waitingBehind(this,live,now),null);
            showWaitingTimer(timer);
            return;
        }
        Alarm previous=current;
        RingActivity previousScreen=focusedControls(previous);
        clean();
        List<Alarm> alarms=Timetable.all(this);
        if(timer!=null)alarms.add(timer);
        for(java.util.Iterator<Alarm> it=alarms.iterator();it.hasNext();){
            Alarm a=it.next();
            if(a.ringing<=0){it.remove();continue;}
            if(!Timetable.canResumeSound(this,a,now)){
                Timetable.expire(this,a,now);
                if(a==timer)timer=null;
                it.remove();
            }else if(current==null || PLAY_ORDER.compare(a,current)<0)current=a;
        }
        if(current==null){
            // Even a late, already-dismissed exact alarm was delivered as a foreground service.
            if(foregroundStart)promote(NOTICE,false);
            stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();return;
        }
        boolean isTimer=Countdown.ID.equals(current.id);
        boolean queued=current.soundSince==Alarm.WAITING_FOR_SPEAKER;
        if(queued){
            current.soundSince=now;
            current.rememberSoundClock(this,now);
        }
        // Promotion or service recovery can occur long after the screen-off delivery.
        // Keep previously issued user controls valid, but do not automatically reopen
        // the lockscreen UI over an already unlocked foreground app.
        boolean handoff=previousScreen!=null && sameClockSlot(previous,current) && current.wakeScreen;
        boolean wakeScreen=current.wakeScreen && (isTimer || handoff || TimerNotifications.lockedOrAsleep(this));
        timedNotice=NOTICE;
        if(!promote(isTimer?TimerNotifications.FINISHED_ID:timedNotice,wakeScreen)){
            // Keep the occurrence and its controls, including a queued turn that has
            // not sounded. A subsequent alarm wake can start an eligible service.
            current=null;
            instance=null;
            Reconcile.retryLater(this);
            stopSelf();
            return;
        }
        if(queued){
            if(isTimer)countdown.beginQueuedSound(this,now);else Timetable.store(this,current);
        }
        current.wakeScreen=wakeScreen;
        alarms.remove(current);
        assignWaits(this,current,now,alarms,null);
        try{
            lock=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"HiroAlarm:Ringing");
            lock.acquire(current.ringDuration()+2000);
        }catch(RuntimeException unavailable){android.util.Log.w("RingService","Wake lock unavailable",unavailable);}
        sound=new WakeAudio(this,current);
        if(!isTimer && current.wakeScreen){
            screenWake=new AlarmScreenWake(this,current);
            screenWake.start();
            // SystemUI may keep the first alarm on top instead of launching another
            // full-screen notification while that activity is already covering the lock screen.
            if(handoff)previousScreen.showHandoff(current);
        }
        showWaitingTimer(timer);
        setVibrating(current.vibrate);
        sound.start();
        if(!isTimer)notifyClockControls();
        handler.postDelayed(expire,Math.max(1000,current.ringDuration()-current.soundAge(this,now)));
    }
    private boolean promote(int noticeId,boolean wakeScreen){
        try{
            registerAlarmChannel(this);
            Notification notice=current==null?new Notification.Builder(this,CHANNEL)
                .setSmallIcon(R.drawable.mark).setContentTitle("アラーム").build():notification(true,wakeScreen);
            startForeground(noticeId,notice);
            return true;
        }catch(RuntimeException unavailable){
            android.util.Log.w("RingService","Alarm foreground notification unavailable",unavailable);
            return false;
        }
    }
    private void notifyClockControls(){
        // Promotion after a timer stop and sticky service recovery can happen without a clock edit.
        sendBroadcast(new Intent("app.hiro.clocknext.CHANGED").setPackage(getPackageName()));
        LockAlarmWidget.refresh(this);
    }
    private void setVibrating(boolean enabled){
        if(vibrating==enabled)return;
        try{
            Vibrator vibrator=getSystemService(VibratorManager.class).getDefaultVibrator();
            if(enabled){
                vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0,350,300,350,2600},0),
                    new VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_ALARM).build());
            }else vibrator.cancel();
            vibrating=enabled;
        }catch(RuntimeException unavailable){
            android.util.Log.w("RingService","Vibration unavailable",unavailable);
        }
    }
    void alarmWindowFocused(){
        if(screenWake!=null)screenWake.confirmVisible();
    }
    void repostAlarmScreen(){
        startForeground(RETRIED_NOTICE,notification(true));
        timedNotice=RETRIED_NOTICE;
        musicNoticePending=false;
        getSystemService(NotificationManager.class).cancel(NOTICE);
    }
    // The timer's Stop action must be available even while an earlier alarm owns the speaker.
    long waitingTimerStamp;
    private void showWaitingTimer(Alarm timer){
        if(timer==null){waitingTimerStamp=0;return;}
        if(!Countdown.ID.equals(current.id) && timer.ringing!=waitingTimerStamp &&
                timer.soundAge(this,System.currentTimeMillis())<Timetable.MAX_RING){
            try{
                getSystemService(NotificationManager.class).notify(TimerNotifications.FINISHED_ID,TimerNotifications.finished(this,timer));
                waitingTimerStamp=timer.ringing;
            }catch(RuntimeException unavailable){android.util.Log.w("RingService","Waiting timer popup unavailable",unavailable);}
        }
    }
    PendingIntent action(String action){
        return PendingIntent.getService(this,0,Timetable.identity(this,RingService.class,action,current.id,current.ringing),Timetable.FLAGS);
    }
    static Intent ringIntent(Context c,Alarm alarm){
        return Timetable.identity(c,RingActivity.class,"ring",alarm.id,alarm.ringing)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }
    // MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS is public from API 36. Compile SDK 35.
    static int fullScreenStartMode(int sdk){
        return sdk>=36?3:ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED;
    }
    String alarmChannel(){
        return TimerNotifications.channelForVibration(this,CHANNEL,current.vibrate);
    }
    Notification notification(boolean show){return notification(show,current.wakeScreen);}
    private Notification notification(boolean show,boolean wakeScreen){
        if(Countdown.ID.equals(current.id))return TimerNotifications.finished(this,current);
        String message=current.playlist.isEmpty()?"アラーム":sound!=null && sound.state==WakeAudio.Result.TONE?
            "通常音 · "+sound.fallbackReason:"Apple Music  ·  "+current.playlist;
        Notification.Builder n=new Notification.Builder(this,alarmChannel()).setSmallIcon(R.drawable.mark)
            .setContentTitle(current.time()+(current.snoozeNumber==0?"  アラーム":"  スヌーズ "+current.snoozeNumber+"/"+Alarm.SNOOZE_LIMIT)).setContentText(message)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setCategory(Notification.CATEGORY_ALARM).setVisibility(Notification.VISIBILITY_PUBLIC).setOngoing(true)
            .setOnlyAlertOnce(!show);
        if(!wakeScreen){
            n.setStyle(new Notification.BigTextStyle().bigText(message));
            n.addAction(new Notification.Action.Builder(null,"停止",action(Timetable.STOP)).build());
            if(!current.playlist.isEmpty() && sound!=null && sound.state==WakeAudio.Result.TONE){
                n.addAction(new Notification.Action.Builder(null,"登録曲を再生",action(RETRY_MUSIC)).build());
            }
            return n.build();
        }
        n.setContentIntent(PendingIntent.getActivity(this,0,ringIntent(this,current),Timetable.FLAGS));
        if(current.snoozeNumber<Alarm.SNOOZE_LIMIT)
            n.addAction(new Notification.Action.Builder(null,Alarm.SNOOZE_MINUTES+"分スヌーズ",action(Timetable.SNOOZE)).build());
        n.addAction(new Notification.Action.Builder(null,"停止",action(Timetable.STOP)).build());
        if(!current.playlist.isEmpty() && (sound==null || sound.state==WakeAudio.Result.TONE ||
                (sound.state==WakeAudio.Result.WAITING && sound.controller==null))){
            PendingIntent retry=PendingIntent.getActivity(this,0,ringIntent(this,current).setAction(RETRY_MUSIC),Timetable.FLAGS);
            n.addAction(new Notification.Action.Builder(null,"登録曲を再生",retry).build());
        }
        if(!AlarmScreenWake.dismissed(this,current))n.setFullScreenIntent(fullScreen(this,current),true);
        return n.build();
    }
    static PendingIntent fullScreen(Context c,Alarm alarm){
        // Scope the creator opt-in to the system's immutable alarm-screen intent.
        Bundle options=Build.VERSION.SDK_INT>=35?ActivityOptions.makeBasic()
                .setPendingIntentCreatorBackgroundActivityStartMode(fullScreenStartMode(Build.VERSION.SDK_INT))
                .toBundle():null;
        return PendingIntent.getActivity(c,1,ringIntent(c,alarm).putExtra(AlarmScreenWake.AUTOMATIC,true),Timetable.FLAGS,options);
    }
    void refreshNotification(){
        if(current==null || Countdown.ID.equals(current.id) || current.playlist.isEmpty())return;
        // Let the full-screen request reach SystemUI before publishing silent status changes.
        musicNoticePending=true;
        if(screenWake!=null)screenWake.refreshPanel();
        if(screenWake==null || !screenWake.watching())flushMusicNotice();
        Page visible=Page.foreground();
        if(visible instanceof RingActivity)((RingActivity)visible).updateMusicStatus();
    }
    void flushMusicNotice(){
        if(!musicNoticePending)return;
        try{
            getSystemService(NotificationManager.class).notify(timedNotice,notification(false));
            musicNoticePending=false;
        }catch(RuntimeException unavailable){android.util.Log.w("RingService","Alarm status update unavailable",unavailable);}
    }
    void retryMusic(String id,long stamp){
        if(!active(id,stamp) || sound==null)return;
        Alarm saved=Timetable.load(this,id);
        if(saved==null || saved.ringing!=stamp || saved.playlist.isEmpty())return;
        if(sound.state==WakeAudio.Result.WAITING){sound.requestFromControls();return;}
        if(sound.state!=WakeAudio.Result.TONE)return;
        sound.end();
        boolean changedSelection=!current.playlist.equals(saved.playlist);
        current.playlist=saved.playlist;current.choice=saved.choice;
        if(changedSelection)notifyClockControls();
        sound=new WakeAudio(this,current);
        refreshNotification();sound.start(true);
    }
    void finishAlarm(boolean snooze){
        if(current!=null)Timetable.finish(this,current.id,current.ringing,snooze,System.currentTimeMillis());sync();
    }
    void clean(){
        musicNoticePending=false;
        if(screenWake!=null){
            screenWake.finish();
            screenWake=null;
        }
        if(current!=null && !Countdown.ID.equals(current.id))
            stopForeground(STOP_FOREGROUND_REMOVE);
        handler.removeCallbacks(expire);
        if(sound!=null){sound.end();sound=null;}
        setVibrating(false);
        try{if(lock!=null && lock.isHeld())lock.release();}
        catch(RuntimeException unavailable){android.util.Log.w("RingService","Wake lock already unavailable",unavailable);}
        lock=null;current=null;
    }
    @Override public void onDestroy(){handler.removeCallbacksAndMessages(null);clean();if(instance==this)instance=null;super.onDestroy();}
}

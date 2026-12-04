package app.hiro.clock;

import android.app.*;
import android.content.*;
import android.os.*;
import java.util.List;

public final class RingService extends Service {
    static final String CHANNEL="wake_v1";
    static final int NOTICE=730;
    static RingService instance;
    Alarm current;
    WakeAudio sound;
    PowerManager.WakeLock lock;
    final Handler handler=new Handler(Looper.getMainLooper());
    final Runnable expire=()->{if(current!=null)finishAlarm(false);};
    static boolean active(String id,long stamp){return instance!=null && instance.current!=null && id.equals(instance.current.id)&&stamp==instance.current.ringing;}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onCreate(){
        super.onCreate();instance=this;new AlarmVolume(this).restore();
        NotificationChannel ch=new NotificationChannel(CHANNEL,"アラーム",NotificationManager.IMPORTANCE_HIGH);
        ch.setSound(null,null);ch.enableVibration(false);ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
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
        Alarm live=current==null?null:Timetable.occurrence(this,current.id);
        if(live!=null && live.ringing==current.ringing)return;
        clean();
        long now=System.currentTimeMillis();
        List<Alarm> alarms=Timetable.all(this);
        Alarm timer=Countdown.read(this).ringingAlarm();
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
        startForeground(NOTICE,notification(true));
        Page visible=Page.foreground();
        if(visible!=null && (!(visible instanceof RingActivity) ||
            !((RingActivity)visible).shows(current.id,current.ringing))){
            try{visible.startActivity(ringIntent());}catch(RuntimeException unavailable){/* Notification is already posted. */}
        }
        getSystemService(VibratorManager.class).getDefaultVibrator().vibrate(
            VibrationEffect.createWaveform(new long[]{0,350,300,350,2600},0),
            new VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_ALARM).build());
        sound.start();
        handler.postDelayed(expire,Math.max(1000,Timetable.MAX_RING-(now-current.ringing)));
    }
    PendingIntent action(String action){
        return PendingIntent.getService(this,0,Timetable.identity(this,RingService.class,action,current.id,current.ringing),Timetable.FLAGS);
    }
    private Intent ringIntent(){
        return Timetable.identity(this,RingActivity.class,"ring",current.id,current.ringing)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }
    Notification notification(boolean show){
        PendingIntent open=PendingIntent.getActivity(this,0,ringIntent(),Timetable.FLAGS);
        boolean timer=Countdown.ID.equals(current.id);
        String message=timer?"設定した時間になりました":current.playlist.isEmpty()?"アラーム":sound!=null && sound.state==WakeAudio.Result.TONE?
            "通常音 · "+sound.fallbackReason:"Apple Music  ·  "+current.playlist;
        Notification.Builder n=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.mark)
            .setContentTitle(timer?"カウントダウン終了":current.time()+"  アラーム").setContentText(message).setContentIntent(open)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setCategory(Notification.CATEGORY_ALARM).setVisibility(Notification.VISIBILITY_PUBLIC).setOngoing(true)
            .setOnlyAlertOnce(!show);
        if(!timer)n.addAction(new Notification.Action.Builder(null,"5分スヌーズ",action(Timetable.SNOOZE)).build());
        n.addAction(new Notification.Action.Builder(null,"停止",action(Timetable.STOP)).build());
        n.setFullScreenIntent(open,true);
        return n.build();
    }
    void refreshNotification(){if(current!=null)getSystemService(NotificationManager.class).notify(NOTICE,notification(false));}
    void finishAlarm(boolean snooze){
        if(current!=null)Timetable.finish(this,current.id,current.ringing,snooze,System.currentTimeMillis());sync();
    }
    void clean(){
        handler.removeCallbacks(expire);
        if(sound!=null){sound.end();sound=null;}
        if(current!=null)getSystemService(VibratorManager.class).getDefaultVibrator().cancel();
        if(lock!=null && lock.isHeld())lock.release();
        lock=null;current=null;
    }
    @Override public void onDestroy(){handler.removeCallbacksAndMessages(null);clean();if(instance==this)instance=null;super.onDestroy();}
}

package app.hiro.clocknext;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.content.*;
import android.os.*;

public final class RingActivity extends Page {
    String id;long stamp;boolean registered;
    private final Runnable releaseDisplay=()->getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    private WakeFace wake;
    private String displayedPlaylist;
    final BroadcastReceiver updates=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){check();}};
    @Override protected void onCreate(Bundle b){super.onCreate(b);draw(getIntent());}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);draw(i);retryIfRequested();}
    @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);
        if(focused){
            RingService service=RingService.instance;
            if(service!=null)service.alarmWindowFocused();
            retryIfRequested();
        }}
    private void retryIfRequested(){
        if(!RingService.RETRY_MUSIC.equals(getIntent().getAction()) || Page.foreground()!=this)return;
        getIntent().setAction("ring");
        RingService service=RingService.instance;
        if(service!=null && RingService.active(id,stamp))service.retryMusic(id,stamp);
        else startOrRestore(Timetable.identity(this,RingService.class,RingService.RETRY_MUSIC,id,stamp));
    }
    @Override protected void onDestroy(){getWindow().getDecorView().removeCallbacks(releaseDisplay);super.onDestroy();}
    private void draw(Intent target){
        String nextId=target.getStringExtra("id");long nextStamp=target.getLongExtra("stamp",0);
        Alarm a=Timetable.occurrence(this,nextId);
        if(!recoverable(a,nextStamp) || a.soundSince==Alarm.WAITING_FOR_SPEAKER ||
                (!Countdown.ID.equals(nextId) && !a.wakeScreen)){
            // A delayed system notification can reach the singleTop activity for a newer alarm.
            check();
            return;
        }
        boolean sameOccurrence=nextId.equals(id) && nextStamp==stamp;
        if(target.getBooleanExtra(AlarmScreenWake.AUTOMATIC,false) && AlarmScreenWake.dismissed(this,a)){
            // SystemUI might have dispatched this launch before the user unlocked or
            // turned the screen off. A deliberate tap uses a separate PendingIntent.
            boolean manualControls=registered && !getIntent().getBooleanExtra(AlarmScreenWake.AUTOMATIC,false);
            if(id==null || (sameOccurrence && Page.foreground()!=this && !manualControls))finish();else check();
            return;
        }
        setIntent(target);
        // A late automatic launch must pass the occurrence and dismissal checks before
        // this task asks WindowManager to turn the display on.
        setShowWhenLocked(true);setTurnScreenOn(true);
        // SystemUI can deliver the same full-screen intent twice. Preserve the
        // stop gesture and keyboard/accessibility focus on the existing controls.
        if(sameOccurrence && a.playlist.equals(displayedPlaylist)){updateMusicStatus();return;}
        id=nextId;stamp=nextStamp;displayedPlaylist=a.playlist;
        boolean timer=Countdown.ID.equals(id);
        if(!timer && !sameOccurrence){
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON |
                    android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED |
                    android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            getWindow().getDecorView().removeCallbacks(releaseDisplay);
            getWindow().getDecorView().postDelayed(releaseDisplay,30_000);
        }
        if(timer){
            wake=null;
            page("カウントダウン終了");space(28);
            body.addView(label(Countdown.format(Countdown.read(this).duration),48,WHITE));
            space(30);button("停止",true,()->act(a,Timetable.STOP));
        }else{
            wake=new WakeFace(this,a,()->act(a,Timetable.STOP),()->{
                RingService service=RingService.instance;
                if(service!=null)service.retryMusic(a.id,a.ringing);
            });
            setContentView(wake);
            wake.requestApplyInsets();
            updateMusicStatus();
        }
    }
    @Override protected void onResume(){super.onResume();updateMusicStatus();
        if(!isFinishing() && RingService.instance==null)
            startOrRestore(new Intent(this,RingService.class).setAction(Reconcile.RESUME_RINGING));
        if(RingService.instance!=null)RingService.instance.alarmWindowFocused();}
    private void startOrRestore(Intent command){
        try{
            startService(command);
        }catch(IllegalStateException | SecurityException denied){
            // Visibility can change while Android is restoring the alarm activity.
            android.app.PendingIntent controls=android.app.PendingIntent.getActivity(this,0,getIntent(),Timetable.FLAGS);
            try{Reconcile.resumeRinging(this,controls);}
            catch(IllegalStateException | SecurityException unavailable){Reconcile.retryLater(this);}
        }
    }
    void updateMusicStatus(){
        if(wake==null)return;
        RingService service=RingService.instance;
        WakeAudio sound=RingService.active(id,stamp)?service.sound:null;
        wake.setMusicFailure(sound!=null && sound.state==WakeAudio.Result.TONE?sound.fallbackReason:null);
    }
    private boolean recoverable(Alarm a,long token){
        return a!=null && token>0 && a.ringing==token && (RingService.active(a.id,token) ||
            Timetable.canResumeSound(this,a,System.currentTimeMillis()));
    }
    void check(){
        if(id==null || !recoverable(Timetable.occurrence(this,id),stamp))finish();
    }
    private void act(Alarm a,String action){
        if(!shows(a.id,a.ringing))return;
        RingService service=RingService.instance;
        boolean handoff=service!=null && service.waitingForSameScreen(a);
        startService(Timetable.identity(this,RingService.class,action,a.id,a.ringing));
        if(!handoff)finish();
    }
    @Override protected void onStart(){super.onStart();registerReceiver(updates,new IntentFilter("app.hiro.clocknext.CHANGED"),RECEIVER_NOT_EXPORTED);registered=true;check();}
    @Override protected void onStop(){
        if(registered){unregisterReceiver(updates);registered=false;}
        setTurnScreenOn(false);
        getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        super.onStop();
    }
    void showHandoff(Alarm alarm){draw(RingService.ringIntent(this,alarm));}
    boolean shows(String alarmId,long occurrence){return alarmId.equals(id) && occurrence==stamp;}
    boolean requestApplePlayback(Intent request,java.util.function.BooleanSupplier prepareVolume){
        if(Page.foreground()!=this || !RingService.active(id,stamp))return false;
        // Only this visible alarm may hand off playback. Keep Apple outside the alarm task.
        ActivityManager.AppTask ownTask=null;
        try{
            for(ActivityManager.AppTask task:getSystemService(ActivityManager.class).getAppTasks()){
                ActivityManager.RecentTaskInfo info=task.getTaskInfo();
                if(info!=null && info.taskId==getTaskId()){ownTask=task;break;}
            }
        }catch(RuntimeException unavailable){/* A stale task must not prevent the playback request. */}
        if(!prepareVolume.getAsBoolean())return false;
        startActivity(request.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_NO_ANIMATION),
            ActivityOptions.makeCustomAnimation(this,0,0).toBundle());
        // Restore only this alarm, synchronously. Never take focus back later from another app.
        if(ownTask!=null){
            try{ownTask.moveToFront();return true;}catch(RuntimeException unavailable){}
        }
        try{
            Intent controls=new Intent(getIntent()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|
                Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_NO_ANIMATION);
            startActivity(controls);
        }catch(RuntimeException unavailable){/* The ongoing notification also opens these controls. */}
        return true;
    }
}

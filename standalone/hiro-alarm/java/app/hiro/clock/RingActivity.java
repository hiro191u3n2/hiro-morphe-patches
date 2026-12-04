package app.hiro.clock;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.content.*;
import android.os.*;
import android.widget.*;

public final class RingActivity extends Page {
    String id;long stamp;boolean registered;
    private final Runnable releaseDisplay=()->getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    TextView musicStatus;
    Button retryButton;
    final BroadcastReceiver updates=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){check();}};
    @Override protected void onCreate(Bundle b){super.onCreate(b);setShowWhenLocked(true);setTurnScreenOn(true);draw();}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);draw();retryIfRequested();}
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
        if(service!=null)service.retryMusic(id,stamp);
    }
    @Override protected void onDestroy(){getWindow().getDecorView().removeCallbacks(releaseDisplay);super.onDestroy();}
    void draw(){
        String previousId=id;long previousStamp=stamp;
        id=getIntent().getStringExtra("id");stamp=getIntent().getLongExtra("stamp",0);
        Alarm a=Timetable.occurrence(this,id);if(a==null||a.ringing!=stamp||stamp==0){finish();return;}
        boolean timer=Countdown.ID.equals(id);
        if(!timer && (!id.equals(previousId) || stamp!=previousStamp)){
            setShowWhenLocked(true);setTurnScreenOn(true);
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON |
                    android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED |
                    android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            getWindow().getDecorView().removeCallbacks(releaseDisplay);
            getWindow().getDecorView().postDelayed(releaseDisplay,30_000);
        }
        page(timer?"カウントダウン終了":"アラーム");space(28);
        body.addView(label(timer?Countdown.format(Countdown.read(this).duration):a.time(),timer?48:64,WHITE));
        musicStatus=null;retryButton=null;
        if(!a.playlist.isEmpty()){
            note("Apple Music  ·  "+a.playlist);
            musicStatus=label("",14,GRAY);body.addView(musicStatus);
            retryButton=button("登録曲を再生",false,()->{
                RingService service=RingService.instance;
                if(service!=null)service.retryMusic(id,stamp);
            });
            updateMusicStatus();
        }
        space(30);button("停止",true,()->act(Timetable.STOP));if(!timer)button("5分スヌーズ",false,()->act(Timetable.SNOOZE));
    }
    @Override protected void onResume(){super.onResume();updateMusicStatus();
        if(RingService.instance!=null)RingService.instance.alarmWindowFocused();}
    void updateMusicStatus(){
        if(musicStatus==null)return;
        RingService service=RingService.instance;
        WakeAudio sound=RingService.active(id,stamp)?service.sound:null;
        boolean failed=sound!=null && sound.state==WakeAudio.Result.TONE;
        musicStatus.setText(failed?"通常音 · "+sound.fallbackReason:"");
        int visibility=failed?android.view.View.VISIBLE:android.view.View.GONE;
        musicStatus.setVisibility(visibility);retryButton.setVisibility(visibility);
    }
    void check(){Alarm a=Timetable.occurrence(this,id);if(a==null||a.ringing!=stamp)finish();}
    void act(String action){
        startService(Timetable.identity(this,RingService.class,action,id,stamp));finish();
    }
    @Override protected void onStart(){super.onStart();registerReceiver(updates,new IntentFilter("app.hiro.clock.CHANGED"),RECEIVER_NOT_EXPORTED);registered=true;check();}
    @Override protected void onStop(){if(registered){unregisterReceiver(updates);registered=false;}super.onStop();}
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

package app.hiro.clock;
import android.content.*;
import android.os.*;
import android.widget.*;

public final class RingActivity extends Page {
    String id;long stamp;boolean registered;
    final BroadcastReceiver updates=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){check();}};
    @Override protected void onCreate(Bundle b){super.onCreate(b);setShowWhenLocked(true);setTurnScreenOn(true);draw();}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);draw();}
    void draw(){
        id=getIntent().getStringExtra("id");stamp=getIntent().getLongExtra("stamp",0);
        Alarm a=Timetable.load(this,id);if(a==null||a.ringing!=stamp||stamp==0){finish();return;}
        page("アラーム");space(28);body.addView(label(a.time(),64,WHITE));
        if(!a.playlist.isEmpty())note("Apple Music  ·  "+a.playlist);
        space(30);button("停止",true,()->act(Timetable.STOP));button("5分スヌーズ",false,()->act(Timetable.SNOOZE));
    }
    void check(){Alarm a=Timetable.load(this,id);if(a==null||a.ringing!=stamp)finish();}
    void act(String action){
        startService(Timetable.identity(this,RingService.class,action,id,stamp));finish();
    }
    @Override protected void onStart(){super.onStart();registerReceiver(updates,new IntentFilter("app.hiro.clock.CHANGED"),RECEIVER_NOT_EXPORTED);registered=true;check();}
    @Override protected void onStop(){if(registered){unregisterReceiver(updates);registered=false;}super.onStop();}
    @Override public void onWindowFocusChanged(boolean hasFocus){
        super.onWindowFocusChanged(hasFocus);
        if(hasFocus&&RingService.active(id,stamp)&&RingService.instance.sound!=null)
            RingService.instance.sound.launch(this,true);
    }
}

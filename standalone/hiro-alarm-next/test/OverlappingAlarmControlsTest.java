package app.hiro.clocknext;

import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.Switch;
import java.time.Duration;
import java.util.ArrayList;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class OverlappingAlarmControlsTest {
    private Context context;
    private MainActivity list;
    private RingService service;
    @Before public void setup(){
        context=RuntimeEnvironment.getApplication();
        Timetable.prefs(context).edit().clear().commit();
        context.createDeviceProtectedStorageContext().getSharedPreferences("countdown",Context.MODE_PRIVATE).edit().clear().commit();
        list=Robolectric.buildActivity(MainActivity.class).setup().get();
        service=Robolectric.buildService(RingService.class).create().get();
    }
    @After public void cleanup(){if(service!=null)service.onDestroy();}
    private void flush(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
    private Alarm alarm(String id,String playlist,long due){
        Alarm a=new Alarm(id);a.hour=7;a.minute=30;a.playlist=playlist;a.due=due;a.enabled=true;
        Timetable.install(context,a);return a;
    }
    private long stamp(){long now=System.currentTimeMillis();return now%60000==0?now-1:now;}
    private void fire(Alarm a){
        service.onStartCommand(Timetable.identity(context,RingService.class,Timetable.FIRE,a.id,a.due),0,1);
        flush();
    }
    private void soundTimer(){
        Countdown timer=Countdown.read(context);assertTrue(timer.start(context,1000));
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        service.onStartCommand(timer.alarmIntent(context),0,2);flush();
        assertEquals(Countdown.ID,service.current.id);
    }
    private Button stop(){
        ArrayList<View> views=new ArrayList<>();
        list.body.findViewsWithText(views,"のアラームを停止",View.FIND_VIEWS_WITH_TEXT);
        for(View v:views)if(v instanceof Button)return (Button)v;
        return null;
    }
    private Switch alarmSwitch(String playlist){
        ArrayList<View> views=new ArrayList<>();
        list.body.findViewsWithText(views,"07:30のアラーム",View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        for(View v:views)if(v instanceof Switch && v.getContentDescription().toString().contains(playlist))return (Switch)v;
        return null;
    }
    @Test public void visibleListGetsStopControlsWhenTimerHandsSpeakerToWaitingClocks(){
        soundTimer();
        long due=stamp();
        Alarm a=alarm("first","朝の曲",due),b=alarm("second","休日の曲",due);
        fire(a);fire(b);assertNull(stop());
        service.finishAlarm(false);flush();
        Alarm playing=service.current;assertNotNull(playing);assertNotEquals(Countdown.ID,playing.id);
        Button firstStop=stop();assertNotNull("the list lost the promoted clock's Stop control",firstStop);
        assertTrue(firstStop.getText().toString().contains(playing.playlist));
        // The row selects the next sound immediately on Save, while the already-playing occurrence keeps its original song.
        Alarm edited=Timetable.load(context,playing.id);edited.playlist="次回の曲";
        assertTrue(Timetable.save(context,edited));flush();
        assertTrue(stop().getText().toString().contains(playing.playlist));
        assertTrue(stop().performClick());
        Intent command=Shadows.shadowOf(list).getNextStartedService();
        while(command!=null && !Timetable.STOP.equals(command.getAction()))
            command=Shadows.shadowOf(list).getNextStartedService();
        assertNotNull(command);assertEquals(playing.id,command.getStringExtra("id"));
        service.onStartCommand(command,0,3);flush();
        Alarm second=service.current;assertNotNull(second);assertNotEquals(playing.id,second.id);
        assertTrue(stop().getText().toString().contains(second.playlist));
        service.onStartCommand(command,0,4);flush();
        assertEquals(second.id,service.current.id);assertEquals(1,Timetable.load(context,playing.id).snoozeNumber);
    }
    @Test public void twoSameTimeSwitchesIdentifyOwnerAndWaitingAlarmAndDisableOnlyWaitingClock(){
        long due=stamp();Alarm a=alarm("first","朝の曲",due),b=alarm("second","休日の曲",due);
        fire(a);fire(b);
        Switch playing=alarmSwitch(a.playlist),waiting=alarmSwitch(b.playlist);
        assertNotNull("switches with equal times require distinguishable descriptions",playing);assertNotNull(waiting);
        assertTrue(playing.getContentDescription().toString().contains("鳴動中"));
        assertTrue(waiting.getContentDescription().toString().contains("順番待ち"));
        waiting.performClick();flush();
        assertEquals(a.id,service.current.id);assertFalse(Timetable.load(context,b.id).enabled);
        assertEquals(0,Timetable.load(context,b.id).ringing);assertTrue(Timetable.load(context,a.id).ringing>0);
    }
    @Test public void coldServiceRestoreAddsStopControlsWithoutReopeningList(){
        long now=stamp();Alarm a=alarm("first","朝の曲",now);
        fire(a);
        service.onDestroy();service=null;
        list.draw();assertNull(stop());
        service=Robolectric.buildService(RingService.class).create().get();
        service.onStartCommand(null,0,3);flush();
        assertEquals(a.id,service.current.id);
        assertNotNull("a restored occurrence must reappear on the already visible list",stop());
    }
    @Test public void cachedWidgetSwitchForFirstClockCannotDisableSecondClockAfterReassignment(){
        long due=stamp();Alarm a=alarm("first","朝の曲",due),b=alarm("second","休日の曲",due);
        fire(a);fire(b);
        AppWidgetManager manager=context.getSystemService(AppWidgetManager.class);
        int w=Shadows.shadowOf(manager).createWidget(AlarmWidget.class,R.layout.widget_empty);
        Timetable.prefs(context).edit().putString(AlarmWidget.key(w),a.id).commit();AlarmWidget.update(context,manager,w);
        assertTrue(Shadows.shadowOf(manager).getViewFor(w).findViewById(R.id.hiro_alarm_toggle).performClick());
        Intent cached=null;
        for(Intent i:Shadows.shadowOf(RuntimeEnvironment.getApplication()).getBroadcastIntents())if(AlarmWidget.TOGGLE.equals(i.getAction()))cached=i;
        assertNotNull(cached);assertEquals(a.id,cached.getStringExtra("id"));
        Timetable.prefs(context).edit().putString(AlarmWidget.key(w),b.id).commit();
        new AlarmWidget().onReceive(context,cached);
        assertTrue(Timetable.load(context,a.id).enabled);assertTrue(Timetable.load(context,b.id).enabled);
        assertEquals(a.id,service.current.id);
        assertTrue(Timetable.delete(context,a));flush();
        assertEquals(b.id,service.current.id);
        new AlarmWidget().onReceive(context,cached);
        assertNull(Timetable.load(context,a.id));assertTrue(Timetable.load(context,b.id).enabled);
        assertEquals(b.id,service.current.id);
    }
}

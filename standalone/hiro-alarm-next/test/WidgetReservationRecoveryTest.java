package app.hiro.clocknext;

import android.app.AlarmManager;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class WidgetReservationRecoveryTest {
    private Context context;
    private AlarmManager bookings;
    private AppWidgetManager widgets;

    @Before public void setup(){
        context=RuntimeEnvironment.getApplication();
        Timetable.prefs(context).edit().clear().commit();
        bookings=context.getSystemService(AlarmManager.class);
        widgets=context.getSystemService(AppWidgetManager.class);
    }
    private Alarm missing(String id,long ahead){
        Alarm alarm=new Alarm(id);
        var zone=java.time.ZoneId.systemDefault();
        var now=java.time.Instant.now();
        var time=now.plusMillis(ahead).atZone(zone);
        alarm.hour=time.getHour();alarm.minute=time.getMinute();alarm.days=127;alarm.playlist="朝";
        alarm.due=alarm.next(now,zone);
        Timetable.store(context,alarm);
        return alarm;
    }
    private long scheduled(String id){
        for(var delivery:Shadows.shadowOf(bookings).getScheduledAlarms()){
            Intent intent=Shadows.shadowOf(delivery.operation).getSavedIntent();
            if(Timetable.FIRE.equals(intent.getAction()) && id.equals(intent.getStringExtra("id")))return delivery.triggerAtTime;
        }
        return -1;
    }
    @Test public void firstWidgetUpdateRebooksVisibleEnabledAlarmsWithoutOpeningAnActivity(){
        Alarm first=missing("first",600000),second=missing("second",1200000);
        assertNull(bookings.getNextAlarmClock());
        int widget=Shadows.shadowOf(widgets).createWidget(AlarmWidget.class,R.layout.widget_empty);
        Timetable.prefs(context).edit().putString(AlarmWidget.key(widget),first.id).commit();
        new AlarmWidget().onUpdate(context,widgets,new int[]{widget});
        assertEquals(first.due,scheduled(first.id));assertEquals(second.due,scheduled(second.id));
        assertEquals("朝",Timetable.load(context,first.id).playlist);
    }
    @Test public void firstWidgetToggleRestoresUntouchedAlarmWhileTurningTheSelectedAlarmOff(){
        Alarm selected=missing("selected",600000),other=missing("other",1200000);
        int widget=76;
        Timetable.prefs(context).edit().putString(AlarmWidget.key(widget),selected.id).commit();
        Intent click=Timetable.identity(context,AlarmWidget.class,AlarmWidget.TOGGLE,selected.id,widget)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,widget).putExtra("enabled",false)
            .putExtra("revision",selected.switchRevision);
        new AlarmWidget().onReceive(context,click);
        assertFalse(Timetable.load(context,selected.id).enabled);assertEquals(-1,scheduled(selected.id));
        assertEquals(other.due,scheduled(other.id));
    }
    @Test public void tappingAStaleOnCardRepaintsTheActuallyDisabledAlarm(){
        Alarm alarm=missing("shown",600000);
        int widget=Shadows.shadowOf(widgets).createWidget(AlarmWidget.class,R.layout.widget_empty);
        Timetable.prefs(context).edit().putString(AlarmWidget.key(widget),alarm.id).commit();
        Reconcile.onOpen(context);
        AlarmWidget.update(context,widgets,widget);
        Intent stale=Timetable.identity(context,AlarmWidget.class,AlarmWidget.TOGGLE,alarm.id,widget)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,widget).putExtra("enabled",false)
            .putExtra("revision",alarm.switchRevision);
        // Persist the disable while the launcher is disconnected and still displaying the prior card.
        Timetable.cancel(context,alarm);
        alarm.enabled=false;alarm.due=0;alarm.switchRevision++;Timetable.store(context,alarm);
        assertTrue(widgetSwitch(widget).startsWith("アラーム オン"));
        new AlarmWidget().onReceive(context,stale);
        assertTrue("the stale switch remained on",widgetSwitch(widget).startsWith("アラーム オフ"));
        assertEquals(-1,scheduled(alarm.id));assertFalse(Timetable.load(context,alarm.id).enabled);
    }
    private String widgetSwitch(int widget){
        return Shadows.shadowOf(widgets).getViewFor(widget).findViewById(R.id.hiro_alarm_toggle)
            .getContentDescription().toString();
    }
}

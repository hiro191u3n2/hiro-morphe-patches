package app.hiro.clocknext;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.XmlResourceParser;
import android.view.View;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=37)
public class LockAlarmWidgetTest {
    private Context context;
    private AppWidgetManager manager;
    private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT);

    @Before public void setup() {
        context=RuntimeEnvironment.getApplication();
        manager=context.getSystemService(AppWidgetManager.class);
        Timetable.prefs(context).edit().clear().commit();
        context.createDeviceProtectedStorageContext().getSharedPreferences("countdown",Context.MODE_PRIVATE)
                .edit().clear().commit();
    }

    private int addTile() {
        return Shadows.shadowOf(manager).createWidget(LockAlarmWidget.class,R.layout.widget_lock_alarm_v49);
    }

    private View tile(int widget) {
        return Shadows.shadowOf(manager).getViewFor(widget);
    }

    private String text(int widget) {
        View face=tile(widget).findViewById(R.id.lock_alarm_face);
        String description=face.getContentDescription().toString();
        assertTrue(description.startsWith("アラーム、"));
        return description.substring("アラーム、".length());
    }

    private String time(long when) {
        return TIME.format(Instant.ofEpochMilli(when).atZone(ZoneId.systemDefault()));
    }

    private Alarm saveAlarm(String id,int offsetMinutes) {
        ZonedDateTime slot=Instant.ofEpochMilli(System.currentTimeMillis())
                .atZone(ZoneId.systemDefault()).plusMinutes(offsetMinutes);
        Alarm alarm=new Alarm(id);
        alarm.hour=slot.getHour();alarm.minute=slot.getMinute();alarm.enabled=true;
        assertTrue(Timetable.save(context,alarm));
        return Timetable.load(context,id);
    }

    private int intAttribute(XmlResourceParser xml,String name) {
        for(int i=0;i<xml.getAttributeCount();i++){
            if(name.equals(xml.getAttributeName(i)))return xml.getAttributeIntValue(i,-1);
        }
        fail("provider XML lacks "+name);return -1;
    }

    @Test public void packagedProviderHasSamsungOneCellLockAndAodMetadata() throws Exception {
        ComponentName component=new ComponentName(context,LockAlarmWidget.class);
        PackageManager packages=context.getPackageManager();
        ActivityInfo provider=packages.getReceiverInfo(component,PackageManager.GET_META_DATA);
        assertEquals("complication",provider.metaData.getString("widgetStyle"));
        Intent updates=new Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setPackage(context.getPackageName());
        assertTrue(packages.queryBroadcastReceivers(updates,0).stream()
                .anyMatch(receiver -> component.getClassName().equals(receiver.activityInfo.name)));
        try(XmlResourceParser xml=provider.loadXmlMetaData(packages,"android.appwidget.provider")){
            assertNotNull(xml);
            while(xml.next()!=XmlResourceParser.START_TAG){}
            assertEquals("appwidget-provider",xml.getName());
            assertEquals(2,intAttribute(xml,"targetHost"));
            assertEquals(1,intAttribute(xml,"widgetSize"));
            assertEquals(2,intAttribute(xml,"widgetStyle"));
            assertEquals(1,intAttribute(xml,"targetCellWidth"));
            assertEquals(1,intAttribute(xml,"targetCellHeight"));
            assertEquals(0,intAttribute(xml,"updatePeriodMillis"));
        }
    }

    @Test public void activeCountdownAloneLeavesTheTileOffAndTapOnlyOpensTheApp() {
        int widget=addTile();
        assertTrue(Countdown.read(context).start(context,60_000));
        assertEquals("OFF",text(widget));
        assertTrue(tile(widget).findViewById(R.id.lock_alarm_face).performClick());
        Intent opened=Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();
        assertNotNull(opened);
        assertEquals(new ComponentName(context,MainActivity.class),opened.getComponent());
        assertEquals(Countdown.RUNNING,Countdown.read(context).phase);
        assertTrue(Timetable.all(context).isEmpty());
    }

    @Test public void twoLockTilesRefreshOnSaveSwitchAndDeleteWithNoHomeWidgets() {
        int first=addTile(),second=addTile();
        assertEquals(0,manager.getAppWidgetIds(new ComponentName(context,AlarmWidget.class)).length);
        Alarm later=saveAlarm("late",42);
        Alarm early=saveAlarm("early",16);
        assertTrue(early.due<later.due);
        assertEquals(time(early.due),text(first));
        assertEquals(time(early.due),text(second));
        early.enabled=false;
        assertTrue(Timetable.save(context,early));
        assertEquals(time(later.due),text(first));
        assertEquals(time(later.due),text(second));
        assertTrue(Timetable.delete(context,later));
        assertEquals("OFF",text(first));
        assertEquals("OFF",text(second));
    }

    @Test public void ringingThenSnoozeUsesItsRealNextTimeAndKeepsItsReservation() {
        int widget=addTile();
        long now=System.currentTimeMillis();
        Alarm current=new Alarm("wakeup");
        current.hour=23;current.minute=15;
        current.due=now-(now%60000==0?1:0);
        Timetable.install(context,current);
        assertTrue(Timetable.fire(context,current.id,current.due,now));
        assertEquals("待機中",text(widget));
        RingService service=Robolectric.buildService(RingService.class).create().get();
        long beforeStop=System.currentTimeMillis();
        try {
            service.sync();
            assertEquals("鳴動中",text(widget));
            beforeStop=System.currentTimeMillis();
            service.finishAlarm(true);
        } finally {
            service.onDestroy();
        }
        Alarm snooze=Timetable.load(context,current.id);
        assertEquals(1,snooze.snoozeNumber);
        assertTrue(snooze.due>=beforeStop+Alarm.SNOOZE_INTERVAL);
        assertTrue(snooze.due<=System.currentTimeMillis()+Alarm.SNOOZE_INTERVAL);
        assertEquals(time(snooze.due),text(widget));
        saveAlarm("later",45);
        assertEquals(time(snooze.due),text(widget));
        assertEquals(snooze.due,Timetable.load(context,snooze.id).due);
    }
}

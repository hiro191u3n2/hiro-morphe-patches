package app.hiro.clocknext;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Chronometer;
import android.widget.LinearLayout;
import android.widget.RemoteViews;
import java.util.ArrayList;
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
public class WidgetInteractionTest {
    private Context c;
    private Alarm original,other,created;
    @Before public void setup(){
        c=RuntimeEnvironment.getApplication();
        Timetable.prefs(c).edit().clear().commit();
        original=alarm("old",6);other=alarm("other",7);created=alarm("created",8);
    }
    private Alarm alarm(String name,int hour){
        Alarm a=new Alarm(name);a.hour=hour;a.minute=15;a.enabled=false;Timetable.store(c,a);return a;
    }
    private void returnFromCreate(boolean rotate,boolean newerChoice,boolean deleteThatChoice){
        int w=45;
        Timetable.prefs(c).edit().putString(AlarmWidget.key(w),original.id).commit();
        AppWidgetProviderInfo info=new AppWidgetProviderInfo();
        info.provider=new ComponentName(c,AlarmWidget.class);info.initialLayout=R.layout.widget_empty;
        Shadows.shadowOf(c.getSystemService(AppWidgetManager.class)).addBoundWidget(w,info);
        Intent launch=new Intent(c,WidgetSetup.class).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,w);
        var host=Robolectric.buildActivity(WidgetSetup.class,launch).setup();
        WidgetSetup page=host.get();
        ArrayList<View> actions=new ArrayList<>();
        page.body.findViewsWithText(actions,"アラームを作成",View.FIND_VIEWS_WITH_TEXT);
        assertEquals(1,actions.size());assertTrue(actions.get(0).performClick());
        if(newerChoice){
            WidgetSetup second=Robolectric.buildActivity(WidgetSetup.class,launch).setup().get();
            second.select(other.id);
            assertEquals(Activity.RESULT_OK,Shadows.shadowOf(second).getResultCode());
        }
        if(deleteThatChoice)assertTrue(Timetable.delete(c,other));
        if(rotate){
            Bundle saved=new Bundle();host.pause().saveInstanceState(saved).stop().destroy();
            host=Robolectric.buildActivity(WidgetSetup.class,launch).create(saved).start().restoreInstanceState(saved).resume();
            page=host.get();
        }
        page.onActivityResult(1,Activity.RESULT_OK,new Intent().putExtra("id",created.id));
        assertEquals(newerChoice && !deleteThatChoice?other.id:created.id,Timetable.string(c,AlarmWidget.key(w),null));
        assertNotNull(Timetable.load(c,created.id));
        assertTrue(page.isFinishing());assertEquals(Activity.RESULT_OK,Shadows.shadowOf(page).getResultCode());
    }
    @Test public void newAlarmResultRespectsNewerWidgetSelection(){returnFromCreate(false,true,false);}
    @Test public void restoredPickerRespectsNewerWidgetSelection(){returnFromCreate(true,true,false);}
    @Test public void restoredPickerStillUsesNewAlarmIfBindingUnchanged(){returnFromCreate(true,false,false);}

    @Test public void newAlarmIsUsedIfTheInterveningChoiceHasBeenDeleted(){returnFromCreate(true,true,true);}

    @Test public void widgetEditControlAnnouncesTimeAndRemainingMinutes(){
        long now=System.currentTimeMillis();
        View host=AlarmCard.display(c,6,15,true,now+295000,null,null).apply(c,new LinearLayout(c));
        Chronometer label=host.findViewById(R.id.hiro_alarm_remaining);
        assertEquals("あと 5分",label.getText().toString());
        assertEquals("06:15、あと 5分、アラームを編集",host.getContentDescription());
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO,label.getImportantForAccessibility());
        AlarmCard.display(c,6,15,false,0,null,null).reapply(c,host);
        assertEquals("06:15、アラームを編集",host.getContentDescription());
    }
}

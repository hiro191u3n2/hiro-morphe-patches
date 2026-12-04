package app.hiro.clocknext;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import java.util.ArrayList;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.util.reflector.Direct;
import org.robolectric.util.reflector.ForType;
import static org.robolectric.util.reflector.Reflector.reflector;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class WidgetRegressionTest {
    private Context c;
    private AppWidgetManager manager;
    private AppWidgetProviderInfo provider;
    private Alarm first, second;

    @Before public void setup(){
        c=RuntimeEnvironment.getApplication();
        manager=c.getSystemService(AppWidgetManager.class);
        provider=new AppWidgetProviderInfo();
        provider.provider=new ComponentName(c,AlarmWidget.class);
        provider.initialLayout=R.layout.widget_empty;
        Timetable.prefs(c).edit().clear().commit();
        first=new Alarm("first");first.hour=6;first.minute=30;first.enabled=false;
        second=new Alarm("second");second.hour=8;second.minute=45;second.enabled=false;
        Timetable.store(c,first);Timetable.store(c,second);
    }
    private WidgetSetup picker(int widget){
        Shadows.shadowOf(manager).addBoundWidget(widget,provider);
        Intent launch=new Intent(c,WidgetSetup.class).setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,widget);
        WidgetSetup page=Robolectric.buildActivity(WidgetSetup.class,launch).setup().get();
        assertFalse(page.isFinishing());
        return page;
    }
    private void bind(int w,String id){Timetable.prefs(c).edit().putString(AlarmWidget.key(w),id).commit();}
    private String assigned(int w){return Timetable.string(c,AlarmWidget.key(w),null);}

    @Test public void launcherRestoreMovesBothAssociationsWhenWidgetIdsOverlap(){
        Shadows.shadowOf(manager).addBoundWidget(42,provider);
        Shadows.shadowOf(manager).addBoundWidget(43,provider);
        bind(41,first.id);bind(42,second.id);bind(99,first.id);
        new AlarmWidget().onRestored(c,new int[]{41,42},new int[]{42,43});
        assertNull(assigned(41));assertEquals(first.id,assigned(42));
        assertEquals(second.id,assigned(43));assertEquals(first.id,assigned(99));
        new AlarmWidget().onRestored(c,new int[]{41,42},new int[]{42,43});
        assertEquals(first.id,assigned(42));assertEquals(second.id,assigned(43));
        assertTrue(manager.getAppWidgetOptions(43).getBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED));
    }
    @Test @Config(shadows=RefusedBinding.class) public void failedRestoreCanRetrySwapEvenIfLauncherLosesCompletionFlags(){
        Shadows.shadowOf(manager).addBoundWidget(41,provider);
        Shadows.shadowOf(manager).addBoundWidget(42,provider);
        bind(41,first.id);bind(42,second.id);
        int[] oldIds={41,42}, newIds={42,41};
        AlarmWidget receiver=new AlarmWidget();
        RefusedBinding.failNext=true;
        try{receiver.onRestored(c,oldIds,newIds);assertFalse(RefusedBinding.failNext);}
        finally{RefusedBinding.failNext=false;}
        assertEquals(first.id,assigned(41));assertEquals(second.id,assigned(42));
        assertFalse(manager.getAppWidgetOptions(41).getBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED));
        receiver.onRestored(c,oldIds,newIds);
        assertEquals(second.id,assigned(41));assertEquals(first.id,assigned(42));
        android.os.Bundle unfinished=new android.os.Bundle();
        unfinished.putBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED,false);
        manager.updateAppWidgetOptions(41,unfinished);manager.updateAppWidgetOptions(42,unfinished);
        // Restore was committed, but the launcher did not retain the acknowledgement.
        bind(41,first.id);
        receiver.onRestored(c,oldIds,newIds);
        assertEquals(first.id,assigned(41));assertEquals(first.id,assigned(42));
        assertTrue(manager.getAppWidgetOptions(41).getBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED));
    }

    @Test public void staleWidgetCardCannotEditAnAlarmAfterReassignment(){
        int w=Shadows.shadowOf(manager).createWidget(AlarmWidget.class,R.layout.widget_empty);
        bind(w,first.id);AlarmWidget.update(c,manager,w);
        View card=Shadows.shadowOf(manager).getViewFor(w).findViewById(R.id.hiro_alarm_card);
        assertTrue(card.performClick());
        Intent launch=Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();assertNotNull(launch);
        assertFalse(Robolectric.buildActivity(Editor.class,launch).create().get().isFinishing());
        bind(w,second.id);
        assertTrue(Robolectric.buildActivity(Editor.class,launch).create().get().isFinishing());
        assertFalse(Robolectric.buildActivity(Editor.class,Shadows.shadowOf(Timetable.editor(c,first.id)).getSavedIntent()).create().get().isFinishing());
    }
    @Test public void pickerCannotSaveAfterWidgetRemoved(){
        WidgetSetup page=picker(41);
        // A launcher can delete the widget while the configuration screen is still open.
        provider.provider=new ComponentName(c,"no.longer.AlarmWidget");
        page.select(first.id);
        assertNull(assigned(41));assertTrue(page.isFinishing());
        assertEquals(Activity.RESULT_CANCELED,Shadows.shadowOf(page).getResultCode());
    }
    @Test public void deletedCandidateDisappearsAndAnotherAlarmCanStillBeSelected(){
        WidgetSetup page=picker(41);
        assertTrue(Timetable.delete(c,first));
        page.select(first.id);
        ArrayList<View> obsolete=new ArrayList<>();
        page.body.findViewsWithText(obsolete,"06:30",View.FIND_VIEWS_WITH_TEXT);
        assertTrue(obsolete.isEmpty());assertFalse(page.isFinishing());
        page.select(second.id);
        assertEquals(second.id,assigned(41));
        assertEquals(Activity.RESULT_OK,Shadows.shadowOf(page).getResultCode());
    }
    @ForType(className="android.app.SharedPreferencesImpl$EditorImpl")
    interface ActualEditor { @Direct boolean commit(); }
    @Implements(className="android.app.SharedPreferencesImpl$EditorImpl",isInAndroidSdk=false)
    public static class RefusedBinding {
        @RealObject Object real;
        static boolean failNext;
        @Implementation protected boolean commit(){
            boolean saved=reflector(ActualEditor.class,real).commit();
            if(!failNext)return saved;
            failNext=false;return false;
        }
    }
    @Test @Config(shadows=RefusedBinding.class) public void failedReconfigurationPreservesPreviousAlarmAndOffersRetry(){
        WidgetSetup page=picker(41);bind(41,first.id);
        RefusedBinding.failNext=true;
        try{page.select(second.id);assertFalse(RefusedBinding.failNext);}
        finally{RefusedBinding.failNext=false;}
        assertFalse(page.isFinishing());assertEquals(first.id,assigned(41));
        assertEquals(Activity.RESULT_CANCELED,Shadows.shadowOf(page).getResultCode());
        page.select(second.id);
        assertEquals(second.id,assigned(41));
        assertEquals(Activity.RESULT_OK,Shadows.shadowOf(page).getResultCode());
    }
}

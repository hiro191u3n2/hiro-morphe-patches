package app.hiro.volumeace;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;
import android.os.Bundle;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowAppWidgetManager;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=37,shadows=LegacyRestoreTest.Widgets.class)
public class LegacyRestoreTest {
    @Implements(AppWidgetManager.class)
    public static class Widgets extends ShadowAppWidgetManager {
        static final Map<String,int[]> ids = new HashMap<>();
        static final Map<Integer,Bundle> options = new HashMap<>();
        static int failingId;
        @Implementation protected Bundle getAppWidgetOptions(int id) {
            return options.get(id);
        }
        @Implementation protected void updateAppWidgetOptions(int id,Bundle additions) {
            if (id == failingId) throw new IllegalStateException("unbound during restore");
            Bundle result = options.computeIfAbsent(id,ignored -> new Bundle());
            result.putAll(additions);
        }
        @Implementation protected int[] getAppWidgetIds(ComponentName provider) {
            int[] placed = ids.get(provider.getClassName());
            return placed == null ? new int[0] : placed;
        }
    }
    private static final String PKG = "it.braincrash.volumeace.";
    private Context context;
    private SharedPreferences prefs;
    private int starts;
    @Before public void init() {
        Widgets.ids.clear();
        Widgets.options.clear();
        Widgets.failingId = -1;
        context = new ContextWrapper(RuntimeEnvironment.getApplication()) {
            @Override public ComponentName startForegroundService(Intent target) {
                starts++;
                return target.getComponent();
            }
        };
        prefs = context.getSharedPreferences(PKG+"Widgets",Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean("keep_widget_updated",false).commit();
    }
    private void save(int id,int layout,int action,int style) {
        prefs.edit().putInt("layout_"+id,layout).putInt("action_"+id,action).putInt("style_"+id,style).commit();
    }
    private void check(int id,int layout,int action,int style) {
        assertEquals("layout of "+id,layout,prefs.getInt("layout_"+id,-1));
        assertEquals("action of "+id,action,prefs.getInt("action_"+id,-1));
        assertEquals("style of "+id,style,prefs.getInt("style_"+id,-1));
    }
    private void restore(String receiver,int[] oldIds,int[] newIds) {
        Intent intent = new Intent(AppWidgetManager.ACTION_APPWIDGET_RESTORED).setClassName(context,PKG+receiver)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_OLD_IDS,oldIds)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS,newIds);
        WidgetRecovery.stockWidgetEvent(context,intent);
    }
    @Test public void allProvidersRestoreFullConfigurationAndOnlyFillUnsetNewFields() {
        int id = 10;
        for (String receiver : new String[]{"bWidget","mWidget","sWidget"}) {
            int fresh = id+20;
            Widgets.ids.put(PKG+receiver,new int[]{fresh});
            save(id,2,3,7);
            prefs.edit().putInt("action_"+fresh,9).putBoolean("untouched_"+id,true).commit();
            restore(receiver,new int[]{id},new int[]{fresh});
            check(fresh,2,9,7);
            check(id,-1,-1,-1);
            assertTrue(prefs.getBoolean("untouched_"+id,false));
            id++;
        }
    }
    @Test public void swapsAndChainsUseOriginalPerIdValuesAndReplayKeepsSubsequentEdits() {
        int[] oldIds = {21,22,23,24,26};
        int[] newIds = {22,21,24,25,26};
        Widgets.ids.put(PKG+"mWidget",newIds);
        for (int id : oldIds) save(id,id%2+1,100+id,200+id);
        restore("mWidget",oldIds,newIds);
        for (int n=0; n<oldIds.length; n++) check(newIds[n],oldIds[n]%2+1,100+oldIds[n],200+oldIds[n]);
        check(23,-1,-1,-1);
        save(22,2,89,90);
        restore("mWidget",oldIds,newIds);
        check(22,2,89,90);
        check(21,1,122,222);
        check(24,2,123,223);
        check(25,1,124,224);
    }
    @Test public void restoreRespectsAnUnrelatedLiveSourceAndARecycledDestination() {
        Widgets.ids.put(PKG+"sWidget",new int[]{41,43});
        Widgets.ids.put(PKG+"bWidget",new int[]{42});
        save(41,3,4,5);
        save(43,2,3,5);
        save(44,3,9,11);
        restore("bWidget",new int[]{41,44},new int[]{42,43});
        check(41,3,4,5);
        check(42,1,-1,-1);
        check(43,2,3,5);
        check(44,3,9,11);
    }
    private Intent deleted(String receiver,int id) throws Exception {
        Intent original = new Intent(AppWidgetManager.ACTION_APPWIDGET_DELETED).setClassName(context,PKG+receiver)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);
        Method hook = WidgetRecovery.class.getMethod("stockWidgetEvent",Context.class,Intent.class);
        Object forwarded = hook.invoke(null,context,original);
        assertEquals(id,original.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,-1));
        return forwarded == null ? original : (Intent)forwarded;
    }
    @Test public void deletionClearsOnlyRetiredIdAndProtectsLiveIdFromNativeCleanup() throws Exception {
        Widgets.ids.put(PKG+"sWidget",new int[]{51});
        save(51,1,3,4);
        save(52,3,3,1);
        prefs.edit().putString("else_52","keep").commit();
        Intent stale = deleted("mWidget",51);
        assertFalse("Old mWidget cannot delete the active sWidget settings",stale.hasExtra(AppWidgetManager.EXTRA_APPWIDGET_ID));
        check(51,1,3,4);
        deleted("bWidget",52);
        check(52,-1,-1,-1);
        assertEquals("keep",prefs.getString("else_52",""));
    }
    @Test public void combinedFrameworkActionCanStartOptedInMonitorFromColdProcess() {
        PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean("keep_widget_updated",true).commit();
        Widgets.ids.put(PKG+"sWidget",new int[]{31});
        WidgetRecovery.stockWidgetEvent(context,new Intent("android.appwidget.action.APPWIDGET_ENABLE_AND_UPDATE")
                .setClassName(context,PKG+"sWidget").putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS,new int[]{31}));
        assertEquals(1,starts);
    }
    @Test public void launcherReceivesCompletionOnlyForReadyIdsAndAHostFailureIsIsolated() {
        int[] fresh = {31,32,33,34};
        Widgets.ids.put(PKG+"sWidget",new int[]{31,32,33});
        Widgets.ids.put(PKG+"mWidget",new int[]{34});
        Widgets.failingId = 32;
        Bundle size = new Bundle();
        size.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,120);
        Widgets.options.put(31,size);
        save(11,6,1,4);
        restore("sWidget",new int[]{11,12,13,14},fresh);
        check(31,6,1,4);
        assertEquals(120,Widgets.options.get(31).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH));
        assertTrue(Widgets.options.get(31).getBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED));
        assertNull(Widgets.options.get(32));
        assertTrue(Widgets.options.get(33).getBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED));
        assertNull(Widgets.options.get(34));
        Widgets.failingId = -1;
        restore("sWidget",new int[]{11,12,13,14},fresh);
        assertTrue(Widgets.options.get(32).getBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED));
    }
    @Test public void allMissingWidgetPreferencesUseDrawableDefaultsAndAreSafeToReplay() {
        int base = 33;
        for (String receiver : new String[]{"bWidget","mWidget","sWidget"}) {
            int[] fresh = {base,base+1};
            int[] old = {base+10,base+11};
            Widgets.ids.put(PKG+receiver,fresh);
            restore(receiver,old,fresh);
            check(base,1,-1,-1);
            check(base+1,1,-1,-1);
            save(base,2,1,2);
            restore(receiver,old,fresh);
            check(base,2,1,2);
            base+=2;
        }
    }
}

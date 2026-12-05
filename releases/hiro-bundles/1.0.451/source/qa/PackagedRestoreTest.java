package app.hiro.volumeace.qa;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.preference.PreferenceManager;
import it.braincrash.volumeace.bWidget;
import it.braincrash.volumeace.mWidget;
import it.braincrash.volumeace.sWidget;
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

/** Dispatches the OS restore and delete intents to the native provider methods in the APK. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE, sdk=37, shadows=PackagedRestoreTest.Launcher.class)
public class PackagedRestoreTest {
    @Implements(AppWidgetManager.class)
    public static class Launcher extends ShadowAppWidgetManager {
        static final Map<Integer,Bundle> options = new HashMap<>();

        @Implementation protected Bundle getAppWidgetOptions(int id) {
            Bundle current = options.get(id);
            return current == null ? new Bundle() : new Bundle(current);
        }
        @Implementation protected void updateAppWidgetOptions(int id, Bundle changes) {
            Bundle current = getAppWidgetOptions(id);
            current.putAll(changes);
            options.put(id, current);
        }
    }

    private final Context context = RuntimeEnvironment.getApplication();
    private final SharedPreferences settings = context.getSharedPreferences(
            "it.braincrash.volumeace.Widgets", Context.MODE_PRIVATE);

    @Before public void useStoredWidgetOptOut() {
        Launcher.options.clear();
        PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putBoolean("keep_widget_updated", false).commit();
    }

    private void checkProvider(AppWidgetProvider receiver) {
        ComponentName component = new ComponentName(context, receiver.getClass());
        settings.edit().clear().putInt("layout_31", 2).putInt("action_31", 2)
                .putInt("style_31", 1).putInt("style_99", 4).commit();
        receiver.onReceive(context, new Intent(AppWidgetManager.ACTION_APPWIDGET_RESTORED)
                .setComponent(component)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_OLD_IDS, new int[]{31})
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, new int[]{71}));
        assertEquals(2, settings.getInt("layout_71", -1));
        assertEquals(2, settings.getInt("action_71", -1));
        assertEquals(1, settings.getInt("style_71", -1));
        Bundle options = AppWidgetManager.getInstance(context).getAppWidgetOptions(71);
        assertTrue("launcher can remove its restore placeholder",
                options.getBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED));

        receiver.onReceive(context, new Intent(AppWidgetManager.ACTION_APPWIDGET_DELETED)
                .setComponent(component)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 71));
        assertFalse(settings.contains("layout_71"));
        assertFalse(settings.contains("action_71"));
        assertFalse(settings.contains("style_71"));
        assertEquals(4, settings.getInt("style_99", -1));
    }

    private void restoreWithoutSavedLayout(AppWidgetProvider provider) {
        settings.edit().clear().commit();
        provider.onReceive(context, new Intent(AppWidgetManager.ACTION_APPWIDGET_RESTORED)
                .setComponent(new ComponentName(context, provider.getClass()))
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_OLD_IDS, new int[]{32})
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, new int[]{72}));
        // The native layouts for all three widgets render only positive configuration choices.
        assertEquals(provider.getClass().getSimpleName(), 1, settings.getInt("layout_72", -1));
    }

    @Test public void bigWidgetWithMissingSettingsGetsAUsableLayout() {
        restoreWithoutSavedLayout(new bWidget());
    }
    @Test public void mediumWidgetWithMissingSettingsGetsAUsableLayout() {
        restoreWithoutSavedLayout(new mWidget());
    }
    @Test public void smallWidgetWithMissingSettingsGetsAUsableLayout() {
        restoreWithoutSavedLayout(new sWidget());
    }

    @Test public void bigWidgetReceivesLauncherRestoreAndDelete() {
        checkProvider(new bWidget());
    }
    @Test public void mediumWidgetReceivesLauncherRestoreAndDelete() {
        checkProvider(new mWidget());
    }
    @Test public void smallWidgetReceivesLauncherRestoreAndDelete() {
        checkProvider(new sWidget());
    }
}

package app.hiro.mxplay;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceManager;
import android.preference.PreferenceScreen;
import org.junit.Test;
import org.junit.Before;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowBuild;
import static org.junit.Assert.*;

@SuppressWarnings("deprecation")
@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE, sdk={36, 37})
@LooperMode(LooperMode.Mode.PAUSED)
public class RgbAndroidTest {
    static final String KEY="color_format", LOW="rgb565", HIGH="rgbx8888";
    private PreferenceActivity activity;
    public static class Settings extends PreferenceActivity {}
    private PreferenceScreen screen;
    private SharedPreferences prefs;
    // The MX list-specific setter and field semantics are modeled here. Android dispatch,
    // key checks, preference writes, reads and the patch's runtime are exercised directly.
    private static final class ListModel extends Preference {
        String selected;
        boolean initialized;
        ListModel(Context c) { super(c); }
        @Override protected void onSetInitialValue(boolean restore, Object def) {
            if (!restore) {
                String initial=QualityRgb.initial(this,(String)def);
                if (initial != null) {
                    selected=initial;
                    initialized=false;
                    return;
                }
            }
            choose(restore ? getPersistedString(selected) : (String)def);
        }
        void choose(String value) {
            if (!value.equals(selected) || !initialized) {
                selected=value;
                initialized=true;
                persistString(value);
            }
        }
    }
    @Before public void init() {
        ShadowBuild.setModel("SM-S948Q");
        activity=Robolectric.buildActivity(Settings.class).create().get();
        PreferenceManager manager=activity.getPreferenceManager();
        screen=manager.createPreferenceScreen(activity);
        activity.setPreferenceScreen(screen);
        prefs=manager.getSharedPreferences();
        prefs.edit().clear().commit();
    }
    private ListModel open(String key, String def) {
        ListModel row=new ListModel(activity);
        row.setKey(key);
        row.setDefaultValue(def);
        assertTrue(screen.addPreference(row));
        return row;
    }
    @Test public void unsetIsReversible() {
        assertEquals(HIGH,QualityRgb.read(prefs,KEY,LOW));
        ListModel row=open(KEY,LOW);
        assertEquals(HIGH,row.selected);
        assertFalse(prefs.contains(KEY));
        assertEquals(LOW,prefs.getString(KEY,LOW));
        row.choose(HIGH);
        assertEquals(HIGH,prefs.getString(KEY,null));
    }
    @Test public void explicitChoiceAfterSettings() {
        ListModel row=open(KEY,LOW);
        for(String choice:new String[]{LOW,"yv12",HIGH,LOW}) {
            row.choose(choice);
            assertEquals(choice,prefs.getString(KEY,null));
            assertEquals(choice,QualityRgb.read(prefs,KEY,LOW));
        }
    }
    @Test public void previouslySaved() {
        for(String choice:new String[]{LOW,HIGH,"yv12","other"}) {
            prefs.edit().putString(KEY,choice).commit();
            ListModel row=open(KEY,LOW);
            assertEquals(choice,row.selected);
            assertEquals(choice,QualityRgb.read(prefs,KEY,LOW));
            assertEquals(choice,prefs.getString(KEY,null));
            screen.removePreference(row);
        }
    }
    @Test public void otherSettings() {
        assertEquals(LOW,QualityRgb.read(prefs,"other",LOW));
        assertEquals(LOW,open("other",LOW).selected);
        assertEquals("yv12",QualityRgb.read(prefs,KEY,"yv12"));
        assertEquals("yv12",open(KEY,"yv12").selected);
    }
    @Test public void otherDevice() {
        ShadowBuild.setModel("SM-S938Q");
        assertEquals(LOW,QualityRgb.read(prefs,KEY,LOW));
        assertEquals(LOW,open(KEY,LOW).selected);
        assertEquals(LOW,prefs.getString(KEY,null));
    }
}

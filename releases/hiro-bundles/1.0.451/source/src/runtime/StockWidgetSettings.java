package app.hiro.volumeace;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** The original widget configuration activities store three integers per launcher ID. */
final class StockWidgetSettings {
    private static final String FILE = "it.braincrash.volumeace.Widgets";
    private static final String[] FIELDS = {"layout_", "action_", "style_"};
    private static final String RESTORED_FROM = "hiro_restored_from_";
    private static final String BIG = "it.braincrash.volumeace.bWidget";
    private static final String[] PROVIDERS = {BIG, "it.braincrash.volumeace.mWidget", "it.braincrash.volumeace.sWidget"};

    private static boolean validLayout(String provider, Object value) {
        if (!(value instanceof Integer)) return false;
        int layout = (Integer) value;
        int count = BIG.equals(provider) ? 3 : PROVIDERS[1].equals(provider) ? 2 : PROVIDERS[2].equals(provider) ? 6 : 0;
        return layout >= 1 && layout <= count;
    }

    private static Map<Integer, String> currentWidgets(Context context) {
        Map<Integer, String> current = new HashMap<>();
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            for (String cls : PROVIDERS) {
                for (int id : manager.getAppWidgetIds(new ComponentName(context, cls))) current.put(id, cls);
            }
            return current;
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    private static Set<Integer> uniqueIds(int[] ids) {
        Set<Integer> unique = new HashSet<>();
        for (int id : ids) if (id <= 0 || !unique.add(id)) return null;
        return unique;
    }

    static void restore(Context context, Intent event) {
        int[] oldIds = event.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_OLD_IDS);
        int[] newIds = event.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS);
        if (oldIds == null || newIds == null || oldIds.length == 0 || oldIds.length != newIds.length) return;
        Set<Integer> sources = uniqueIds(oldIds);
        Set<Integer> destinations = uniqueIds(newIds);
        if (sources == null || destinations == null) return;

        Map<Integer, String> live = currentWidgets(context);
        String receiver = event.getComponent() == null ? null : event.getComponent().getClassName();
        SharedPreferences prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        Map<String, ?> saved = prefs.getAll();
        SharedPreferences.Editor updates = prefs.edit();
        Set<Integer> ready = new HashSet<>();
        for (int n = 0; n < oldIds.length; n++) {
            int oldId = oldIds[n];
            int newId = newIds[n];
            String owner = live == null ? null : live.get(newId);
            if (owner != null && receiver != null && !receiver.equals(owner)) continue;
            String provider = owner == null ? receiver : owner;
            if (Integer.valueOf(oldId).equals(saved.get(RESTORED_FROM + newId))) {
                if (validLayout(provider, saved.get("layout_" + newId))) ready.add(newId);
                continue;
            }
            boolean reusedSource = live != null && live.containsKey(oldId) && !destinations.contains(oldId);
            for (String field : FIELDS) {
                String key = field + newId;
                // A source which is also a destination is read from the original snapshot.
                boolean keep = saved.containsKey(key) && (!sources.contains(newId) || oldId == newId);
                Object value = keep ? saved.get(key) : reusedSource ? null : saved.get(field + oldId);
                if ("layout_".equals(field) && validLayout(provider, 1)) {
                    // All three stock renderers skip an ID without a valid numeric layout.
                    if (!validLayout(provider, value)) value = 1;
                    ready.add(newId);
                }
                if (value instanceof Integer) {
                    updates.putInt(key, (Integer) value);
                } else if (saved.containsKey(key)) {
                    updates.remove(key);
                }
            }
            updates.putInt(RESTORED_FROM + newId, oldId);
            if (live != null && !live.containsKey(oldId) && !destinations.contains(oldId)) clear(updates, oldId);
        }
        updates.apply();
        if (Build.VERSION.SDK_INT >= 30) {
            for (int id : ready) {
                try {
                    AppWidgetManager manager = AppWidgetManager.getInstance(context);
                    Bundle options = manager.getAppWidgetOptions(id);
                    if (options != null && options.getBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED)) continue;
                    Bundle completed = new Bundle();
                    completed.putBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED, true);
                    manager.updateAppWidgetOptions(id, completed);
                } catch (RuntimeException unavailable) {
                    Log.w("VolumeAce", "Launcher restore confirmation unavailable for widget " + id, unavailable);
                }
            }
        }
    }

    private static void clear(SharedPreferences.Editor updates, int id) {
        for (String field : FIELDS) updates.remove(field + id);
        updates.remove(RESTORED_FROM + id);
    }

    static Intent deleted(Context context, Intent event) {
        int id = event.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        if (id <= 0) return event;
        Map<Integer, String> live = currentWidgets(context);
        if (live != null && !live.containsKey(id)) {
            SharedPreferences.Editor updates = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit();
            clear(updates, id);
            updates.apply();
        }
        // mWidget and sWidget otherwise delete from this shared file even when the ID was recycled.
        Intent handled = new Intent(event);
        handled.removeExtra(AppWidgetManager.EXTRA_APPWIDGET_ID);
        return handled;
    }
}

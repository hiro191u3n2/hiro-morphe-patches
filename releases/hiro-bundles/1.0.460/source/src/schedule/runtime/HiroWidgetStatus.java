import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.Menu;
import android.view.MenuItem;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Last local milestones for each installed live widget. No polling or external logging. */
public final class HiroWidgetStatus {
    private static final String LIVE = "jp.co.yahoo.android.weather.feature.widget.LiveWidgetReceiver";
    private static final int ITEM = 0x6a570001;
    private static final String DUE = ".due", START = ".start", REPLY = ".reply", SAMPLE = ".sample", STATE = ".state", SENT = ".sent";

    private static SharedPreferences store(Context ctx) {
        return ctx.createDeviceProtectedStorageContext().getSharedPreferences("hiro_live_widget_status", Context.MODE_PRIVATE);
    }

    private static void mark(Context ctx, int[] ids, String event) {
        if (ids == null || ids.length == 0) return;
        SharedPreferences.Editor edit = store(ctx).edit();
        long now = System.currentTimeMillis();
        for (int id : ids) if (id > 0) edit.putLong(id + event, now);
        edit.apply();
    }

    private static void record(Runnable write) {
        try { write.run(); }
        catch (RuntimeException unavailable) {
            android.util.Log.w("HiroLiveWeather", "Widget status unavailable", unavailable);
        }
    }

    static void due(Context ctx, int[] ids) { record(() -> mark(ctx, ids, DUE)); }
    static void started(Context ctx, int[] ids) {
        record(() -> { if (HiroLiveSchedule.interactive(ctx)) mark(ctx, ids, START); });
    }

    static void observed(Context ctx, int id, long stamp, String state) {
        if (id <= 0) return;
        record(() -> store(ctx).edit().putLong(id + REPLY, System.currentTimeMillis()).putLong(id + SAMPLE, stamp)
                .putString(id + STATE, state).apply());
    }

    static void sent(Context ctx, int id) {
        if (id > 0) record(() -> store(ctx).edit().putLong(id + SENT, System.currentTimeMillis()).apply());
    }

    static void retain(Context ctx, int[] sortedIds) {
        record(() -> prune(ctx, sortedIds));
    }

    private static void prune(Context ctx, int[] sortedIds) {
        SharedPreferences p = store(ctx);
        if (sortedIds.length == 0) { p.edit().clear().apply(); return; }
        SharedPreferences.Editor edit = p.edit();
        for (String key : p.getAll().keySet()) {
            int dot = key.indexOf('.');
            if (dot <= 0) continue;
            try {
                if (Arrays.binarySearch(sortedIds, Integer.parseInt(key.substring(0, dot))) < 0) edit.remove(key);
            } catch (NumberFormatException ignored) { edit.remove(key); }
        }
        edit.apply();
    }

    static String format(long stamp) {
        if (stamp <= 0) return "記録なし";
        SimpleDateFormat f = new SimpleDateFormat("M/d H:mm:ss", Locale.JAPAN);
        f.setTimeZone(TimeZone.getTimeZone("Asia/Tokyo"));
        return f.format(new Date(stamp));
    }

    static String report(Context ctx, int id) {
        try { return readReport(ctx, id); }
        catch (RuntimeException unavailable) { return "このウィジェットの更新記録を読み取れませんでした。"; }
    }

    private static String readReport(Context ctx, int id) {
        SharedPreferences p = store(ctx);
        return "このウィジェットの直近の記録（日本時間）\n\n定期更新の要求　" + format(p.getLong(id + DUE, 0))
                + "\n更新処理の開始　" + format(p.getLong(id + START, 0))
                + "\n観測データの応答　" + format(p.getLong(id + REPLY, 0))
                + "\n応答の内容　" + p.getString(id + STATE, "記録なし")
                + "\n応答内の観測時刻　" + format(p.getLong(id + SAMPLE, 0))
                + "\nホームへの表示送信　" + format(p.getLong(id + SENT, 0));
    }

    public static boolean menu(Activity activity, Menu menu, boolean originalResult) {
        int id = activity.getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID || menu == null) return originalResult;
        AppWidgetProviderInfo info;
        try { info = AppWidgetManager.getInstance(activity).getAppWidgetInfo(id); }
        catch (RuntimeException unavailable) { return originalResult; }
        if (info == null || info.provider == null || !activity.getPackageName().equals(info.provider.getPackageName())
                || !LIVE.equals(info.provider.getClassName())) return originalResult;
        if (menu.findItem(ITEM) == null) {
            MenuItem item = menu.add(Menu.NONE, ITEM, Menu.NONE, "更新状況");
            item.setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
            item.setOnMenuItemClickListener(clicked -> {
                String details = report(activity, id);
                new AlertDialog.Builder(activity).setTitle("ウィジェットの更新状況").setMessage(details)
                        .setPositiveButton("閉じる", null)
                        .setNeutralButton("コピー", (dialog, which) -> {
                            ClipboardManager cb = activity.getSystemService(ClipboardManager.class);
                            if (cb != null) cb.setPrimaryClip(ClipData.newPlainText("ウィジェットの更新状況", details));
                        }).show();
                return true;
            });
        }
        return true;
    }
}

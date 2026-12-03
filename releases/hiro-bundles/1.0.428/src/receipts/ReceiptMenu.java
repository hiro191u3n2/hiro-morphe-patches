package app.zipper.knot;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import java.io.File;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;

public final class ReceiptMenu {
    private static final ScheduledExecutorService io = Executors.newSingleThreadScheduledExecutor();
    private static final ThreadLocal<String> title = new ThreadLocal<>();

    public static void clear() { title.remove(); }

    // Called only after Knot accepts an outgoing non-OpenChat message.
    public static void select(String room, String message) {
        clear();
        if (room == null || !room.startsWith("u") || message == null) return;
        String time = null;
        try {
            synchronized (SettingsStore.class) {
                JSONObject node = ReceiptRetention.read();
                for (String key : new String[]{"c", room, "m", message, "r", room}) {
                    node = node.optJSONObject(key);
                    if (node == null) break;
                }
                if (node != null) time = node.optString("t");
            }
        } catch (RuntimeException e) {
            Knot.log("Knot: read timestamp unavailable", e);
        }
        // Keep the menu tile compact. Tapping it opens the full date and seconds.
        title.set(time != null && time.length() == 19 ? "既読 " + time.substring(11, 16) : "記録なし");
    }

    public static String label() {
        String value = title.get();
        return value == null ? "既読時刻を確認" : value;
    }
    // Retire the previous version's self-read cache using its existing 120-hour lifetime.
    // Never open or create this file on a fresh install.
    private static void expireOldCache(Context context, long now) {
        File old = new File(context.getNoBackupFilesDir(), "knot_local_receipts_v1.db");
        if (!old.isFile()) return;
        boolean empty;
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(old.getPath(), null, SQLiteDatabase.OPEN_READWRITE)) {
            db.delete("receipts", "observed <= ?", new String[]{Long.toString(now - ReceiptRetention.WINDOW)});
            empty = android.database.DatabaseUtils.queryNumEntries(db, "receipts") == 0;
        }
        if (empty) SQLiteDatabase.deleteDatabase(old);
    }
    private static void guarded(Runnable action) {
        try { action.run(); } catch (RuntimeException e) { Knot.log("Knot: read timestamp storage unavailable",e); }
    }

    public static void install(LoadParam host) {
        if (!host.packageName.equals(host.processName)) return;
        // Accessing the history also expires it immediately. Background housekeeping keeps a
        // quiet or disabled room from retaining records while the app is running.
        io.scheduleWithFixedDelay(() -> guarded(() -> {
            Context context=SettingsStore.getContext();
            if (context==null) return;
            android.content.SharedPreferences housekeeping=context.getSharedPreferences("knot_receipt_cleanup",0);
            long now=System.currentTimeMillis(), last=housekeeping.getLong("last",0L);
            if (now>=last && now-last<12L*60*60*1000) return;
            ReceiptRetention.read();
            housekeeping.edit().putLong("last",now).apply();
            expireOldCache(context, now);
        }), 20, 12*60*60, TimeUnit.SECONDS);
    }
}

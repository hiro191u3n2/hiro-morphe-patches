package app.zipper.knot;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import app.zipper.knot.utils.ModuleResources;
import java.util.List;
import java.util.Locale;

public final class CallRingOption {
    static final String KEY = "hiro_ring_while_in_line_call";
    static final String JOURNAL = "restore_incoming_for";
    private static final int LABEL = -41501;
    public static void register(List<KnotConfig.Item> items) {
        items.add(new KnotConfig.Item(KEY, LABEL, LABEL - 1, false, KnotConfig.Category.NOTIFICATION, R.string.sec_call));
    }
    public static String customText(int id) {
        if (id != LABEL && id != LABEL - 1) return null;
        String language = ModuleResources.language();
        if (language == null || language.isEmpty()) language = Locale.getDefault().getLanguage();
        if (language.startsWith("ja")) return id == LABEL ? "通話中の別着信を通常の呼び出しにする" :
                "1対1のLINE通話中だけ着信許可をオフにし、終了後に元に戻します。呼出時間はLINE標準です。変更後はLINEを再起動してください。";
        if (language.startsWith("zh")) return id == LABEL ? "通話中讓其他來電保持響鈴" :
                "在一對一 LINE 通話接通期間暫時關閉來電許可，結束後還原。響鈴時間依 LINE 預設。變更後請重新啟動 LINE。";
        return id == LABEL ? "Let other callers ring during a LINE call" :
                "Temporarily turn off incoming calls during a connected one-to-one call, then restore the original setting. LINE controls the ring duration. Restart LINE after changes.";
    }
    public static void install(LoadParam host) {
        if (!host.packageName.equals(host.processName)) return;
        Context ctx = SettingsStore.getContext();
        SharedPreferences prefs = ctx.getSharedPreferences("hiro_line_call_restore", Context.MODE_PRIVATE);
        boolean enabled = Main.options.find(KEY).enabled;
        if (!enabled && !prefs.contains(JOURNAL)) return;
        CallBindings binding = CallBindings.forVersion(LineVersion.getVersionName(ctx));
        if (binding == null) { Knot.log("Knot: Unsupported LINE version for incoming call control"); return; }
        new Handler(Looper.getMainLooper()).post(() -> {
            try { new CallRingMonitor(host.classLoader, binding, prefs).start(enabled); }
            catch (ReflectiveOperationException | RuntimeException | LinkageError e) { Knot.log("Knot: Could not start incoming call control", e); }
        });
    }
}

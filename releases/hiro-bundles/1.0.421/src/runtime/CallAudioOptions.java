package app.zipper.knot;

import app.zipper.knot.utils.ModuleResources;
import java.util.List;
import java.util.Locale;

public final class CallAudioOptions {
    private static final String KEY = "hiro_private_call_audio";

    public static void register(List<KnotConfig.Item> items) {
        items.add(new KnotConfig.Item(KEY, -42101, -42102, true, KnotConfig.Category.NOTIFICATION, R.string.sec_call));
    }

    public static String customText(int id) {
        if (id != -42101 && id != -42102) return null;
        String lang = ModuleResources.language();
        if (lang == null || lang.isEmpty()) lang = Locale.getDefault().getLanguage();
        if (lang.startsWith("ja")) return id == -42101 ? "通話の音量・音質調整" : "1対1の音声通話画面に「音量・音質」を表示します。変更後はLINEを再起動してください。";
        if (lang.startsWith("zh")) return id == -42101 ? "通話音量與音質" : "在一對一語音通話中顯示音量與音質設定。變更後請重新啟動 LINE。";
        return id == -42101 ? "Call volume and voice quality" : "Show audio controls in one-to-one voice calls. Restart LINE after changing this setting.";
    }

    public static void install(LoadParam host) {
        if (!"jp.naver.line.android".equals(host.packageName) || !host.packageName.equals(host.processName)) return;
        KnotConfig.Item item = Main.options.find(KEY);
        if (item == null || !item.enabled) return;
        try {
            android.content.Context context = SettingsStore.getContext();
            CallAudioBridge.install(context, host.classLoader, LineVersion.getVersionName(context));
        } catch (Exception | LinkageError e) { Knot.log("Knot: call audio bindings unavailable", e); }
    }
}

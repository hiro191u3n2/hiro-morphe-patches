package app.zipper.knot;

import android.app.Instrumentation;
import android.content.Intent;
import android.view.View;
import app.zipper.knot.utils.ModuleResources;
import java.lang.reflect.Method;
import java.util.List;

public final class CallShortcut {
    static final String KEY = "hiro_call_end_shortcut";
    static final String CREATOR = "com.linecorp.line.shortcut.view.CreateShortcutActivity";
    static final String ALIAS = "jp.naver.line.android.app.CreateShortcuts";
    static final String RUNNER = "androidx.core.google.shortcuts.TrampolineActivity";
    static final String RUN = "androidx.core.content.pm.SHORTCUT_LISTENER";
    static final String STOCK = "app.zipper.knot.extra.STOCK_SHORTCUT";
    private static final int LABEL = -43081;
    private static final String PIN = "hiro_pin_call_end_shortcut";
    private static boolean installed;

    public static void register(List<KnotConfig.Item> items) {
        items.add(new KnotConfig.Item(KEY, LABEL, LABEL - 1, true, KnotConfig.Category.NOTIFICATION, R.string.sec_call));
        items.add(new KnotConfig.Item(PIN, LABEL - 2, LABEL - 3, false, KnotConfig.Category.NOTIFICATION, R.string.sec_call));
    }

    public static View.OnClickListener pinAction(KnotConfig.Item item) {
        return PIN.equals(item.key) ? view -> ShortcutRegistration.requestPin(view.getContext()) : null;
    }

    public static void optionChanged(String key) {
        if (KEY.equals(key)) ShortcutRegistration.schedule();
    }

    static String label() {
        return customText(LABEL);
    }

    public static String customText(int id) {
        if (id > LABEL || id < LABEL - 3) return null;
        String lang = ModuleResources.language();
        String[] labels;
        if (lang != null && lang.startsWith("en")) labels = new String[]{"End LINE call", "Show this action in the launcher's shortcut list.", "Add call shortcut to Home screen", "Pin it for gesture apps that list home screen shortcuts."};
        else if (lang != null && lang.startsWith("zh")) labels = new String[]{"結束 LINE 通話", "在啟動器的捷徑清單中顯示此動作。", "將結束通話捷徑加到主畫面", "供使用主畫面捷徑的手勢應用程式選取。"};
        else labels = new String[]{"LINE通話を終了", "通話終了をLINEのショートカット一覧に表示します。", "通話終了ショートカットをホーム画面に追加", "Galaxyの一覧に表示されない場合は、ここからホーム画面に追加してください。"};
        return labels[LABEL - id];
    }

    static boolean enabled() {
        KnotConfig.Item item = Main.options.find(KEY);
        return item != null && item.enabled;
    }

    public static synchronized void install(LoadParam host) {
        if (installed || !host.packageName.equals(host.processName)
                || !"26.19.2".equals(LineVersion.getVersionName(SettingsStore.getContext()))) return;
        ShortcutRegistration.start();
        try {
            // Android resolves the exported shortcut alias to its target before creating the Activity.
            host.classLoader.loadClass(CREATOR);
            host.classLoader.loadClass(RUNNER);
            Method factory = Instrumentation.class.getDeclaredMethod("newActivity", ClassLoader.class, String.class, Intent.class);
            Knot.module.hook(factory).intercept(chain -> {
                String component = (String) chain.getArg(1);
                if (!CREATOR.equals(component) && !ALIAS.equals(component) && !RUNNER.equals(component)) return chain.proceed();
                Intent intent = (Intent) chain.getArg(2);
                if (intent == null) return chain.proceed();
                String action = intent.getAction();
                if (RUNNER.equals(component)) {
                    if (RUN.equals(action) && intent.hasExtra(CallShortcutActivity.TOKEN)) return new CallShortcutActivity();
                    return chain.proceed();
                }
                if (Intent.ACTION_CREATE_SHORTCUT.equals(action) && enabled() && !intent.getBooleanExtra(STOCK, false))
                    return new CallShortcutActivity();
                return chain.proceed();
            });
            installed = true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Knot.log("Knot: call shortcut registration failed", e);
        }
    }
}

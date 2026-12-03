package app.zipper.knot;

import android.app.Instrumentation;
import android.content.Intent;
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
    private static boolean installed;

    public static void register(List<KnotConfig.Item> items) {
        items.add(new KnotConfig.Item(KEY, LABEL, LABEL - 1, true, KnotConfig.Category.NOTIFICATION, R.string.sec_call));
    }

    static String label() {
        return customText(LABEL);
    }

    public static String customText(int id) {
        if (id != LABEL && id != LABEL - 1) return null;
        String lang = ModuleResources.language();
        if (lang != null && lang.startsWith("en")) return id == LABEL ? "End LINE call" : "Assign the LINE shortcut to a gesture in One Hand Operation+.";
        if (lang != null && lang.startsWith("zh")) return id == LABEL ? "結束 LINE 通話" : "在 One Hand Operation+ 將 LINE 捷徑指派給手勢。";
        return id == LABEL ? "LINE通話を終了" : "One Hand Operation+ の「ホーム画面のショートカット」からLINEを選び、ジェスチャーに割り当てます。";
    }

    static boolean enabled() {
        KnotConfig.Item item = Main.options.find(KEY);
        return item != null && item.enabled;
    }

    public static synchronized void install(LoadParam host) {
        if (installed || !host.packageName.equals(host.processName)
                || !"26.19.2".equals(LineVersion.getVersionName(SettingsStore.getContext()))) return;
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

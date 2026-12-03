package app.zipper.knot;

import app.zipper.knot.utils.ModuleResources;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;

public final class LabsVisibility {
    private static final String KEY = "hiro_show_hidden_line_labs";
    private static final int SECTION = -49510, LABEL = -49511, HINT = -49512;

    public static void register(List<KnotConfig.Item> items) {
        items.add(new KnotConfig.Item(KEY, LABEL, HINT, false, KnotConfig.Category.DISPLAY, SECTION));
    }

    public static String customText(int id) {
        if (id != SECTION && id != LABEL && id != HINT) return null;
        String language = ModuleResources.language();
        if (language == null || language.isEmpty()) language = Locale.getDefault().getLanguage();
        if (language.startsWith("ja")) {
            if (id == SECTION) return "LINEラボ";
            if (id == LABEL) return "非表示のラボ項目を表示";
            return "LINEラボに登録されている項目を表示します。利用対象外の項目は閲覧のみです。変更後はLINEを再起動してください。";
        }
        if (language.startsWith("zh")) {
            if (id == SECTION) return "LINE Labs";
            if (id == LABEL) return "顯示隱藏的 LINE Labs 項目";
            return "列出 LINE Labs 內建的項目。尚未提供的項目僅供瀏覽。變更後請重新啟動 LINE。";
        }
        if (id == SECTION) return "LINE Labs";
        if (id == LABEL) return "Show hidden Labs entries";
        return "List the entries built into LINE Labs. Unavailable entries are view-only. Restart LINE after changing this setting.";
    }

    public static void install(LoadParam host) {
        if (!host.packageName.equals(host.processName)) return;
        KnotConfig.Item option = Main.options.find(KEY);
        if (option == null || !option.enabled) return;
        try {
            if ("26.19.2".equals(LineVersion.getVersionName(SettingsStore.getContext()))) {
                hookRows(Knot.module, host.classLoader);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            Knot.log("Knot: LINE Labs row bindings unavailable", error);
        }
    }

    static void hookRows(XposedInterface module, ClassLoader loader) throws ReflectiveOperationException {
        Class<?> showRow = loader.loadClass("on5.o");
        Class<?> showSwitch = loader.loadClass("on5.p");
        Method row = showRow.getDeclaredMethod("invoke", Object.class, Object.class);
        Method toggle = showSwitch.getDeclaredMethod("invoke", Object.class);
        Method boundRow = showSwitch.getMethod("getBoundReceiver");
        Field eligible = loader.loadClass("kb8.k").getDeclaredField("m");
        eligible.setAccessible(true);
        Method check = eligible.getType().getMethod("invoke", Object.class);

        // The row renderer and its switch are separate adapters. The original predicate
        // is also used by the view model and sync code and must keep its original value.
        var switchHook = module.hook(toggle).intercept(chain -> {
            Object original = chain.proceed();
            if (!Boolean.TRUE.equals(original)) return original;
            Object model = boundRow.invoke(chain.getThisObject());
            Object predicate = eligible.get(model);
            return Boolean.TRUE.equals(check.invoke(predicate, chain.getArg(0)));
        });
        try {
            module.hook(row).intercept(chain -> {
                Object original = chain.proceed();
                return Boolean.FALSE.equals(original) ? Boolean.TRUE : original;
            });
        } catch (RuntimeException | LinkageError error) {
            switchHook.unhook();
            throw error;
        }
    }
}

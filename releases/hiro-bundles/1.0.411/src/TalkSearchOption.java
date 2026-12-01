package app.zipper.knot;

import android.view.View;
import android.view.ViewGroup;
import app.zipper.knot.utils.ModuleResources;
import java.util.List;
import java.util.Locale;

/** Registered before Knot snapshots its option list, so its own UI and store manage the switch. */
public final class TalkSearchOption {
    private static final String KEY = "hiro_hide_talk_list_search";
    private static final int LABEL = -41201;
    private static final int DESCRIPTION = -41202;

    public static void register(List<KnotConfig.Item> registry) {
        registry.add(new KnotConfig.Item(KEY, LABEL, DESCRIPTION, false,
                KnotConfig.Category.DISPLAY, R.string.sec_header_btn));
    }

    public static String text(int id) {
        if (id != LABEL && id != DESCRIPTION) return ModuleResources.get(id);
        String language = ModuleResources.language();
        if (language == null || language.isEmpty()) language = Locale.getDefault().getLanguage();
        if (language.startsWith("ja")) return id == LABEL ? "トークリストの検索バーを非表示"
                : "トーク一覧の検索欄とQRアイコンを非表示にします。変更後はLINEを再起動してください。";
        if (language.startsWith("zh")) return id == LABEL ? "隱藏聊天列表搜尋列"
                : "隱藏聊天列表中的搜尋欄與 QR 掃描按鈕。變更後請重新啟動 LINE。";
        return id == LABEL ? "Hide chat list search bar"
                : "Hide the search field and QR scanner in the chat list. Restart LINE after changing this setting.";
    }

    public static void install(LoadParam host) {
        KnotConfig.Item option = Main.options.find(KEY);
        if (option == null || !option.enabled || !host.packageName.equals(host.processName)) return;
        try {
            String version = LineVersion.getVersionName(SettingsStore.getContext());
            SearchBindings bindings = SearchBindings.forVersion(version);
            if (bindings != null) new TalkSearchRow(host.classLoader, bindings).install();
            else Knot.log("Knot: No Compose talk-list search mapping for " + version);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            Knot.log("Knot: Talk list search row unavailable", error);
        }
        // Older list layout. The fragment owns this row; Home uses the same child layout.
        try {
            Class<?> fragment = Class.forName(
                    "com.linecorp.line.chatlist.view.fragment.ChatListFragment", false, host.classLoader);
            Knot.module.hook(fragment.getDeclaredMethod("onCreateView", android.view.LayoutInflater.class,
                    ViewGroup.class, android.os.Bundle.class)).intercept(chain -> {
                Object result = chain.proceed();
                if (result instanceof View) collapseLegacy((View) result);
                return result;
            });
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            Knot.log("Knot: Legacy talk list search row unavailable", error);
        }
    }

    static void collapseLegacy(View root) {
        int rowId = id(root, "search_bar_layout");
        int inputId = id(root, "main_tab_search_bar");
        if (rowId == 0 || inputId == 0) return;
        View row = root.findViewById(rowId);
        if (row == null || row.findViewById(inputId) == null) return;
        ViewGroup.LayoutParams params = row.getLayoutParams();
        if (params != null && params.height != 0) {
            params.height = 0;
            row.setLayoutParams(params);
        }
        row.setVisibility(View.GONE);
    }

    private static int id(View view, String name) {
        return view.getResources().getIdentifier(name, "id", view.getContext().getPackageName());
    }
}

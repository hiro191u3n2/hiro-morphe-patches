package app.zipper.knot;

import app.zipper.knot.utils.ModuleResources;
import java.util.List;
import java.util.Locale;

public final class HeaderVisibilityOptions {
    private static final int FIRST = -41901;
    private static final String[] KEYS = {"hiro_hide_chat_friends_tab", "hiro_hide_home_search",
            "hiro_hide_home_keep_memo", "hiro_hide_home_notifications"};
    private static final String[][] LABELS = {
        {"トーク一覧の「友だち」タブを非表示", "ホームの検索バーを非表示",
         "ホームのKeepメモボタンを非表示", "ホームのお知らせボタンを非表示"},
        {"Hide the Friends tab in Chats", "Hide the Home search bar",
         "Hide the Keep Memo button on Home", "Hide the notifications button on Home"},
        {"隱藏聊天列表的「好友」分頁", "隱藏主頁搜尋列", "隱藏主頁的 Keep 筆記按鈕", "隱藏主頁的通知按鈕"}
    };
    private static final String[] HINTS = {"変更後はLINEを再起動してください。",
            "Restart LINE after changing this setting.", "變更後請重新啟動 LINE。"};

    public static void register(List<KnotConfig.Item> items) {
        for (int i = 0; i < KEYS.length; i++) {
            int label = FIRST - 2 * i;
            items.add(new KnotConfig.Item(KEYS[i], label, label - 1, false,
                    KnotConfig.Category.DISPLAY, R.string.sec_header_btn));
        }
    }

    public static String customText(int id) {
        int offset = FIRST - id;
        if (offset < 0 || offset >= KEYS.length * 2) return null;
        String lang = ModuleResources.language();
        if (lang == null || lang.isEmpty()) lang = Locale.getDefault().getLanguage();
        int language = lang.startsWith("ja") ? 0 : lang.startsWith("zh") ? 2 : 1;
        return (offset & 1) == 0 ? LABELS[language][offset / 2] : HINTS[language];
    }

    public static void install(LoadParam host) {
        if (!host.packageName.equals(host.processName)) return;
        boolean[] hide = new boolean[KEYS.length];
        for (int i = 0; i < KEYS.length; i++) {
            KnotConfig.Item item = Main.options.find(KEYS[i]);
            hide[i] = item != null && item.enabled;
        }
        if (hide[0]) {
            try {
                String version = LineVersion.getVersionName(SettingsStore.getContext());
                FriendsTab.install(host.classLoader, version);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                Knot.log("Knot: could not hide Friends in the chat header", error);
            }
        }
        if (hide[1] || hide[2] || hide[3]) {
            for (String fragment : new String[]{"HomeGcsFragment", "HomeLiteFragment"}) {
                try {
                    HomeHeader.install(host.classLoader, fragment, hide[1], hide[2], hide[3]);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                    Knot.log("Knot: home header unavailable on " + fragment, error);
                }
            }
        }
    }
}

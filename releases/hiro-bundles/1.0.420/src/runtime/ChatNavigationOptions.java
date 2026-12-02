package app.zipper.knot;

import app.zipper.knot.utils.ModuleResources;
import java.util.List;
import java.util.Locale;

public final class ChatNavigationOptions {
    private static final int FIRST = -42001;
    private static final String STAY = "hiro_keep_chat_list_on_reselect";
    private static final String START = "hiro_open_chat_list_on_launch";
    private static final String[][] TEXT = {
        {"「トーク」の再タップで友だちに切り替えない", "トーク一覧の下部タブを押し直しても一覧に留まります。",
         "起動時にトーク一覧を開く", "ホームで終了しても、アプリアイコンからはトーク一覧を開きます。"},
        {"Stay in Chats when tapping Chats again", "Keep the chat list open when reselecting its bottom tab.",
         "Open Chats on launch", "Open the chat list from the app icon, even after exiting from Home."},
        {"再次點選聊天時停留在聊天列表", "再次點選底部的聊天分頁時，保留目前的聊天列表。",
         "啟動時開啟聊天列表", "即使從主頁退出，點選應用程式圖示仍會開啟聊天列表。"}
    };

    public static void register(List<KnotConfig.Item> items) {
        items.add(new KnotConfig.Item(STAY, FIRST, FIRST - 1, true, KnotConfig.Category.DISPLAY, R.string.sec_tabs));
        items.add(new KnotConfig.Item(START, FIRST - 2, FIRST - 3, true, KnotConfig.Category.DISPLAY, R.string.sec_tabs));
    }

    public static String customText(int id) {
        int index = FIRST - id;
        if (index < 0 || index >= TEXT[0].length) return null;
        String language = ModuleResources.language();
        if (language == null || language.isEmpty()) language = Locale.getDefault().getLanguage();
        return TEXT[language.startsWith("ja") ? 0 : language.startsWith("zh") ? 2 : 1][index];
    }

    public static void install(LoadParam host) {
        if (!host.packageName.equals(host.processName)) return;
        KnotConfig.Item stay = Main.options.find(STAY), start = Main.options.find(START);
        String version = LineVersion.getVersionName(SettingsStore.getContext());
        ChatNavigation binding = ChatNavigation.forVersion(version);
        if (binding == null) {
            Knot.log("Knot: no chat navigation mapping for LINE " + version, new NoSuchMethodException());
            return;
        }
        if (stay != null && stay.enabled) {
            try { binding.installReselection(host.classLoader); }
            catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                Knot.log("Knot: chat tab reselection hook", error);
            }
        }
        if (start != null && start.enabled) {
            try { binding.installLauncher(host.classLoader); }
            catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                Knot.log("Knot: chat list launcher hook", error);
            }
        }
    }
}

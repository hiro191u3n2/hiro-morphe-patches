package app.zipper.knot;

import app.zipper.knot.utils.ModuleResources;
import java.util.List;
import java.util.Locale;

public final class RoomOptions {
    private static final String[] KEYS = {"hiro_hide_room_keyword_assist", "hiro_hide_room_calendar", "hiro_hide_room_microphone"};
    private static final int FIRST = -41301;
    private static boolean replacedAssist;
    private static final String[][] TEXT = {
        {"トーク内検索のキーワードアシストを非表示", "メッセージ検索欄の下にあるAgent iの行を隠します。変更後はLINEを再起動してください。",
         "トーク右上のカレンダーを非表示", "トークルーム上部のカレンダーボタンを隠します。変更後はLINEを再起動してください。",
         "トーク入力欄のマイクを非表示", "入力欄右端の録音ボタンを隠します。文字を入力すると送信ボタンが表示されます。変更後はLINEを再起動してください。"},
        {"Hide keyword assist in message search", "Hide the Agent i row below the in-chat search field. Restart LINE after changing this setting.",
         "Hide the calendar in the chat header", "Hide the calendar shortcut at the top of a conversation. Restart LINE after changing this setting.",
         "Hide the microphone in the chat input", "Hide the voice recording button. Typing shows the send button. Restart LINE after changing this setting."},
        {"隱藏聊天室搜尋的關鍵字助手", "隱藏聊天室搜尋列下方的 Agent i。變更後請重新啟動 LINE。",
         "隱藏聊天室右上方的行事曆", "隱藏聊天室頂端的行事曆按鈕。變更後請重新啟動 LINE。",
         "隱藏聊天室輸入欄的麥克風", "隱藏錄音按鈕，輸入文字時仍可傳送。變更後請重新啟動 LINE。"}
    };
    public static void register(List<KnotConfig.Item> items) {
        for (int i = 0; i < KEYS.length; i++) {
            int label = FIRST - 2 * i;
            items.add(new KnotConfig.Item(KEYS[i], label, label - 1, false, KnotConfig.Category.CHAT, R.string.sec_chat_room));
        }
    }
    public static String customText(int id) {
        int offset = FIRST - id;
        if (offset < 0 || offset >= TEXT[0].length) return null;
        String lang = ModuleResources.language();
        if (lang == null || lang.isEmpty()) lang = Locale.getDefault().getLanguage();
        return TEXT[lang.startsWith("ja") ? 0 : lang.startsWith("zh") ? 2 : 1][offset];
    }
    public static boolean hideMovedAssist(KnotConfig config) {
        return replacedAssist && config.find(KEYS[0]).enabled;
    }
    public static void install(LoadParam host) {
        if (!host.packageName.equals(host.processName)) return;
        boolean[] enabled = new boolean[KEYS.length];
        for (int i = 0; i < KEYS.length; i++) {
            KnotConfig.Item item = Main.options.find(KEYS[i]);
            enabled[i] = item != null && item.enabled;
        }
        if (!enabled[0] && !enabled[1] && !enabled[2]) return;
        String version = LineVersion.getVersionName(SettingsStore.getContext());
        RoomBindings bindings = RoomBindings.forVersion(version);
        if (bindings == null) { Knot.log("Knot: No chat room controls mapping for " + version); return; }
        RoomControls controls = new RoomControls(host.classLoader, bindings);
        for (int i = 0; i < enabled.length; i++) if (enabled[i]) {
            try {
                switch (i) {
                    case 0: if (bindings.assist != null) { controls.hookAssist(); replacedAssist = true; } break;
                    case 1: controls.hookCalendar(); break;
                    case 2: controls.hookMicrophone(); break;
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                Knot.log("Knot: Could not install " + KEYS[i], error);
            }
        }
    }
}

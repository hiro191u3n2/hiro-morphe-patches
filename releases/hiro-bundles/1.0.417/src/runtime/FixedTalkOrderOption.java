package app.zipper.knot;

import android.content.Context;
import android.view.View;
import android.content.SharedPreferences;
import app.zipper.knot.utils.LineDBUtils;
import app.zipper.knot.utils.ModuleResources;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.*;

public final class FixedTalkOrderOption {
    private static final String KEY = "hiro_fixed_talk_order";
    private static final int LABEL = -41601;
    private final SharedPreferences prefs;
    static final String SELECTED_PREFS = "hiro_explicit_talk_order_v1";
    private static final String EDIT = "hiro_edit_fixed_talk_order";
    private final Method getId, getTime;

    private FixedTalkOrderOption(SharedPreferences prefs, Method getId, Method getTime) {
        this.prefs = prefs;
        this.getId = getId;
        this.getTime = getTime;
    }

    public static void register(List<KnotConfig.Item> items) {
        items.add(new KnotConfig.Item(KEY, LABEL, LABEL - 1, false, KnotConfig.Category.CHAT, R.string.sec_privacy_chat_list));
        items.add(new KnotConfig.Item(EDIT, LABEL - 2, LABEL - 3, false, KnotConfig.Category.CHAT, R.string.sec_privacy_chat_list));
    }

    static String text(String ja, String en, String zh) {
        String lang = ModuleResources.language();
        if (lang == null || lang.isEmpty()) lang = Locale.getDefault().getLanguage();
        return lang.startsWith("ja") ? ja : lang.startsWith("zh") ? zh : en;
    }

    public static String customText(int id) {
        switch (id) {
            case LABEL: return text("トークリストの順番を固定", "Pin selected chats in order", "固定所選聊天室的順序");
            case LABEL - 1: return text("選んだトークを上部に固定し、残りは新着順に表示します。オン・オフの変更後はLINEを再起動してください。",
                    "Keep selected chats at the top and sort the rest by latest activity. Restart LINE after switching this on or off.",
                    "所選聊天室固定在頂部，其餘按最新訊息排序。開關變更後請重新啟動 LINE。");
            case LABEL - 2: return text("固定するトークを選択・並べ替え", "Choose and reorder pinned chats", "選擇並排列固定聊天室");
            case LABEL - 3: return text("友達のトークを選び、↑↓で表示順を変えられます。", "Select chats and use the arrows to change their order.", "選取好友聊天室，使用上下箭頭調整順序。");
            default: return null;
        }
    }

    public static View.OnClickListener editorClick(KnotConfig.Item item) {
        return EDIT.equals(item.key) ? v -> TalkOrderEditor.open(v.getContext()) : null;
    }

    public static void install(LoadParam host) {
        if (!host.packageName.equals(host.processName)) return;
        try {
            Context ctx = SettingsStore.getContext();
            if (!Main.options.find(KEY).enabled) return;
            SharedPreferences prefs = ctx.getSharedPreferences(SELECTED_PREFS, Context.MODE_PRIVATE);
            String[] names = TalkOrderBindings.forVersion(LineVersion.getVersionName(ctx));
            if (names == null) { Knot.log("Knot: No fixed chat order mapping for this LINE version"); return; }
            ClassLoader cl = host.classLoader;
            Method id = cl.loadClass(names[2]).getMethod("getChatId");
            id.setAccessible(true);
            Method time = cl.loadClass(names[2]).getMethod(names[4]);
            time.setAccessible(true);
            Constructor<?> chats = cl.loadClass(names[0]).getDeclaredConstructor(List.class, Set.class);
            Constructor<?> holders = cl.loadClass(names[1]).getDeclaredConstructor(List.class, Set.class);
            FixedTalkOrderOption order = new FixedTalkOrderOption(prefs, id, time);
            order.hook(chats);
            order.hook(holders);
            // ART may have inlined the small result constructors into the sort manager.
            for (Method caller : cl.loadClass(names[3]).getDeclaredMethods()) {
                if (caller.getReturnType() == Object.class && caller.getParameterCount() == 2 &&
                        caller.getParameterTypes()[0] == ArrayList.class) Knot.module.deoptimize(caller);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            Knot.log("Knot: Could not install fixed chat order", error);
        }
    }

    private void hook(Constructor<?> constructor) {
        Knot.module.hook(constructor).intercept(chain -> {
            List<?> rows = (List<?>) chain.getArg(0);
            Set<?> pins = (Set<?>) chain.getArg(1);
            List<?> ordered = rows;
            if (rows != null && !rows.isEmpty() && pins != null) {
                try {
                    String account = LineDBUtils.getMyMid();
                    if (account != null && !account.isEmpty()) {
                        String[] ids = new String[rows.size()];
                        long[] times = new long[rows.size()];
                        for (int i = 0; i < rows.size(); i++) {
                            Object row = rows.get(i);
                            ids[i] = (String) getId.invoke(row);
                            Long time = (Long) getTime.invoke(row);
                            times[i] = time == null ? Long.MIN_VALUE : time;
                        }
                        ordered = TalkOrder.arrange(rows, ids, times, TalkOrder.decode(prefs.getString(account, "")));
                    }
                } catch (ReflectiveOperationException | RuntimeException error) {
                    Knot.log("Knot: Could not order chat list", error);
                }
            }
            return ordered == rows ? chain.proceed() : chain.proceed(new Object[] {ordered, pins});
        });
    }
}

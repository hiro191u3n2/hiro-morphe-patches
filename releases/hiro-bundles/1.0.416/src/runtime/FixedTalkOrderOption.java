package app.zipper.knot;

import android.content.Context;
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
    private final Method getId;
    private final Map<String, TalkOrder> accounts = new HashMap<>();

    private FixedTalkOrderOption(SharedPreferences prefs, Method getId) {
        this.prefs = prefs;
        this.getId = getId;
    }

    public static void register(List<KnotConfig.Item> items) {
        items.add(new KnotConfig.Item(KEY, LABEL, LABEL - 1, false, KnotConfig.Category.CHAT, R.string.sec_privacy_chat_list));
    }

    public static String customText(int id) {
        if (id != LABEL && id != LABEL - 1) return null;
        String lang = ModuleResources.language();
        if (lang == null || lang.isEmpty()) lang = Locale.getDefault().getLanguage();
        if (lang.startsWith("ja")) return id == LABEL ? "トークリストの順番を固定" :
                "再起動後、最初の並び順を記憶します。新着でも移動せず、新しいトークは末尾に追加します。ピン留めは上部に表示します。";
        if (lang.startsWith("zh")) return id == LABEL ? "固定聊天室順序" :
                "重新啟動後記住目前順序。新訊息不會移動聊天室，新聊天室排在最後，置頂聊天室仍在最上方。";
        return id == LABEL ? "Keep chat list order" :
                "Restart LINE to remember the initial order. New messages keep their place, new chats go last, and pinned chats stay on top.";
    }

    public static void install(LoadParam host) {
        if (!host.packageName.equals(host.processName)) return;
        try {
            Context ctx = SettingsStore.getContext();
            SharedPreferences prefs = ctx.getSharedPreferences(KEY, Context.MODE_PRIVATE);
            if (!Main.options.find(KEY).enabled) {
                if (!prefs.getAll().isEmpty()) prefs.edit().clear().apply();
                return;
            }
            String[] names = TalkOrderBindings.forVersion(LineVersion.getVersionName(ctx));
            if (names == null) { Knot.log("Knot: No fixed chat order mapping for this LINE version"); return; }
            ClassLoader cl = host.classLoader;
            Method id = cl.loadClass(names[2]).getMethod("getChatId");
            id.setAccessible(true);
            Constructor<?> chats = cl.loadClass(names[0]).getDeclaredConstructor(List.class, Set.class);
            Constructor<?> holders = cl.loadClass(names[1]).getDeclaredConstructor(List.class, Set.class);
            FixedTalkOrderOption order = new FixedTalkOrderOption(prefs, id);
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

    private synchronized TalkOrder orderFor(String account) {
        return accounts.computeIfAbsent(account, key -> new TalkOrder(prefs.getString(key, ""),
                saved -> prefs.edit().putString(key, saved).apply()));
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
                        List<String> ids = new ArrayList<>(rows.size());
                        for (Object row : rows) ids.add((String) getId.invoke(row));
                        ordered = orderFor(account).arrange(rows, ids, pins);
                    }
                } catch (ReflectiveOperationException | RuntimeException error) {
                    Knot.log("Knot: Could not order chat list", error);
                }
            }
            return ordered == rows ? chain.proceed() : chain.proceed(new Object[] {ordered, pins});
        });
    }
}

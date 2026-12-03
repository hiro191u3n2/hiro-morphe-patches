package app.zipper.knot;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicLong;

final class ChatNavigation {
    private static final String MAIN = "jp.naver.line.android.activity.main.MainActivity";
    private static final String SPLASH = "jp.naver.line.android.activity.SplashActivity";
    private static final String TICKET = "app.zipper.knot.launch.chatList";
    private static final String POSITION = "MainActivityTabManager.currentPosition";
    private static final AtomicLong sequence = new AtomicLong(SystemClock.elapsedRealtimeNanos());
    private static final AtomicLong pending = new AtomicLong();
    private final String splashRoute, autoFactory, selectMethod, eventMethod, requestPackage, composeCaller, listCaller;

    private ChatNavigation(String splashRoute, String autoFactory, String requestPackage, String selectMethod,
                           String eventMethod, String composeCaller, String listCaller) {
        this.splashRoute = splashRoute;
        this.autoFactory = autoFactory;
        this.requestPackage = requestPackage;
        this.selectMethod = selectMethod;
        this.eventMethod = eventMethod;
        this.composeCaller = composeCaller;
        this.listCaller = listCaller;
    }

    static ChatNavigation forVersion(String version) {
        switch (version == null ? "" : version) {
            case "26.19.2":
                return new ChatNavigation("y4", "j", "d81", "w", "t", "m82.f0$f", "y62.i0");
            case "26.19.1":
            case "26.19.0": return new ChatNavigation("y4", "j", "d81", "w", "t", "m82.f0$f", "y62.l0");
            case "26.18.2": return new ChatNavigation("P5", "j", "t71", "y", "t", "t72.e0$f", "f62.z0");
            case "26.17.1": return new ChatNavigation("e6", "j", "x61", "v", "s", "m62.g0$f", "y42.t0");
            case "26.15.1": return new ChatNavigation("b6", "p", "w61", "v", "s", "f52.f0$f", "la6.l0");
            default: return null;
        }
    }

    private static Field fieldOfType(Class<?> owner, Class<?> type) throws NoSuchFieldException {
        Field match = null;
        for (Field f : owner.getDeclaredFields()) {
            if (f.getType() != type) continue;
            if (match != null) throw new NoSuchFieldException(owner.getName() + " has multiple " + type);
            match = f;
        }
        if (match == null) throw new NoSuchFieldException(type.getName());
        match.setAccessible(true);
        return match;
    }

    @SuppressWarnings({"unchecked","rawtypes"})
    private static Object constant(Class<?> type, String name) {
        return Enum.valueOf((Class)type.asSubclass(Enum.class), name);
    }

    void installReselection(ClassLoader cl) throws ReflectiveOperationException {
        Class<?> request = cl.loadClass(requestPackage + ".a");
        Class<?> reason = cl.loadClass(requestPackage + ".b"), tab = cl.loadClass(requestPackage + ".c");
        Object bottomBar = constant(reason, "GnB"), friends = constant(tab, "FRIENDS");
        Field target = fieldOfType(request, tab), source = fieldOfType(request, reason);
        Method select = cl.loadClass("com.linecorp.line.chattab.ChatTabViewModel").getDeclaredMethod(selectMethod, request);
        Method friendsEvent = cl.loadClass("com.linecorp.line.chattab.chatsubtab.ChatsSubTabEventViewModel")
                .getDeclaredMethod(eventMethod, reason);
        Method compose = cl.loadClass(composeCaller).getDeclaredMethod("invokeSuspend", Object.class);
        Method legacy = cl.loadClass(listCaller).getDeclaredMethod("invoke", Object.class);
        if (select.getReturnType() != void.class || friendsEvent.getReturnType() != void.class)
            throw new NoSuchMethodException("LINE chat selection");
        Knot.module.hook(select).intercept(chain -> {
            Object arg = chain.getArg(0);
            if (arg != null && target.get(arg) == friends && source.get(arg) == bottomBar) return null;
            return chain.proceed();
        });
        Knot.module.hook(friendsEvent).intercept(chain -> chain.getArg(0) == bottomBar ? null : chain.proceed());
        Knot.module.deoptimize(compose);
        Knot.module.deoptimize(legacy);
    }

    private static final class Launch {
        final Activity splash;
        final boolean auto;
        Launch(Activity splash, boolean auto) { this.splash = splash; this.auto = auto; }
    }

    static boolean fromIcon(Intent input) {
        if (input == null || input.getData() != null || input.getType() != null ||
                input.getSelector() != null || input.getClipData() != null) return false;
        boolean standard = Intent.ACTION_MAIN.equals(input.getAction()) && input.hasCategory(Intent.CATEGORY_LAUNCHER);
        boolean custom = input.getAction() == null && input.getBooleanExtra("CUSTOM_APP_ICON_LAUNCH", false);
        if (!standard && !custom) return false;
        // Only a neutral launcher request may replace LINE's remembered Home tab.
        Bundle extra = input.getExtras();
        if (extra != null) for (String k : extra.keySet()) {
            if (!k.equals("CUSTOM_APP_ICON_LAUNCH") && !k.equals("profile") && !k.equals("source")
                    && !k.startsWith("android.intent.extra.REFERRER") && !k.startsWith("android.activity.")
                    && !k.startsWith("android.intent.extra.shortcut.ICON")) return false;
        }
        return true;
    }

    void installLauncher(ClassLoader cl) throws ReflectiveOperationException {
        Class<?> splash = cl.loadClass(SPLASH), main = cl.loadClass(MAIN), factory = cl.loadClass(MAIN + "$a");
        Method route = splash.getDeclaredMethod(splashRoute, boolean.class, boolean.class);
        Method plain = factory.getDeclaredMethod("a", Context.class);
        Method auto = factory.getDeclaredMethod(autoFactory, Context.class, String.class);
        Method create = main.getDeclaredMethod("onCreate", Bundle.class);
        Method newIntent = main.getDeclaredMethod("onNewIntent", Intent.class);
        if (plain.getReturnType() != Intent.class || auto.getReturnType() != Intent.class)
            throw new NoSuchMethodException("LINE launcher intent");
        ThreadLocal<Launch> active = new ThreadLocal<>();
        hookFactory(plain, false, active);
        hookFactory(auto, true, active);
        Knot.module.hook(create).intercept(chain -> {
            consume(((Activity)chain.getThisObject()).getIntent(), (Bundle)chain.getArg(0));
            return chain.proceed();
        });
        Knot.module.hook(newIntent).intercept(chain -> {
            consume((Intent)chain.getArg(0), null);
            return chain.proceed();
        });
        Knot.module.hook(route).intercept(chain -> {
            Activity caller = (Activity)chain.getThisObject();
            Launch previous = active.get();
            try {
                if (fromIcon(caller.getIntent())) active.set(new Launch(caller, (Boolean)chain.getArg(1)));
                else active.remove();
                return chain.proceed();
            } finally {
                if (previous == null) active.remove(); else active.set(previous);
            }
        });
        Knot.module.deoptimize(route);
    }

    private static void hookFactory(Method method, boolean auto, ThreadLocal<Launch> active) {
        Knot.module.hook(method).intercept(chain -> {
            Intent result = (Intent)chain.proceed();
            Launch source = active.get();
            if (source != null && source.auto == auto && source.splash == chain.getArg(0) &&
                    result != null && result.getComponent() != null && MAIN.equals(result.getComponent().getClassName())) {
                selectChats(result);
            }
            return result;
        });
    }

    static void selectChats(Intent result) {
        long ticket = sequence.incrementAndGet();
        pending.set(ticket);
        result.putExtra("TAB_ID", "CHAT").putExtra("SwitchToChatSubTab", true).putExtra(TICKET, ticket);
    }

    static void consume(Intent intent, Bundle savedState) {
        if (intent == null || !intent.hasExtra(TICKET)) return;
        long token = intent.getLongExtra(TICKET, 0);
        intent.removeExtra(TICKET);
        if (token != 0 && pending.compareAndSet(token, 0) && savedState != null) savedState.remove(POSITION);
    }
}

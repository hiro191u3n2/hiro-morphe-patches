package app.zipper.knot;

import android.view.View;
import android.view.ViewGroup;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;

public final class HomeRows {
    private static final String[] HOLDERS = {"xx2.s", "l90.j", "l90.e", "l90.c"};
    private static final int[] ARGUMENTS = {4, 4, 3, 1};
    private static final int[] IDS = {0x7f0b1035, 0x7f0b104e, 0x7f0b1053, 0x7f0b1045};

    public static boolean install(KnotConfig config, LoadParam host) {
        if (!ColdStartHost.active()) return false;
        List<XposedInterface.HookHandle> installed = new ArrayList<>(HOLDERS.length);
        try {
            for (int i = 0; i < HOLDERS.length; i++) {
                Class<?> holder = Class.forName(HOLDERS[i], false, host.classLoader);
                Constructor<?> ctor = rowConstructor(holder, ARGUMENTS[i]);
                final int target = i;
                installed.add(Knot.module.hook(ctor).intercept(chain -> {
                    Object result = chain.proceed();
                    watch((View) chain.getArg(0), target, config);
                    return result;
                }));
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            for (XposedInterface.HookHandle hook : installed) hook.unhook();
            Knot.log("Knot: using standard home rows", e);
            return false;
        }
    }

    private static Constructor<?> rowConstructor(Class<?> owner, int count) throws NoSuchMethodException {
        Constructor<?> found = null;
        for (Constructor<?> ctor : owner.getDeclaredConstructors()) {
            Class<?>[] args = ctor.getParameterTypes();
            if (args.length != count || !View.class.isAssignableFrom(args[0])) continue;
            if (found != null) throw new NoSuchMethodException(owner.getName());
            found = ctor;
        }
        if (found == null) throw new NoSuchMethodException(owner.getName());
        return found;
    }

    static void watch(View root, int target, KnotConfig config) {
        View child = root.findViewById(IDS[target]);
        if (child == null) return;
        KnotConfig.Item option = target == 0 ? config.removeHomeRecommendations : config.removeHomeServices;
        View.OnAttachStateChangeListener listener = new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {
                if (!SettingsStore.get(option.key, option.enabled)) return;
                View row = target < 2 ? view : view.getParent() instanceof View ? (View) view.getParent() : null;
                if (row == null) return;
                row.setVisibility(View.GONE);
                ViewGroup.LayoutParams params = row.getLayoutParams();
                if (params != null && params.height != 0) {
                    params.height = 0;
                    row.setLayoutParams(params);
                }
            }
            @Override public void onViewDetachedFromWindow(View view) {}
        };
        child.addOnAttachStateChangeListener(listener);
        if (child.isAttachedToWindow()) listener.onViewAttachedToWindow(child);
    }
}

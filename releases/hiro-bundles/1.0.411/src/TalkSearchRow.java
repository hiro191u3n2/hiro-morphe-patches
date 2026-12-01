package app.zipper.knot;

import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Reuse LINE's subtab state, row measurement modifier and zero-content Compose Box. */
final class TalkSearchRow {
    private final SearchBindings binding;
    private final Method parent, row, boundReceiver, tabFlow, collect, value, tabType, emptyBox;
    private final Field selected;
    private final ThreadLocal<Boolean> renderingHeader = new ThreadLocal<>();

    TalkSearchRow(ClassLoader loader, SearchBindings b) throws ReflectiveOperationException {
        binding = b;
        Class<?> owner = type(loader, b.owner);
        parent = staticMethod(owner, b.parent, 10);
        row = staticMethod(owner, b.row, 8);
        Class<?>[] parameters = row.getParameterTypes();
        Class<?> modifier = parameters[b.modifierIndex];
        Class<?> composer = parameters[b.composerIndex];
        boundReceiver = type(loader, b.callable).getMethod("getBoundReceiver");
        tabFlow = type(loader, b.model).getMethod(b.flow);
        collect = type(loader, b.collectOwner).getDeclaredMethod(b.collect, tabFlow.getReturnType(), composer, int.class);
        value = type(loader, b.snapshot).getMethod("getValue");
        selected = type(loader, b.pageState).getDeclaredField(b.selected);
        selected.setAccessible(true);
        tabType = selected.getType().getMethod(b.tabType);
        emptyBox = type(loader, b.boxOwner).getDeclaredMethod(b.box, modifier, composer, int.class);
        if (!tabType.getReturnType().isEnum() || !Modifier.isStatic(collect.getModifiers())
                || !Modifier.isStatic(emptyBox.getModifiers()) || emptyBox.getReturnType() != void.class) {
            throw new NoSuchMethodException("LINE talk list layout contract");
        }
    }

    private static Class<?> type(ClassLoader cl, String name) throws ClassNotFoundException {
        return Class.forName(name, false, cl);
    }

    private static Method staticMethod(Class<?> type, String name, int arity) throws NoSuchMethodException {
        Method found = null;
        for (Method method : type.getDeclaredMethods()) {
            if (!method.getName().equals(name) || method.getParameterCount() != arity
                    || method.getReturnType() != void.class || !Modifier.isStatic(method.getModifiers())) continue;
            if (found != null) throw new NoSuchMethodException("Ambiguous " + name);
            found = method;
        }
        if (found == null) throw new NoSuchMethodException(name);
        return found;
    }

    void install() {
        XposedInterface api = Knot.module;
        // Only insert our Compose state read at the original call site. An independent restart
        // of LINE's search field must resume its own group, without another state collector.
        XposedInterface.HookHandle gate = api.hook(parent).intercept(chain -> {
            Boolean old = renderingHeader.get();
            renderingHeader.set(true);
            try { return chain.proceed(); }
            finally { if (old == null) renderingHeader.remove(); else renderingHeader.set(old); }
        });
        try {
            api.hook(row).intercept(this::render);
        } catch (RuntimeException | Error error) {
            gate.unhook();
            throw error;
        }
        api.deoptimize(parent);
    }

    private Object render(XposedInterface.Chain chain) throws Throwable {
        if (renderingHeader.get() == null) return chain.proceed();
        Object callback = chain.getArg(binding.callbackIndex);
        if (!boundReceiver.getDeclaringClass().isInstance(callback)) return chain.proceed();
        Object model = invoke(boundReceiver, callback);
        if (!tabFlow.getDeclaringClass().isInstance(model)) return chain.proceed();
        Object composer = chain.getArg(binding.composerIndex);
        Object state = invoke(collect, null, invoke(tabFlow, model), composer, 0);
        Object page = invoke(value, state);
        if (!selected.getDeclaringClass().isInstance(page)) return chain.proceed();
        Object subtab = invoke(tabType, selected.get(page));
        if (!(subtab instanceof Enum) || !"CHATS".equals(((Enum<?>) subtab).name())) return chain.proceed();

        // Retain the host measurement callback: when switching back from Friends this reports
        // zero height again to the scrolling header. No text, click target or QR node is emitted.
        invoke(emptyBox, null, chain.getArg(binding.modifierIndex), composer, 0);
        return null;
    }

    private static Object invoke(Method method, Object receiver, Object... args) throws Throwable {
        try { return method.invoke(receiver, args); }
        catch (InvocationTargetException error) { throw error.getCause(); }
    }
}

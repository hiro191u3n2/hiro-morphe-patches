package app.zipper.knot;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** LINE measures four nodes: selected and unselected variants of each of the two buttons. */
final class FriendsTab {
    static void install(ClassLoader loader, String version) throws ReflectiveOperationException {
        if (version == null) throw new ClassNotFoundException("LINE version unavailable");
        switch (version) {
            case "26.19.2":
                bind(loader, "h81.k0", "k", "m4.l", "u3.q", "k2.q", "lm8.j0"); break;
            case "26.19.1":
            case "26.19.0":
                bind(loader, "h81.i0", "k", "m4.m", "u3.q", "k2.r", "lm8.i0"); break;
            case "26.18.2":
                bind(loader, "x71.z", "g", "b4.m", "j3.r", "c2.q", "ku8.i0"); break;
            case "26.17.1":
                bind(loader, "b71.m0", "k", "b4.m", "j3.q", "c2.r", "nu8.i0"); break;
            case "26.15.1":
                bind(loader, "a71.m0", "g", "b4.j", "j3.q", "c2.p", "ip8.i0"); break;
            default:
                throw new ClassNotFoundException("No chat Friends button binding for LINE " + version);
        }
    }

    private static void bind(ClassLoader loader, String owner, String entry, String modifier,
                             String composer, String box, String unit) throws ReflectiveOperationException {
        Method render = type(loader, owner).getDeclaredMethod(entry, Object.class, Object.class, Object.class);
        Class<?> valueType = type(loader, modifier);
        Field emptyModifier = type(loader, modifier + "$a").getDeclaredField("a");
        Object unmodified = emptyModifier.get(null);
        Object done = type(loader, unit).getDeclaredField("a").get(null);
        Method emptyBox = type(loader, box).getDeclaredMethod("a", valueType, type(loader, composer), int.class);
        if (!valueType.isInstance(unmodified) || !Modifier.isStatic(emptyBox.getModifiers())
                || emptyBox.getReturnType() != void.class || render.getReturnType() != Object.class)
            throw new NoSuchMethodException("Chat header slot contract");
        emptyBox.setAccessible(true);
        Knot.module.hook(render).intercept(chain -> {
            // A zero-size non-interactive node in each Friends slot keeps the header's indexed
            // measurement and the Chats dropdown intact, including on independent recomposition.
            try { emptyBox.invoke(null, unmodified, chain.getArg(1), 0); }
            catch (InvocationTargetException e) { throw e.getCause(); }
            return done;
        });
    }

    private static Class<?> type(ClassLoader loader, String name) throws ClassNotFoundException {
        return Class.forName(name, false, loader);
    }
}

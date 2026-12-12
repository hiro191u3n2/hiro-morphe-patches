package app.zipper.knot;

import android.content.Context;
import app.zipper.knot.mapping.Mappings;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Resolve the receiving service's actual Firebase override after either a fresh or cached lookup. */
public final class FcmDispatchCompat {
    public static volatile boolean nativeDelivery = true;

    // Knot 3.3 resolves the unique void(RemoteMessage) callback directly.
    public static LineVersion.Config load33(Context context, ClassLoader loader) {
        LineVersion.Config config = Mappings.load(context, loader);
        String version = LineVersion.getVersionName(context);
        nativeDelivery = version == null || "26.19.2".equals(version);
        return config;
    }

    public static LineVersion.Config load(Context context, ClassLoader loader) {
        LineVersion.Config config = Mappings.load(context, loader);
        apply(LineVersion.getVersionName(context), config, loader);
        return config;
    }

    static void apply(String version, LineVersion.Config config, ClassLoader loader) {
        nativeDelivery = version == null || "26.19.2".equals(version);
        if (!"26.19.2".equals(version) || config == null) return;
        LineVersion.Config.NotificationFix f = config.notificationFix;
        try {
            Class<?> service = Class.forName(f.lineFcmServiceClass, false, loader);
            Class<?> message = Class.forName(f.firebaseRemoteMessageClass, false, loader);
            Class<?> base = Class.forName(f.firebaseMessagingServiceClass, false, loader);
            String method = dispatch(service, base, message);
            if (method != null) f.lineFcmDispatchMethod = method;
        } catch (ReflectiveOperationException | LinkageError e) {
            Knot.log("Knot: Firebase receive callback unavailable", e);
        }
    }

    static String dispatch(Class<?> service, Class<?> base, Class<?> message) {
        if (base == service || !base.isAssignableFrom(service)) return null;
        String found = null;
        for (Method m : service.getDeclaredMethods()) {
            int flags = m.getModifiers();
            if (!Modifier.isPublic(flags) || Modifier.isStatic(flags) || m.isSynthetic()
                    || m.getReturnType() != void.class || m.getParameterCount() != 1
                    || m.getParameterTypes()[0] != message) continue;
            try {
                Method original = base.getMethod(m.getName(), message);
                if (Modifier.isStatic(original.getModifiers()) || original.getReturnType() != void.class) continue;
            } catch (NoSuchMethodException e) { continue; }
            if (found != null) return null;
            found = m.getName();
        }
        return found;
    }
}

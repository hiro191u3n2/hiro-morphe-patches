package app.zipper.knot;

import android.app.PendingIntent;
import android.content.Context;
import android.os.SystemClock;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Map;

/** LINE 26.19.2's own session-bound notification hang-up action. Runs on the UI thread. */
final class ConnectedLineCall {
    private static String lastId;
    private static long lastSend;

    static void end(Context app, ClassLoader loader) throws ReflectiveOperationException, PendingIntent.CanceledException {
        Class<?> registry = loader.loadClass("yj7.n");
        Object flow = registry.getField("c").get(null);
        Method value = flow.getClass().getMethod("getValue");
        Object state = value.invoke(flow);
        Class<?> connected = loader.loadClass("mi7.c$a");
        if (!connected.isInstance(state)) return;
        String id = (String) connected.getField("a").get(state);
        if (id == null || id.isEmpty() || (id.equals(lastId) && SystemClock.elapsedRealtime() - lastSend < 1000)) return;
        Class<?> info = loader.loadClass("gj7.c");
        Method idOf = info.getMethod("t");
        Field details = loader.loadClass("yj7.c").getField("b");
        Map<?, ?> sessions = (Map<?, ?>) registry.getField("a").get(null);
        Object target = null;
        for (Object session : new ArrayList<>(sessions.values())) {
            Object candidate = details.get(session);
            if (id.equals(idOf.invoke(candidate))) {
                if (target != null) return;
                target = candidate;
            }
        }
        if (target == null) return;
        Method build = loader.loadClass("fl7.e").getMethod("d", Context.class, info);
        PendingIntent action = (PendingIntent) build.invoke(null, app, target);
        if (action == null || !app.getPackageName().equals(action.getCreatorPackage()) || state != value.invoke(flow)) return;
        action.send();
        lastId = id;
        lastSend = SystemClock.elapsedRealtime();
    }
}

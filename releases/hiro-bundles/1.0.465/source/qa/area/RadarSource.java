package app.hiro.yradar;

import java.util.concurrent.CancellationException;

/** Supplies controlled Yahoo responses while exercising the Android location and database APIs. */
final class RadarSource {
    boolean interrupted;
    int calls;

    static Object field(Object target, String name) throws Exception {
        return target.getClass().getField(name).get(target);
    }

    Object await(Object receiver, String method) throws Exception {
        calls++;
        return receiver.getClass().getMethod(method).invoke(receiver);
    }

    Object awaitBounded(Object receiver, String method, int timeout) throws Exception {
        return await(receiver, method);
    }

    void check() {
        if (interrupted) throw new CancellationException();
    }
}

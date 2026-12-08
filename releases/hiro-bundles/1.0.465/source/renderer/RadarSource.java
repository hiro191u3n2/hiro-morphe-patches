package app.hiro.yradar;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.OperationCanceledException;
import android.os.SystemClock;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Adapter to the same frame repository, rain-layer style and Mapbox SDK as Yahoo!天気 11.39.0. */
final class RadarSource implements AutoCloseable {
    private static final String MAP = "com.mapbox.maps.";
    private static final String DARK_STYLE = "mapbox://styles/yahoojapan/clktd3pc200dh01pm2vuo4tig";
    private final Context context;
    private final CancellationSignal signal;
    private final long deadline = SystemClock.elapsedRealtime() + 29_000L;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Object activeJob;
    private volatile boolean stopped;
    // Accessed exclusively on the main thread, as required by Snapshotter.
    private Object snapshotter;

    RadarSource(Context context, CancellationSignal signal) throws Exception {
        this.context = context;
        this.signal = signal;
        signal.setOnCancelListener(this::stop);
    }

    void check() {
        if (stopped || signal.isCanceled() || !RadarSchedule.screenOn(context)) {
            throw new OperationCanceledException();
        }
    }

    private static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName(name, true, RadarSource.class.getClassLoader());
    }

    static Object field(Object instance, String name) throws Exception {
        return instance.getClass().getField(name).get(instance);
    }

    Object updater() throws Exception {
        check();
        Object component = type("at0").getMethod("k", Context.class).invoke(null, context);
        return component.getClass().getMethod("k").invoke(component);
    }

    // The app uses renamed Kotlin continuations; some app methods require ContinuationImpl specifically.
    Object await(Object receiver, String methodName) throws Exception {
        int timeout = methodName.equals("m") ? 7000 : methodName.equals("a") ? 5000 : 15000;
        return awaitBounded(receiver, methodName, timeout);
    }

    Object awaitBounded(Object receiver, String methodName, int timeout) throws Exception {
        Object job = beginRequest();
        try {
            return awaitWithJob(receiver, methodName, job, timeout);
        } finally {
            cancelJob(job);
            activeJob = null;
        }
    }

    private synchronized Object beginRequest() throws Exception {
        check();
        activeJob = type("id5").getMethod("a").invoke(null);
        return activeJob;
    }

    private Object awaitWithJob(Object receiver, String methodName, Object job, int timeout) throws Exception {
        Class<?> continuation = type("au1");
        Class<?> impl = type("cu1");
        Reply reply = new Reply();
        Object delegate = proxy(continuation, (method, args) -> {
            if (method.equals("getContext")) return job;
            if (method.equals("resumeWith")) reply.complete(args[0], null);
            return null;
        });
        Method method;
        Object argument;
        try {
            method = receiver.getClass().getMethod(methodName, impl);
            argument = type("e85").getConstructor(continuation, type("sv1")).newInstance(delegate, job);
        } catch (NoSuchMethodException missingImpl) {
            method = receiver.getClass().getMethod(methodName, continuation);
            argument = delegate;
        }
        check();
        Object value = method.invoke(receiver, argument);
        if (value == type("cw1").getField("a").get(null)) value = waitFor(reply, timeout);
        if (type("ey9").isInstance(value)) value = field(value, "a");
        if (type("yx9").isInstance(value)) throw new IOException("Yahoo data unavailable");
        return value;
    }

    Object observedFrame(Object updater) throws Exception {
        // The native interactive radar path always requests the latest observation. The stock
        // home widget's d0 path may serve its one-minute cache on a rapid screen-off/on cycle.
        Object layers = await(field(updater, "d"), "b0");
        if (!type("yg9").isInstance(layers)) {
            throw new IOException("Missing radar observations");
        }
        Object frame = layers.getClass().getMethod("c", int.class).invoke(layers, 0);
        if (!type("xg9").isInstance(frame) || !field(frame, "b").equals(field(layers, "a"))) {
            throw new IOException("Missing radar frame at observation time");
        }
        return frame;
    }

    Bitmap snapshot(Object frame, RadarArea place, int width, int height, float ratio) throws Exception {
        Reply reply = new Reply();
        main.post(() -> {
            try {
                check();
                Class<?> sizeClass = type(MAP + "Size");
                Object size = sizeClass.getConstructor(float.class, float.class).newInstance((float) width, (float) height);
                Class<?> optionsBuilder = type(MAP + "MapSnapshotOptions$Builder");
                Object builder = optionsBuilder.getConstructor().newInstance();
                optionsBuilder.getMethod("size", sizeClass).invoke(builder, size);
                optionsBuilder.getMethod("pixelRatio", float.class).invoke(builder, ratio);
                Object options = optionsBuilder.getMethod("build").invoke(builder);
                Class<?> snapshotClass = type(MAP + "Snapshotter");
                // Yahoo's own radar snapshot (lc9.a) draws these overlays separately.
                // Keeping them out of the bitmap lets the widget provide a tappable source link.
                snapshotter = createWidgetSnapshotter(context, options);
                Object styleState = type("lc9").getConstructor(Context.class, type("xg9"), float.class).newInstance(context, frame, ratio);
                Object rainStyle = type("kc9").getConstructor(type("lc9")).newInstance(styleState);
                Class<?> styleListener = type(MAP + "SnapshotStyleListener");
                boolean[] layerInstalled = {false};
                Object verifiedStyle = proxy(styleListener, (name, args) -> {
                    if (stopped) return null;
                    if (name.equals("onDidFailLoadingStyle")) reply.complete(null, new IOException("Radar map load failed"));
                    if (name.equals("onDidFinishLoadingStyle")) {
                        try {
                            check();
                            Class<?> style = type(MAP + "Style");
                            styleListener.getMethod(name, style).invoke(rainStyle, args);
                            layerInstalled[0] = Boolean.TRUE.equals(style.getMethod("styleSourceExists", String.class).invoke(args[0], "RAIN_SOURCE"))
                                    && Boolean.TRUE.equals(style.getMethod("styleLayerExists", String.class).invoke(args[0], "RAIN_LAYER"));
                            if (!layerInstalled[0]) reply.complete(null, new IOException("Radar layer missing"));
                        } catch (Exception failure) {
                            reply.complete(null, failure);
                        }
                    }
                    return null;
                });
                snapshotClass.getMethod("setStyleListener", styleListener).invoke(snapshotter, verifiedStyle);
                Class<?> point = type("com.mapbox.geojson.Point");
                Object center = point.getMethod("fromLngLat", double.class, double.class).invoke(null, place.longitude, place.latitude);
                Class<?> cameraBuilder = type(MAP + "CameraOptions$Builder");
                Object camera = cameraBuilder.getConstructor().newInstance();
                cameraBuilder.getMethod("center", point).invoke(camera, center);
                cameraBuilder.getMethod("zoom", Double.class).invoke(camera, 9.0d);
                snapshotClass.getMethod("setCamera", type(MAP + "CameraOptions")).invoke(snapshotter, cameraBuilder.getMethod("build").invoke(camera));
                check();
                snapshotClass.getMethod("setStyleUri", String.class).invoke(snapshotter, DARK_STYLE);
                Class<?> resultType = type(MAP + "SnapshotResultCallback");
                Object result = proxy(resultType, (name, args) -> {
                    if (name.equals("onSnapshotResult")) {
                        if (layerInstalled[0] && args[0] instanceof Bitmap && args[1] == null) reply.complete(args[0], null);
                        else reply.complete(null, new IOException("Incomplete radar map"));
                    }
                    return null;
                });
                check();
                snapshotClass.getMethod("start", type(MAP + "SnapshotOverlayCallback"), resultType).invoke(snapshotter, null, result);
            } catch (Exception | LinkageError failure) {
                reply.complete(null, failure);
            }
        });
        return (Bitmap) waitFor(reply, 20000);
    }

    static Object createWidgetSnapshotter(Context context, Object options) throws Exception {
        Class<?> overlayType = type(MAP + "SnapshotOverlayOptions");
        Object overlay = overlayType.getConstructor(boolean.class, boolean.class).newInstance(false, false);
        return type(MAP + "Snapshotter").getConstructor(Context.class, type(MAP + "MapSnapshotOptions"), overlayType)
                .newInstance(context, options, overlay);
    }

    private interface Callback {
        Object run(String method, Object[] args) throws Throwable;
    }

    private static Object proxy(Class<?> api, Callback callback) {
        return Proxy.newProxyInstance(api.getClassLoader(), new Class<?>[]{api}, (object, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                switch (method.getName()) {
                    case "equals": return object == args[0];
                    case "hashCode": return System.identityHashCode(object);
                    default: return "Radar" + api.getSimpleName();
                }
            }
            return callback.run(method.getName(), args);
        });
    }

    private static final class Reply {
        final CountDownLatch ready = new CountDownLatch(1);
        Object value;
        Throwable failure;
        synchronized void complete(Object result, Throwable error) {
            if (ready.getCount() != 0) {
                value = result;
                failure = error;
                ready.countDown();
            }
        }
    }

    private Object waitFor(Reply reply, int timeout) throws Exception {
        long limit = Math.min(deadline, SystemClock.elapsedRealtime() + timeout);
        while (!reply.ready.await(150, TimeUnit.MILLISECONDS)) {
            check();
            if (SystemClock.elapsedRealtime() >= limit) throw new IOException("Radar request timed out");
        }
        check();
        if (reply.failure != null) throw new IOException("Radar request failed", reply.failure);
        return reply.value;
    }

    private static void cancelJob(Object job) {
        if (job == null) return;
        try {
            job.getClass().getMethod("a", CancellationException.class).invoke(job, new CancellationException());
        } catch (Exception ignored) { }
    }

    private synchronized void stop() {
        if (stopped) return;
        stopped = true;
        cancelJob(activeJob);
        Runnable clean = () -> {
            Object active = snapshotter;
            snapshotter = null;
            if (active == null) return;
            try { active.getClass().getMethod("cancel").invoke(active); } catch (Exception ignored) { }
            try { active.getClass().getMethod("destroy").invoke(active); } catch (Exception ignored) { }
        };
        if (Looper.myLooper() == main.getLooper()) clean.run();
        else main.post(clean);
    }

    @Override public void close() {
        signal.setOnCancelListener(null);
        stop();
    }
}

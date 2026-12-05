package app.hiro.copysms;

import android.app.Notification;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CountDownLatch;

/** Let Android's main thread keep delivering events while the initial parser settings load. */
public final class ColdNotification {
    private static final long WINDOW = 15_000L;
    private static final int LIMIT = 64;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final Map<NotificationListenerService, Batch> batches = new WeakHashMap<>();

    private ColdNotification() {}

    private static final class Stamp {
        final long posted, received;
        Stamp(long posted) {
            this.posted = posted;
            received = SystemClock.elapsedRealtime();
        }
    }

    private static final class Batch {
        final CountDownLatch gate;
        final WeakReference<NotificationListenerService> service;
        final LinkedHashMap<String, Stamp> keys = new LinkedHashMap<>();
        final Runnable expire = this::expire;
        boolean signaled;

        Batch(NotificationListenerService listener, CountDownLatch gate) {
            service = new WeakReference<>(listener);
            this.gate = gate;
        }

        void expire() {
            synchronized (ColdNotification.class) {
                NotificationListenerService listener = service.get();
                if (listener == null || batches.get(listener) != this) return;
                long now = SystemClock.elapsedRealtime();
                keys.values().removeIf(stamp -> now - stamp.received >= WINDOW);
                if (keys.isEmpty()) {
                    batches.remove(listener);
                } else {
                    long first = keys.values().iterator().next().received;
                    main.postDelayed(expire, Math.max(1, first + WINDOW - now));
                }
            }
        }

        void deliver() {
            NotificationListenerService listener = service.get();
            String[] wanted;
            synchronized (ColdNotification.class) {
                if (listener == null || batches.get(listener) != this) return;
                batches.remove(listener);
                main.removeCallbacks(expire);
                wanted = keys.keySet().toArray(new String[0]);
            }
            if (wanted.length == 0) return;
            StatusBarNotification[] active;
            try {
                if (!ListenerLifecycle.notificationAllowed(listener)) return;
                active = listener.getActiveNotifications(wanted);
            } catch (SecurityException | IllegalStateException disconnected) {
                return;
            }
            if (active == null) return;
            Map<String, StatusBarNotification> currentlyPosted = new LinkedHashMap<>();
            for (StatusBarNotification event : active) {
                if (event != null) currentlyPosted.put(event.getKey(), event);
            }
            // Replay in observed post order. A newer version processed on the warm path wins.
            for (String key : wanted) {
                Stamp stamp = keys.get(key);
                StatusBarNotification event = currentlyPosted.get(key);
                if (event != null && event.getPostTime() == stamp.posted &&
                        SystemClock.elapsedRealtime() - stamp.received < WINDOW) {
                    listener.onNotificationPosted(event);
                }
            }
        }
    }

    public static synchronized boolean defer(NotificationListenerService listener,
            StatusBarNotification event, CountDownLatch gate) {
        if (Build.VERSION.SDK_INT < 37) return false;
        if (event == null) return true;
        Batch batch = batches.get(listener);
        if (gate.getCount() == 0) {
            if (batch != null) batch.keys.remove(event.getKey());
            return false;
        }
        Notification notice = event.getNotification();
        if (notice == null || (notice.flags & (Notification.FLAG_FOREGROUND_SERVICE |
                Notification.FLAG_ONGOING_EVENT)) != 0) return true;
        if (batch == null || batch.gate != gate) {
            if (batch != null) main.removeCallbacks(batch.expire);
            batch = new Batch(listener, gate);
            batches.put(listener, batch);
            main.postDelayed(batch.expire, WINDOW);
        }
        batch.keys.remove(event.getKey());
        if (batch.keys.size() >= LIMIT) batch.keys.remove(batch.keys.keySet().iterator().next());
        batch.keys.put(event.getKey(), new Stamp(event.getPostTime()));
        return true;
    }

    /** Called after countDown in the existing settings collector, including repeated emissions. */
    public static synchronized void ready(CountDownLatch gate) {
        if (Build.VERSION.SDK_INT < 37) return;
        for (Batch batch : batches.values()) {
            if (batch.gate == gate && !batch.signaled) {
                batch.signaled = true;
                main.post(batch::deliver);
            }
        }
    }

    public static synchronized void disconnect(NotificationListenerService listener) {
        Batch batch = batches.remove(listener);
        if (batch != null) main.removeCallbacks(batch.expire);
    }
    public static synchronized void removed(NotificationListenerService listener, StatusBarNotification event) {
        if (Build.VERSION.SDK_INT < 37 || listener == null || event == null) return;
        Batch batch = batches.get(listener);
        if (batch == null) return;
        String key = event.getKey();
        Stamp stamp = batch.keys.get(key);
        if (stamp == null || stamp.posted > event.getPostTime()) return;
        batch.keys.remove(key);
        if (batch.keys.isEmpty()) {
            batches.remove(listener);
            main.removeCallbacks(batch.expire);
        }
    }

}

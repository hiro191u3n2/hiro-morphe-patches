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
    private static final int REVISIONS_PER_KEY = 8;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final Map<NotificationListenerService, Batch> batches = new WeakHashMap<>();

    private ColdNotification() {}

    private static final class Observed {
        // OS post time is wall-clock time. Callback ordering and clock corrections
        // cannot establish which revision is displayed. Keep only timestamps, and
        // use the OS's live record to decide once the parser settings are ready.
        final LinkedHashMap<Long, Long> arrivals = new LinkedHashMap<>();

        void note(long revision) {
            if (arrivals.containsKey(revision)) return;
            if (arrivals.size() == REVISIONS_PER_KEY) arrivals.remove(arrivals.keySet().iterator().next());
            arrivals.put(revision, SystemClock.elapsedRealtime());
        }

        boolean current(long revision, long now) {
            Long arrived = arrivals.get(revision);
            return arrived != null && now - arrived < WINDOW;
        }
    }

    private static final class Batch {
        final CountDownLatch gate;
        final WeakReference<NotificationListenerService> service;
        final LinkedHashMap<String, Observed> keys = new LinkedHashMap<>();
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
                for (Observed observed : keys.values())
                    observed.arrivals.values().removeIf(arrived -> now - arrived >= WINDOW);
                keys.values().removeIf(observed -> observed.arrivals.isEmpty());
                if (keys.isEmpty()) {
                    batches.remove(listener);
                } else {
                    long first = Long.MAX_VALUE;
                    for (Observed observed : keys.values())
                        first = Math.min(first, observed.arrivals.values().iterator().next());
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
            // Revalidate each queued key after the settings handoff, including callbacks
            // that arrived between countDown() and this main-thread task.
            for (String key : wanted) {
                StatusBarNotification event = currentlyPosted.get(key);
                if (event != null && keys.get(key).current(event.getPostTime(), SystemClock.elapsedRealtime())) {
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
        String key = event.getKey();
        Observed queued = batch != null && batch.gate == gate ? batch.keys.get(key) : null;
        if (gate.getCount() == 0 && queued == null) return false;
        Notification notice = event.getNotification();
        if (notice == null || (notice.flags & (Notification.FLAG_FOREGROUND_SERVICE |
                Notification.FLAG_ONGOING_EVENT)) != 0) return true;
        if (batch == null || batch.gate != gate) {
            if (batch != null) main.removeCallbacks(batch.expire);
            batch = new Batch(listener, gate);
            batches.put(listener, batch);
            main.postDelayed(batch.expire, WINDOW);
        }
        if (queued == null) {
            if (batch.keys.size() >= LIMIT) batch.keys.remove(batch.keys.keySet().iterator().next());
            queued = new Observed();
            batch.keys.put(key, queued);
        }
        queued.note(event.getPostTime());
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
        Observed observed = batch.keys.get(key);
        if (observed == null) return;
        long removedTime = event.getPostTime();
        if (observed.arrivals.remove(removedTime) == null) {
            // An unseen removal at or after the known posts invalidates those stamps.
            observed.arrivals.keySet().removeIf(revision -> revision <= removedTime);
        }
        if (observed.arrivals.isEmpty()) batch.keys.remove(key);
        if (batch.keys.isEmpty()) {
            batches.remove(listener);
            main.removeCallbacks(batch.expire);
        }
    }

}

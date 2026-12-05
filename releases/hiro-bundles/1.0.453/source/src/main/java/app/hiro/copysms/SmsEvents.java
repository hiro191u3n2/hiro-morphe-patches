package app.hiro.copysms;

import android.app.Notification;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;

/** Correlate the two independently delivered events. Only keep recent, in-process state. */
public final class SmsEvents {
    private static final long WINDOW_MS = 15000L;
    private static final int MAX_EVENTS = 24;
    private static final ArrayDeque<Message> messages = new ArrayDeque<>();
    private static final LinkedHashMap<String, Posted> posted = new LinkedHashMap<>();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final ThreadLocal<Boolean> replay = new ThreadLocal<>();
    private static final Runnable cleanup = () -> expire();

    private SmsEvents() {}

    private static final class Message {
        final String sender, body, code;
        final long when;
        Message(String sender, String body, String code, long now) {
            this.sender = sender;
            this.body = body;
            this.code = code;
            this.when = now;
        }
    }

    private static final class Posted {
        final long when, postTime;
        final String key;
        final WeakReference<NotificationListenerService> service;
        Posted(NotificationListenerService listener, StatusBarNotification n, long now) {
            this.when = now;
            postTime = n.getPostTime();
            key = n.getKey();
            service = new WeakReference<>(listener);
        }
    }

    public static boolean replaying() { return Boolean.TRUE.equals(replay.get()); }

    private static void prune(long now) {
        while (!messages.isEmpty() && now - messages.peek().when >= WINDOW_MS) messages.remove();
        Iterator<Posted> entries = posted.values().iterator();
        while (entries.hasNext()) {
            Posted p = entries.next();
            if (now - p.when >= WINDOW_MS || p.service.get() == null) entries.remove();
        }
    }

    // Arrange exactly one expiry callback. No message text is retained in a queued Runnable.
    private static synchronized void expire() {
        long now = SystemClock.elapsedRealtime();
        prune(now);
        main.removeCallbacks(cleanup);
        long first = Long.MAX_VALUE;
        if (!messages.isEmpty()) first = messages.peek().when;
        for (Posted p : posted.values()) first = Math.min(first, p.when);
        if (first != Long.MAX_VALUE) main.postDelayed(cleanup, Math.max(1, first + WINDOW_MS - now));
    }

    public static void accepted(String sender, String body, String code) {
        if (Build.VERSION.SDK_INT < 37 || body == null || body.isEmpty() || code == null || code.isEmpty()) return;
        synchronized (SmsEvents.class) {
            long now = SystemClock.elapsedRealtime();
            prune(now);
            if (messages.size() >= MAX_EVENTS) messages.remove();
            messages.add(new Message(sender, body, code, now));
            expire();
            if (posted.isEmpty()) return;
        }
        // Re-read only keys already delivered by Android and still active.
        main.removeCallbacks(recheck);
        main.post(recheck);
    }

    private static final Runnable recheck = () -> {
        List<Posted> snapshot;
        synchronized (SmsEvents.class) {
            prune(SystemClock.elapsedRealtime());
            if (messages.isEmpty()) return;
            snapshot = new ArrayList<>(posted.values());
        }
        for (Posted p : snapshot) {
            NotificationListenerService listener = p.service.get();
            if (listener == null) continue;
            try {
                StatusBarNotification[] live = listener.getActiveNotifications(new String[]{p.key});
                if (live == null) continue;
                for (StatusBarNotification n : live) {
                    if (n == null || !p.key.equals(n.getKey()) || p.postTime != n.getPostTime()) continue;
                    replay.set(true);
                    try {
                        listener.onNotificationPosted(n);
                    } finally {
                        replay.remove();
                    }
                }
            } catch (SecurityException accessRevoked) {
                // Android revoked notification access or disconnected this service.
            }
        }
    };

    public static boolean match(NotificationListenerService listener, StatusBarNotification n) {
        if (!SmsNotificationActions.fromDefaultSmsApp(listener, n)) return false;
        Notification notice = n.getNotification();
        if (notice == null || (notice.flags & (Notification.FLAG_GROUP_SUMMARY |
                Notification.FLAG_ONGOING_EVENT | Notification.FLAG_FOREGROUND_SERVICE)) != 0) return false;
        synchronized (SmsEvents.class) {
            long now = SystemClock.elapsedRealtime();
            prune(now);
            Message match = null;
            for (Message message : messages) {
                if (!SmsMatch.matches(n, message.sender, message.body, message.code)) continue;
                if (match != null) return false;
                match = message;
            }
            if (match != null) {
                messages.remove(match);
                posted.remove(n.getKey());
                return true;
            }
            if (!replaying()) {
                posted.remove(n.getKey());
                if (posted.size() >= MAX_EVENTS) posted.remove(posted.keySet().iterator().next());
                posted.put(n.getKey(), new Posted(listener, n, now));
                expire();
            }
            return false;
        }
    }
}

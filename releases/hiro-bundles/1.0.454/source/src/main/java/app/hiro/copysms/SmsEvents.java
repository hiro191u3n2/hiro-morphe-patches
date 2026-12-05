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
    private static final long READ_ACTION_GRACE_MS = 1500L;
    private static final int MAX_EVENTS = 24;
    private static final ArrayDeque<Message> messages = new ArrayDeque<>();
    private static final LinkedHashMap<String, Posted> posted = new LinkedHashMap<>();
    private static final LinkedHashMap<String, Claim> claims = new LinkedHashMap<>();
    private static long nextClaimId;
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

    private static final class Claim {
        final Message message;
        final long deadline;
        final WeakReference<NotificationListenerService> owner;
        final long id;
        boolean retry, timerScheduled, readSent;

        Claim(Message message, NotificationListenerService service, long now) {
            this.message = message;
            id = ++nextClaimId;
            deadline = now + READ_ACTION_GRACE_MS;
            owner = new WeakReference<>(service);
        }
    }

    public static boolean replaying() { return Boolean.TRUE.equals(replay.get()); }

    private static void prune(long now) {
        while (!messages.isEmpty() && now - messages.peek().when >= WINDOW_MS) messages.remove();
        Iterator<Claim> active = claims.values().iterator();
        while (active.hasNext()) {
            Claim c = active.next();
            if (now - c.message.when >= WINDOW_MS || c.owner.get() == null) active.remove();
        }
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
        for (Claim c : claims.values()) first = Math.min(first, c.message.when);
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
            Claim prior = claims.get(n.getKey());
            if (prior != null && prior.owner.get() == listener &&
                    SmsMatch.matches(n, prior.message.sender, prior.message.body, prior.message.code)) {
                if (!prior.retry) return false;
                prior.retry = false;
                return true;
            }
            // Keep an earlier claim for its key until expiry/replacement. Older callbacks can
            // still arrive out of sequence and must not invalidate a newer pending revision.
            Message match = null;
            for (Message message : messages) {
                if (!SmsMatch.matches(n, message.sender, message.body, message.code)) continue;
                if (match != null) return false;
                match = message;
            }
            if (match != null) {
                messages.remove(match);
                posted.remove(n.getKey());
                if (claims.size() >= MAX_EVENTS && !claims.containsKey(n.getKey())) {
                    claims.remove(claims.keySet().iterator().next());
                }
                claims.put(n.getKey(), new Claim(match, listener, now));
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

    // Called only after the app's ignored-notification lookup and current switch checks.
    public static void apply(NotificationListenerService service, StatusBarNotification postedNotice,
                             boolean wantRead, boolean wantDismiss) {
        String key = postedNotice.getKey();
        Claim claim;
        synchronized (SmsEvents.class) {
            prune(SystemClock.elapsedRealtime());
            claim = claims.get(key);
            if (claim == null || claim.owner.get() != service) return;
        }
        StatusBarNotification current = active(service, key);
        if (!sameRevision(postedNotice, current) || !matches(service, current, claim.message)) {
            retryOnRevision(key, claim);
            return;
        }
        boolean read = claim.readSent;
        if (wantRead && !read) {
            read = ReadAction.sendRead(service, current.getNotification());
            claim.readSent = read;
        }
        long remaining = claim.deadline - SystemClock.elapsedRealtime();
        if (wantRead && !read && (!wantDismiss || remaining > 0)) {
            synchronized (SmsEvents.class) {
                if (claims.get(key) != claim) return;
                claim.retry = true;
                if (wantDismiss && !claim.timerScheduled) {
                    claim.timerScheduled = true;
                    // Only the OS key and a unique identity are retained by this short timer.
                    // The callback uses live extras, app settings, and ignored-sender rules.
                    long token = claim.id;
                    main.postDelayed(() -> resume(key, token), Math.max(1, remaining));
                }
            }
            return;
        }
        if (wantDismiss) {
            // A mark-as-read PendingIntent can update or remove the conversation immediately.
            // Never cancel a replacement notification carrying a newer message.
            StatusBarNotification latest = active(service, key);
            if (latest != null && !sameRevision(current,latest)) {
                retryOnRevision(key,claim);
                return;
            }
            if (sameRevision(current, latest) && matches(service, latest, claim.message)) {
                try {
                    service.cancelNotification(key);
                } catch (SecurityException accessRevoked) {
                    // Do not act after losing notification access.
                }
            }
        }
        synchronized (SmsEvents.class) {
            if (claims.get(key) == claim) claims.remove(key);
        }
    }

    private static synchronized void retryOnRevision(String key, Claim claim) {
        if (claims.get(key) == claim) claim.retry = true;
    }

    private static void resume(String key, long token) {
        Claim claim;
        synchronized (SmsEvents.class) {
            prune(SystemClock.elapsedRealtime());
            claim = claims.get(key);
            if (claim == null || claim.id != token || !claim.retry) return;
        }
        NotificationListenerService service = claim.owner.get();
        if (service == null) return;
        StatusBarNotification current = active(service,key);
        if (!matches(service, current, claim.message)) return;
        replay.set(true);
        try {
            service.onNotificationPosted(current);
        } finally {
            replay.remove();
        }
    }

    private static StatusBarNotification active(NotificationListenerService service, String key) {
        try {
            StatusBarNotification[] entries = service.getActiveNotifications(new String[]{key});
            if (entries != null) for (StatusBarNotification entry : entries) {
                if (entry != null && key.equals(entry.getKey())) return entry;
            }
        } catch (SecurityException | IllegalStateException disconnected) {
            // The platform can disconnect the listener between delivery and action.
        }
        return null;
    }

    private static boolean matches(NotificationListenerService service, StatusBarNotification n, Message message) {
        if (!SmsNotificationActions.fromDefaultSmsApp(service,n)) return false;
        Notification notice = n.getNotification();
        return notice != null && (notice.flags & (Notification.FLAG_GROUP_SUMMARY |
            Notification.FLAG_ONGOING_EVENT | Notification.FLAG_FOREGROUND_SERVICE)) == 0
            && SmsMatch.matches(n, message.sender, message.body, message.code);
    }

    private static boolean sameRevision(StatusBarNotification a, StatusBarNotification b) {
        return a != null && b != null && a.getKey().equals(b.getKey()) &&
            a.getPostTime() == b.getPostTime();
    }
}

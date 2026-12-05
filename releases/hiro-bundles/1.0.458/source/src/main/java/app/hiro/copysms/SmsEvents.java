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
import java.util.Objects;
import java.util.Arrays;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;

/** Correlate the two independently delivered events. Only keep recent, in-process state. */
public final class SmsEvents {
    private static final long WINDOW_MS = 15000L;
    private static final long READ_ACTION_GRACE_MS = 1500L;
    private static final int MAX_EVENTS = 24;
    private static final ArrayDeque<Message> messages = new ArrayDeque<>();
    private static final LinkedHashMap<String, Posted> posted = new LinkedHashMap<>();
    private static final LinkedHashMap<String, Claim> claims = new LinkedHashMap<>();
    private static final LinkedHashMap<String, Handled> handled = new LinkedHashMap<>();
    private static long nextClaimId;
    private static final byte[] PROCESS_SALT = new byte[32];
    static { new SecureRandom().nextBytes(PROCESS_SALT); }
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

        // The short-lived duplicate cache must not retain a raw SMS, phone number
        // or a reversible hash of a small numeric code. Fingerprint all three together
        // with a fresh per-process salt. Compute only on successful or competing matches.
        byte[] fingerprint;
        byte[] fingerprint() {
            if (fingerprint == null) fingerprint = digest(sender, body, code);
            return fingerprint;
        }

        boolean sameDeliveryContent(Message other) {
            return Objects.equals(sender, other.sender) && body.equals(other.body) && code.equals(other.code);
        }
    }

    private static byte[] digest(String... fields) {
        try {
            MessageDigest hash = MessageDigest.getInstance("SHA-256");
            hash.update(PROCESS_SALT);
            for (String field : fields) {
                byte[] bytes = field == null ? new byte[0] : field.getBytes(StandardCharsets.UTF_8);
                // Lengths delimit even app-supplied strings containing NUL.
                hash.update((byte)(bytes.length >>> 24));
                hash.update((byte)(bytes.length >>> 16));
                hash.update((byte)(bytes.length >>> 8));
                hash.update((byte)bytes.length);
                hash.update(bytes);
            }
            return hash.digest();
        } catch (NoSuchAlgorithmException unavailable) {
            throw new AssertionError(unavailable);
        }
    }

    // Used only to reject a replay, never as positive evidence for an action. No message
    // text or code is retained after completion. A different body at the same key and
    // millisecond still represents a new event.
    private static final class Handled {
        final long when, postTime;
        final byte[] fingerprint, visibleFingerprint;
        final WeakReference<NotificationListenerService> owner;

        Handled(NotificationListenerService listener, long revision, Message message, SmsMatch.Visible card, long now) {
            when = now;
            postTime = revision;
            fingerprint = message.fingerprint();
            visibleFingerprint = card == null ? null : digest(card.title, card.telephone, card.text);
            owner = new WeakReference<>(listener);
        }

        boolean repeatsCard(NotificationListenerService source, long revision, SmsMatch.Visible card) {
            return owner.get() == source && postTime == revision && card != null && visibleFingerprint != null
                    && Arrays.equals(visibleFingerprint, digest(card.title, card.telephone, card.text));
        }

        boolean repeats(NotificationListenerService source, long revision, Message candidate) {
            return owner.get() == source && postTime == revision &&
                    Arrays.equals(fingerprint, candidate.fingerprint());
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
        final long matchedAt, deadline;
        final WeakReference<NotificationListenerService> owner;
        final long id;
        long postTime;
        boolean retry, timerScheduled, readSent, verified;

        Claim(Message message, NotificationListenerService service, long revision, long now) {
            this.message = message;
            this.postTime = revision;
            id = ++nextClaimId;
            matchedAt = now;
            deadline = now + READ_ACTION_GRACE_MS;
            owner = new WeakReference<>(service);
        }
    }

    public static boolean replaying() { return Boolean.TRUE.equals(replay.get()); }

    private static void prune(long now) {
        messages.removeIf(message -> now - message.when >= WINDOW_MS);
        Iterator<Handled> done = handled.values().iterator();
        while (done.hasNext()) {
            Handled h = done.next();
            if (now - h.when >= WINDOW_MS || h.owner.get() == null) done.remove();
        }
        Iterator<Claim> active = claims.values().iterator();
        while (active.hasNext()) {
            Claim c = active.next();
            // Once paired, only this same service and exact notification key can finish it.
            // The earlier SMS arrival must not cut short the read-action grace on a late match.
            if (now - c.matchedAt >= WINDOW_MS || c.owner.get() == null) active.remove();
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
        for (Message m : messages) first = Math.min(first, m.when);
        for (Handled h : handled.values()) first = Math.min(first, h.when);
        for (Claim c : claims.values()) first = Math.min(first, c.matchedAt);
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
            StatusBarNotification n = active(listener,p.key);
            if (n == null || p.postTime != n.getPostTime()) continue;
            replay.set(true);
            try {
                listener.onNotificationPosted(n);
            } catch (SecurityException accessRevoked) {
                // Android can revoke access after the active-key lookup.
            } finally {
                replay.remove();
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
            String key = n.getKey();
            long revision = n.getPostTime();
            Claim prior = claims.get(key);
            Handled complete = handled.get(key);
            Posted observation = posted.get(key);
            // Android may deliver an older callback after a newer revision was already
            // claimed or handled. It must not steal another accepted SMS from a new key.
            if ((observation != null && observation.service.get() == listener && revision < observation.postTime) ||
                    (prior != null && prior.owner.get() == listener && revision < prior.postTime) ||
                    (complete != null && complete.owner.get() == listener && revision < complete.postTime)) {
                return false;
            }
            SmsMatch.Visible card = null;
            if (!messages.isEmpty() || (prior != null && prior.owner.get() == listener)) {
                // An unchanged card is a replay even if a different SMS shares its short
                // preview. Read public content only when a delivered SMS needs matching.
                card = SmsMatch.current(n);
                if (card == null || (complete != null && complete.repeatsCard(listener, revision, card))) return false;
            }
            Message match = null;
            int best = 0;
            boolean ambiguous = false;
            if (prior != null && prior.owner.get() == listener) {
                Message pending = prior.message;
                best = SmsMatch.strength(card, pending.sender, pending.body, pending.code);
                if (best > 0) match = pending;
            }
            for (Message candidate : messages) {
                if (complete != null && complete.repeats(listener, revision, candidate)) continue;
                int evidence = SmsMatch.strength(card, candidate.sender, candidate.body, candidate.code);
                if (evidence == 0) continue;
                if (evidence > best) {
                    match = candidate;
                    best = evidence;
                    ambiguous = false;
                } else if (evidence == best && !candidate.sameDeliveryContent(match)) {
                    ambiguous = true;
                }
            }
            if (ambiguous) return false;
            if (prior != null && match == prior.message) {
                if (!prior.retry || revision < prior.postTime) return false;
                prior.postTime = revision;
                prior.retry = false;
                return true;
            }
            if (match != null) {
                messages.remove(match);
                posted.remove(n.getKey());
                if (claims.size() >= MAX_EVENTS && !claims.containsKey(n.getKey())) {
                    claims.remove(claims.keySet().iterator().next());
                }
                claims.put(n.getKey(), new Claim(match, listener, revision, now));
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

    // A plausible match is reserved until the application's per-app/tag/id rules complete.
    // If that notification is ignored, make the unconsumed SMS available to another key
    // only for the time remaining in its original pairing window.
    public static synchronized void ignored(NotificationListenerService service, StatusBarNotification notice) {
        if (Build.VERSION.SDK_INT < 37 || notice == null) return;
        String key = notice.getKey();
        Claim candidate = claims.get(key);
        if (candidate == null || candidate.owner.get() != service || candidate.postTime != notice.getPostTime()) return;
        release(key, candidate);
    }

    private static void release(String key, Claim candidate) {
        claims.remove(key);
        long now = SystemClock.elapsedRealtime();
        prune(now);
        if (!candidate.readSent && now - candidate.message.when < WINDOW_MS && messages.size() < MAX_EVENTS) {
            messages.addLast(candidate.message);
        }
        expire();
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
        if (currentSettings(service) == 0) {
            discard(key, claim);
            return;
        }
        StatusBarNotification current = active(service, key);
        if (!sameRevision(postedNotice, current) || !matches(service, current, claim.message)) {
            synchronized (SmsEvents.class) {
                if (claims.get(key) == claim) {
                    // A callback that never matched the live card cannot consume the
                    // SMS. A previously verified claim stays bound to its original key.
                    if (claim.verified) claim.retry = true;
                    else release(key, claim);
                }
            }
            return;
        }
        synchronized (SmsEvents.class) {
            if (claims.get(key) != claim) return;
            claim.verified = true;
        }
        // The active-record and default-package lookups cross process boundaries.
        // A preference may have changed since the ignored-rule lookup completed.
        int allowed = currentSettings(service);
        wantRead &= (allowed & SmsActionSettings.READ) != 0;
        wantDismiss &= (allowed & SmsActionSettings.DISMISS) != 0;
        boolean read = claim.readSent;
        if (wantRead && !read) {
            read = ReadAction.sendSmsRead(service, current.getNotification(), () -> {
                StatusBarNotification live = active(service, key);
                if (!sameRevision(current, live) || !matches(service, live, claim.message)) return null;
                return live.getNotification();
            });
            claim.readSent = read;
            if (!read) {
                int live = currentSettings(service);
                wantRead &= (live & SmsActionSettings.READ) != 0;
                wantDismiss &= (live & SmsActionSettings.DISMISS) != 0;
            }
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
            if (sameRevision(current, latest) && matches(service, latest, claim.message)
                    && (currentSettings(service) & SmsActionSettings.DISMISS) != 0) {
                try {
                    service.cancelNotification(key);
                } catch (IllegalStateException disconnected) {
                    // Retry only on another validated callback for the same SMS. The
                    // disconnect callback discards this claim if the connection ends.
                    retryOnRevision(key,claim);
                    return;
                } catch (SecurityException accessRevoked) {
                    // Do not act after losing notification access.
                }
            }
        }
        synchronized (SmsEvents.class) {
            if (claims.get(key) == claim) {
                claims.remove(key);
                if (read || wantDismiss) {
                    handled.remove(key);
                    if (handled.size() >= MAX_EVENTS) handled.remove(handled.keySet().iterator().next());
                    handled.put(key, new Handled(service, current.getPostTime(), claim.message, SmsMatch.current(current), SystemClock.elapsedRealtime()));
                    expire();
                }
            }
        }
    }

    static int currentSettings(NotificationListenerService service) {
        return service instanceof SmsActionSettings ? ((SmsActionSettings)service).smsActionFlags() : 0;
    }

    private static synchronized void discard(String key, Claim claim) {
        if (claims.get(key) == claim) claims.remove(key);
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
        if (currentSettings(service) == 0) {
            discard(key, claim);
            return;
        }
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
    /** Drop only the incarnation and listener identified by Android's removal callback. */
    public static synchronized void removed(NotificationListenerService service, StatusBarNotification event) {
        if (Build.VERSION.SDK_INT < 37 || service == null || event == null) return;
        String key = event.getKey();
        long removedTime = event.getPostTime();
        Posted p = posted.get(key);
        if (p != null && p.service.get() == service && p.postTime <= removedTime) posted.remove(key);
        Claim c = claims.get(key);
        if (c != null && c.owner.get() == service && c.postTime <= removedTime) claims.remove(key);
        // Keep completed revisions until expiry: an old posted callback must not consume another SMS.
    }

    public static synchronized void disconnected(NotificationListenerService service) {
        if (Build.VERSION.SDK_INT < 37 || service == null) return;
        posted.values().removeIf(p -> p.service.get() == service);
        claims.values().removeIf(c -> c.owner.get() == service);
        handled.values().removeIf(h -> h.owner.get() == service);
        expire();
    }
}

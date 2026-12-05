package app.hiro.copysms;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import java.util.Map;

/** Order only the transient UI. History and caller-selected broadcasts keep every valid detection. */
public final class CopyOrder {
    private static final String ORDER = "hiro.display.order";
    private static final String FILE = "hiro_display_order";
    private static final String RESERVED = "reserved";
    private static final String POSTED = "posted";
    private static final ThreadLocal<Boolean> pendingPost = new ThreadLocal<>();
    private static final String COPIED = "copied";
    private static final String HANDLED = "handled";
    private static Context owner;
    private static long next, reserved, handled, copied, posted;

    private CopyOrder() {}

    private static void bind(Context context) {
        Context app = context.getApplicationContext();
        if (app == null) app = context;
        if (app == owner) return;
        owner = app;
        next = reserved = handled = copied = posted = 0;
    }

    private static long read(Context context, String key, long memory) {
        try {
            SharedPreferences p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
            long number = p.getLong(key, 0);
            if (number > memory && number < Long.MAX_VALUE - Integer.MAX_VALUE - 64L) return number;
        } catch (RuntimeException unavailable) {
            // Private preferences may be unavailable during restart, or contain an obsolete value.
        }
        return memory;
    }

    private static void save(Context context, String key, long number) {
        try {
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putLong(key,number).commit();
        } catch (RuntimeException unavailable) {
            // Keep the current process usable when Android cannot persist its metadata.
        }
    }

    // The supported app runs its notification listener, SMS receiver and workers in one process.
    // Reserve a block durably before issuing its first number. A process restart skips unused slots.
    static synchronized long reserve(Context context, int count) {
        bind(context);
        if (reserved - next < count) {
            long start = Math.max(System.currentTimeMillis(), read(context, RESERVED, reserved));
            reserved = start + Math.max(64, count);
            save(context, RESERVED, reserved);
            next = start;
        }
        long first = next + 1;
        next += count;
        return first;
    }

    public static void fit(Map<String,Object> values, Context context) {
        fit(values, context, null);
    }

    public static void fit(Map<String,Object> values, Context context, n.f3 extractor) {
        long number = Boolean.TRUE.equals(values.get("is_sms")) ? ColdSms.nextReservedOrder() : 0;
        if (number == 0) number = reserve(context, 1);
        values.put(ORDER, Long.toString(number));
        WorkInput.fit(values, extractor);
    }

    private static long order(b6.y worker) {
        String value = worker.b.b.a(ORDER);
        if (value != null) {
            try {
                long parsed=Long.parseLong(value);
                if (parsed > 0) return parsed;
            } catch (NumberFormatException malformed) {
                // Already queued rows from an older app have no usable stamp.
            }
        }
        return 0;
    }

    public static synchronized void arrived(b6.y worker) {
        bind(worker.a);
        long number = order(worker);
        handled = read(worker.a, HANDLED, handled);
        if (number > handled) {
            handled = number;
            save(worker.a, HANDLED, handled);
        }
    }

    private static boolean current(b6.y worker) {
        bind(worker.a);
        handled = read(worker.a, HANDLED, handled);
        return order(worker) >= handled;
    }

    public static synchronized boolean copy(b6.y worker, String code, boolean sensitive, boolean confirm) {
        if (!current(worker)) return false;
        long number = order(worker);
        copied = read(worker.a, COPIED, copied);
        // WorkManager can retry after process death. A successful earlier write must not replace
        // text the user copied manually between attempts; a failed write remains retryable.
        if (number > 0 && copied == number) return true;
        boolean success = ClipboardWrite.write(worker.a, code, sensitive, confirm);
        if (success && number > 0) {
            copied = number;
            save(worker.a, COPIED, number);
        }
        return success;
    }

    public static synchronized void notify(b6.y worker, Bundle info, String code, boolean copied) {
        if (!current(worker)) return;
        long number = order(worker);
        posted = read(worker.a, POSTED, posted);
        if (number > 0 && number == posted) return;
        pendingPost.set(false);
        try {
            c6.y.Q(worker.a, info, code, copied);
            if (number > 0 && Boolean.TRUE.equals(pendingPost.get())) {
                posted = number;
                save(worker.a, POSTED, number);
            }
        } finally {
            pendingPost.remove();
        }
    }

    // A manual tap can refresh the same notification on another thread. Only acknowledge
    // the notification synchronously submitted from the current worker's call.
    public static void notificationSubmitted() {
        if (pendingPost.get() != null) pendingPost.set(true);
    }

    public static void toast(b6.y worker, Handler handler, Runnable toast) {
        // The main-loop callback may run after a subsequent worker has already displayed its result.
        handler.post(() -> {
            synchronized (CopyOrder.class) {
                if (current(worker)) toast.run();
            }
        });
    }
}

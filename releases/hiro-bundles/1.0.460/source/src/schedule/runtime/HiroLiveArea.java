import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import java.util.concurrent.CancellationException;

/** Catch up a missed native 30-minute location preparation when a current-area LiveWidget next runs. */
public final class HiroLiveArea {
    private static final String DUE = "locationDue", LAST = "locationAttempt", CATCHUP = "locationCatchup";
    private static final String PENDING = "locationPending";
    private static final long PERIOD = 30 * 60_000L, INTERRUPTED_DELAY = 2 * 60_000L;
    private static long running = -1;
    private HiroLiveArea() {}

    static synchronized void skipped(Context context) {
        SharedPreferences p = HiroLiveSchedule.preferences(context);
        if (!p.getBoolean(DUE, false)) p.edit().putBoolean(DUE, true).apply();
    }

    /** A normal shared pass is allowed for all genuine sibling widgets. */
    static synchronized boolean catchupRecent(Context context) {
        SharedPreferences p = HiroLiveSchedule.preferences(context);
        long now = SystemClock.elapsedRealtime();
        return recent(p.getLong(CATCHUP, -1), now, PERIOD) || pending(p, now);
    }

    public static boolean sharedPermitted(Context context) {
        return yb6.a(context);
    }

    public static boolean freshPermitted(Context context, t0d frame) {
        return (!(frame.getCompletion() instanceof p66) || HiroLiveSchedule.interactive(context)) && yb6.a(context);
    }

    public static boolean freshGeocode(cu1 nativeFrame) {
        au1 parent = nativeFrame.getCompletion();
        if (!(parent instanceof t0d) || !(((t0d) parent).getCompletion() instanceof p66)) return true;
        return HiroLiveSchedule.interactive((Context) ((t0d) parent).b.a);
    }

    private static boolean recent(long previous, long now, long window) {
        return previous >= 0 && previous <= now && now - previous < window;
    }

    private static boolean pending(SharedPreferences p, long now) {
        long at = p.getLong(PENDING, -1);
        // A killed process cannot finish its old coroutine. Leave a short durable cooldown
        // for that attempt; a coroutine still running in this process keeps its regular window.
        return recent(at, now, at == running ? PERIOD : INTERRUPTED_DELAY);
    }

    private static synchronized long claim(Context context) {
        SharedPreferences p = HiroLiveSchedule.preferences(context);
        long now = SystemClock.elapsedRealtime();
        long previous = p.getLong(LAST, -1);
        // Doze can defer the shared worker itself, leaving no explicit "skipped" event.
        // An already tracked current area is also due once its native 30-minute window passes.
        if ((!p.getBoolean(DUE, false) && previous < 0) || recent(previous, now, PERIOD) || pending(p, now) ||
                !HiroLiveSchedule.interactive(context) || !yb6.a(context)) return -1;
        return begin(p, now);
    }

    private static synchronized long begin(SharedPreferences p, long now) {
        p.edit().putLong(PENDING, now).putBoolean(DUE, true).apply();
        running = now;
        return now;
    }

    private static synchronized long claimShared(Context context) {
        boolean lit = HiroLiveSchedule.interactive(context);
        // A scheduled current-widget lookup may claim or finish between the shared
        // worker's preflight and this dispatch on a different WorkManager thread.
        if ((!lit || catchupRecent(context)) && !HiroSharedWidgetLocation.others(context)) {
            if (!lit) skipped(context);
            return -1;
        }
        return begin(HiroLiveSchedule.preferences(context), SystemClock.elapsedRealtime());
    }

    static synchronized void reset(SharedPreferences.Editor edit) {
        running = -1;
        edit.remove(DUE).remove(LAST).remove(CATCHUP).remove(PENDING);
    }

    /** Only the successful cached return in r99.m. Fresh lookup and fixed municipality paths stay native. */
    public static Object cached(b10 cached, r99 resolver, cu1 cacheFrame) {
        au1 destination = cacheFrame.getCompletion();
        if (!(destination instanceof p66)) return cached;
        Context context = (Context) resolver.a;
        long claimed = claim(context);
        if (claimed < 0) return cached;
        Result result = new Result(destination, context, cached, claimed);
        try {
            kv9 original = (kv9) ((pt2) resolver.c).get();
            // These are the same injected location, geocoder and area-store dependencies
            // used by the app's shared widget preparer. It saves a successful new JIS itself.
            Object raw = new iv9(original.a, original.b, original.c).a(result);
            return raw == cw1.a ? raw : result.finish(raw);
        } catch (CancellationException cancelled) {
            result.interrupt();
            throw cancelled;
        } catch (RuntimeException unavailable) {
            return result.finish(null);
        }
    }

    /** The shared worker's frame expects the native boxed result on resume. Preserve it,
     * including cancellation, while checking sibling membership if the display goes dark. */
    public static Object shared(iv9 locator, cu1 caller, Context context) {
        long claimed = claimShared(context);
        if (claimed < 0) return null;
        Result observed = new Result(caller, context, null, claimed);
        try {
            Object raw = locator.a(observed);
            return raw == cw1.a ? raw : observed.finish(raw);
        } catch (RuntimeException failure) {
            if (failure instanceof CancellationException) observed.interrupt();
            else observed.finish(null);
            throw failure;
        }
    }

    /** A live widget without any valid cached area uses the stock fresh lookup. Count its
     * successful result so a second configured current-area widget reuses it immediately. */
    public static b10 resolvedFresh(x44 location, t0d frame) {
        if (location == null && frame.getCompletion() instanceof p66) return null;
        b10 area = lyb.j0(location);
        if (area != null && frame.getCompletion() instanceof p66) {
            synchronized (HiroLiveArea.class) {
                long now = SystemClock.elapsedRealtime();
                HiroLiveSchedule.preferences((Context) frame.b.a).edit()
                        .putLong(LAST, now).putLong(CATCHUP, now).remove(DUE).remove(PENDING).apply();
                running = -1;
            }
        }
        return area;
    }

    /** The location fix may have suspended. Check the panel again before starting its geocoder. */
    public static boolean mayGeocode(cu1 nativeFrame) {
        au1 destination = nativeFrame.getCompletion();
        if (!(destination instanceof Result)) return true;
        Result result = (Result) destination;
        if (HiroLiveSchedule.interactive(result.context) ||
                (result.cached == null && HiroSharedWidgetLocation.others(result.context))) return true;
        result.interrupt();
        return false;
    }

    // A cached lookup may itself have suspended. Its caller is the live resolver's coroutine.
    // Resume that caller directly after the location operation instead of re-entering the cached branch.
    private static final class Result extends cu1 {
        final Context context;
        final b10 cached;
        final long claimed;
        Result(au1 destination, Context context, b10 cached, long claimed) {
            super(destination);
            this.context = context;
            this.cached = cached;
            this.claimed = claimed;
        }
        @Override public Object invokeSuspend(Object resumed) {
            Object result = finish(resumed instanceof ey9 ? ((ey9) resumed).a : resumed);
            return cached == null ? resumed : result;
        }
        private void interrupt() {
            synchronized (HiroLiveArea.class) {
                if (running == claimed) running = -1;
            }
        }
        Object finish(Object raw) {
            if (raw instanceof yx9 && ((yx9) raw).a instanceof CancellationException) {
                interrupt();
                if (cached == null) return raw;
                throw (CancellationException) ((yx9) raw).a;
            }
            boolean shared = cached == null;
            b10 area = !shared && raw instanceof x44 ? lyb.j0((x44) raw) : null;
            boolean fixed = area != null || (shared && raw instanceof x44);
            synchronized (HiroLiveArea.class) {
                SharedPreferences p = HiroLiveSchedule.preferences(context);
                if (running == claimed && p.getLong(PENDING, -1) == claimed) {
                    running = -1;
                    if (fixed || HiroLiveSchedule.interactive(context) ||
                            (shared && HiroSharedWidgetLocation.others(context))) {
                        SharedPreferences.Editor edit = p.edit().remove(PENDING)
                                .putLong(LAST, claimed).putLong(CATCHUP, claimed);
                        if (fixed) edit.remove(DUE);
                        edit.apply();
                    }
                }
            }
            if (shared) return raw;
            return area == null ? cached : area;
        }
    }
}

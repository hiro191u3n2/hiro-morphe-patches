import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import java.util.concurrent.CancellationException;

/** Catch up a missed native 30-minute location preparation when a current-area LiveWidget next runs. */
public final class HiroLiveArea {
    private static final String DUE = "locationDue", LAST = "locationAttempt", CATCHUP = "locationCatchup";
    private static final long PERIOD = 30 * 60_000L;
    private HiroLiveArea() {}

    static synchronized void skipped(Context context) {
        SharedPreferences p = HiroLiveSchedule.preferences(context);
        if (!p.getBoolean(DUE, false)) p.edit().putBoolean(DUE, true).apply();
    }

    /** A normal shared pass is allowed for all genuine sibling widgets. */
    static synchronized boolean catchupRecent(Context context) {
        return recent(HiroLiveSchedule.preferences(context).getLong(CATCHUP, -1), SystemClock.elapsedRealtime());
    }

    public static synchronized boolean sharedPermitted(Context context) {
        if (!yb6.a(context)) return false;
        HiroLiveSchedule.preferences(context).edit().putLong(LAST, SystemClock.elapsedRealtime()).remove(DUE).apply();
        return true;
    }

    private static boolean recent(long previous, long now) {
        return previous >= 0 && previous <= now && now - previous < PERIOD;
    }

    private static synchronized long claim(Context context) {
        SharedPreferences p = HiroLiveSchedule.preferences(context);
        long now = SystemClock.elapsedRealtime();
        long previous = p.getLong(LAST, -1);
        // Doze can defer the shared worker itself, leaving no explicit "skipped" event.
        // An already tracked current area is also due once its native 30-minute window passes.
        if ((!p.getBoolean(DUE, false) && previous < 0) || recent(previous, now) ||
                !HiroLiveSchedule.interactive(context) || !yb6.a(context)) return -1;
        p.edit().putLong(LAST, now).putLong(CATCHUP, now).apply();
        return now;
    }

    static void reset(SharedPreferences.Editor edit) {
        edit.remove(DUE).remove(LAST).remove(CATCHUP);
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
            throw cancelled;
        } catch (RuntimeException unavailable) {
            return cached;
        }
    }

    /** A live widget without any valid cached area uses the stock fresh lookup. Count its
     * successful result so a second configured current-area widget reuses it immediately. */
    public static b10 resolvedFresh(x44 location, t0d frame) {
        b10 area = lyb.j0(location);
        if (area != null && frame.getCompletion() instanceof p66) {
            synchronized (HiroLiveArea.class) {
                long now = SystemClock.elapsedRealtime();
                HiroLiveSchedule.preferences((Context) frame.b.a).edit()
                        .putLong(LAST, now).putLong(CATCHUP, now).remove(DUE).apply();
            }
        }
        return area;
    }

    /** The location fix may have suspended. Check the panel again before starting its geocoder. */
    public static boolean mayGeocode(cu1 nativeFrame) {
        au1 destination = nativeFrame.getCompletion();
        return !(destination instanceof Result) || HiroLiveSchedule.interactive(((Result) destination).context);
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
            return finish(resumed instanceof ey9 ? ((ey9) resumed).a : resumed);
        }
        Object finish(Object raw) {
            if (raw instanceof yx9 && ((yx9) raw).a instanceof CancellationException)
                throw (CancellationException) ((yx9) raw).a;
            if (!(raw instanceof x44)) return cached;
            b10 area = lyb.j0((x44) raw);
            if (area == null) return cached;
            synchronized (HiroLiveArea.class) {
                SharedPreferences p = HiroLiveSchedule.preferences(context);
                if (p.getLong(LAST, -1) == claimed) p.edit().remove(DUE).apply();
            }
            return area;
        }
    }
}

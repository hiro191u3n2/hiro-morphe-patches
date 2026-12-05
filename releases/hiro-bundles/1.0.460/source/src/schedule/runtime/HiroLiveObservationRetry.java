import android.content.Context;
import android.os.SystemClock;
import android.util.Log;
import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import jp.co.yahoo.android.weather.feature.widget.impl.live.LiveWorker;

/** Scoped recovery for the native AMeDAS result, including successful but old observations. */
public final class HiroLiveObservationRetry {
    private static final String NAME = "hiro.live-weather.observation.retry";
    private static final String PUBLICATION = "hiro.live-weather.observation.publication";
    private static final String TOKEN = "hiro.live.retry.token", TARGET = "hiro.live.retry.target",
            EXPIRES = "hiro.live.retry.expires", MIXED = "hiro.live.retry.mixed";
    private static final long INTERVAL = 600_000L, CACHE_WAIT = 75_000L;
    private static final long PUBLICATION_OFFSET = 7 * 60_000L;
    private static Batch active;

    private static final class Batch {
        final Context app;
        final WeakReference<cu1> frame;
        final long slot;
        final String followup;
        final Set<Integer> stale = new LinkedHashSet<>(), missing = new LinkedHashSet<>();
        long newest;
        boolean mixed;
        Batch(Context context, cu1 frame, long slot, String followup) {
            this.app = context.getApplicationContext();
            this.frame = new WeakReference<>(frame);
            this.slot = slot;
            this.followup = followup;
        }
    }

    private HiroLiveObservationRetry() {}

    /** A superseded retry completes without entering the original weather/area loader. */
    public static boolean begin(Context context, x42 data, cu1 frame) {
        return beginAt(context, data, frame, System.currentTimeMillis());
    }

    static synchronized boolean beginAt(Context context, x42 data, cu1 frame, long now) {
        long slot = now - Math.floorMod(now, INTERVAL);
        if (data.a(HiroLiveRefreshWork.SCHEDULED)) {
            cancel(context);
            if (!HiroLiveSchedule.interactive(context)) return false;
            active = new Batch(context, frame, slot, null);
            // A location or repository failure may exit before the observation callback.
            int[] ids = data.e();
            if (ids != null) for (int id : ids) if (id > 0) active.missing.add(id);
            return true;
        }
        String token = data.f(TOKEN);
        if (token == null) return true; // Stock, manual or a local-only redraw.
        long expires = (long) data.c(EXPIRES);
        if (!isCurrent(context, token) || !HiroLiveSchedule.interactive(context)
                || expires <= now || expires - now > INTERVAL || nearRegular(context, 0)) return false;
        long target = (long) data.c(TARGET);
        if (target <= 0) return true; // A single recovery for an error or missing sample.
        if (target > slot || slot - target > INTERVAL || active != null && active.frame.get() != null) return false;
        int[] ids = data.e();
        if (ids == null || ids.length == 0) return false;
        active = new Batch(context, frame, target, token);
        active.mixed = data.a(MIXED);
        for (int id : ids) active.stale.add(id);
        return true;
    }

    static boolean isCurrent(Context context, String token) {
        return token != null && token.equals(HiroLiveSchedule.preferences(context).getString(TOKEN, null));
    }

    private static boolean nearRegular(Context context, long delay) {
        long next = HiroLiveSchedule.nextRegularDeadline(context);
        long remaining = next - SystemClock.elapsedRealtime();
        return next > 0 && remaining <= delay + 30_000L;
    }

    public static void observe(Object result, ny id, cu1 frame) {
        observeAt(result, id, frame, System.currentTimeMillis());
    }

    static synchronized void observeAt(Object result, ny id, cu1 frame, long now) {
        Batch batch = active;
        if (batch == null) return;
        cu1 current = batch.frame.get();
        if (current == null) return;
        au1 ancestor = frame;
        for (int depth = 0; depth < 3 && ancestor instanceof sm0; depth++) {
            ancestor = ((sm0) ancestor).getCompletion();
            if (ancestor == current) {
                record(batch, result, id.a(), now);
                return;
            }
        }
    }

    static long observationTime(Object result) {
        sh sample = result instanceof sh ? (sh) result : null;
        // Use the exact native time conversion used to fill the widget's observation timestamp.
        return sample == null || sample == sh.i || sample.a == null ? 0 : z72.s(sample.a);
    }

    private static void record(Batch batch, Object result, int id, long now) {
        if (result instanceof yx9 && ((yx9) result).a instanceof CancellationException) {
            batch.missing.remove(id);
            if (batch.followup == null) batch.stale.remove(id);
            return;
        }
        long stamp = observationTime(result);
        boolean valid = stamp > 0 && stamp <= now;
        if (batch.followup != null) {
            if (valid && stamp >= batch.slot && batch.stale.remove(id)) {
                batch.newest = Math.max(batch.newest, stamp);
            }
            return;
        }
        batch.missing.remove(id);
        batch.stale.remove(id);
        if (!valid) batch.missing.add(id);
        else if (stamp < batch.slot) batch.stale.add(id);
    }

    public static void finish(cu1 frame) {
        finishAt(frame, System.currentTimeMillis());
    }

    static synchronized void finishAt(cu1 frame, long now) {
        Batch batch = active;
        if (batch == null || frame != batch.frame.get()) return;
        active = null;
        Context context = batch.app;
        if (!HiroLiveSchedule.interactive(context)) return;
        if (batch.followup != null) {
            if (!batch.mixed && batch.stale.isEmpty() && batch.newest > 0 && now >= batch.slot && now - batch.slot < INTERVAL
                    && isCurrent(context, batch.followup)) {
                HiroLiveSchedule.publicationCaughtUp(context, batch.newest, batch.followup);
            }
            return;
        }
        if (batch.missing.isEmpty() && batch.stale.isEmpty()) return;
        long remaining = HiroLiveSchedule.nextRegularDeadline(context) - SystemClock.elapsedRealtime();
        long expires = now + (remaining > 0 && remaining < INTERVAL ? remaining : INTERVAL);
        // A result can arrive just before the next ten-minute observation is published.
        // Wait into its publication window, always beyond the native 60-second cache.
        long delay = Math.max(CACHE_WAIT, batch.slot + PUBLICATION_OFFSET - now);
        boolean retryMissing = !batch.missing.isEmpty() && !nearRegular(context, CACHE_WAIT);
        boolean retryStale = !batch.stale.isEmpty() && now >= batch.slot && now + delay < expires
                && !nearRegular(context, delay);
        if (!retryMissing && !retryStale) return;
        String token = UUID.randomUUID().toString();
        HiroLiveSchedule.preferences(context).edit().putString(TOKEN, token).apply();
        if (retryMissing) enqueue(context, batch.missing, NAME, token, 0, CACHE_WAIT, expires, false);
        if (retryStale) enqueue(context, batch.stale, PUBLICATION, token, batch.slot, delay, expires, !batch.missing.isEmpty());
    }

    private static void enqueue(Context context, Set<Integer> widgets, String name, String token,
                                long target, long delay, long expires, boolean mixed) {
        try {
            int[] ids = new int[widgets.size()];
            int index = 0;
            for (int id : widgets) ids[index++] = id;
            w42 data = new w42((byte) 0);
            data.c("KEY_APP_WIDGET_IDS", ids);
            data.c(TOKEN, token);
            data.c(EXPIRES, (double) expires);
            if (target > 0) data.c(TARGET, (double) target);
            if (mixed) data.c(MIXED, Boolean.TRUE);
            ma6 builder = new py7(LiveWorker.class);
            builder.f(data.a());
            builder.e(delay, TimeUnit.MILLISECONDS);
            ((a9d) builder.b).j = new wr1(new cl7(null), il7.b, false, false, false, false,
                    -1L, -1L, Collections.emptySet());
            l8d.f(context).e(name, v93.a, (qy7) builder.b());
        } catch (RuntimeException unavailable) {
            Log.w("HiroLiveWeather", "Unable to schedule observation recovery", unavailable);
        }
    }

    static synchronized void cancel(Context context) {
        active = null;
        if (HiroLiveSchedule.preferences(context).contains(TOKEN)) {
            HiroLiveSchedule.preferences(context).edit().remove(TOKEN).apply();
        }
        try {
            l8d manager = l8d.f(context);
            manager.b(PUBLICATION);
            manager.b(NAME); // Also clears a queued request from the previous release.
        } catch (RuntimeException unavailable) {
            Log.w("HiroLiveWeather", "Unable to cancel observation recovery", unavailable);
        }
    }
}

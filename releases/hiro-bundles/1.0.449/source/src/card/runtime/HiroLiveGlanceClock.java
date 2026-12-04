import android.content.Context;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;

/** Exposes time changes to the live card's composition without changing its DataStore state. */
public final class HiroLiveGlanceClock {
    private static final sh8 CLOCK = new sh8("hiro.live.card.render-clock");
    private static final sh8 AREA_AND_SUNSET = new sh8("hiro.live.card.area-sunset");
    private static final long MINUTE_MS = 60_000L;

    private HiroLiveGlanceClock() {}

    public static Object state(xy session, Object source, Context context) {
        return stateAt(session, source, context, System.currentTimeMillis());
    }

    static Object stateAt(xy session, Object source, Context context, long now) {
        if (!(session.e instanceof t66) || !(source instanceof db7)) return source;
        db7 persisted = (db7) source;
        ja7 state = l66.d(persisted);
        if (state.d != h66.b || state.g == null) return source;

        // Day, dawn/dusk, and stored forecast revisions have minute precision. Observation
        // freshness and forecast eligibility can also change within a single minute.
        long observed = state.g.a;
        long forecast = state.j;
        long clock = Math.floorDiv(now, MINUTE_MS) << 4;
        if (HiroLiveObservations.recent(observed, now)) {
            clock |= 1;
            if (now - observed < 30 * MINUTE_MS) clock |= 2;
        }
        if (forecast > 0 && forecast <= now) clock |= 4;
        if (HiroLiveObservations.recent(forecast, now)) clock |= 8;

        // a() returns native preference values with defensive copies of any byte arrays.
        LinkedHashMap<Object,Object> values = new LinkedHashMap<>(persisted.a());
        values.put(CLOCK, clock);
        // These two display inputs come from the separate native-data cache and can
        // change within the same minute without changing the widget's persisted state.
        String locality;
        synchronized (HiroSunset.class) {
            locality = HiroSunset.matchesDisplayArea(context, state)
                    ? HiroSunset.readAt(context, state, LocalDateTime.ofInstant(
                            Instant.ofEpochMilli(now), HiroSunset.JAPAN))
                    : "";
        }
        values.put(AREA_AND_SUNSET, locality);
        return new db7(values, true);
    }
}

import java.util.Objects;

/** Preserves the last confirmed live observation within six ten-minute refresh intervals. */
public final class HiroLiveObservations {
    static final long MAX_AGE_MS = 60L * 60 * 1000;
    private static final HiroLiveObservations PASSTHROUGH = new HiroLiveObservations();

    private final b10 area;
    private final boolean samePlace;
    private final boolean expectObservation;
    private final String oldJis;
    private final String oldName;
    private final vh oldObservation;
    private final int oldCode;
    private final String oldCondition;
    private final long oldReference;
    private boolean receivedCondition;

    private HiroLiveObservations() {
        area = null;
        samePlace = expectObservation = false;
        oldJis = oldName = oldCondition = null;
        oldObservation = null;
        oldCode = 0;
        oldReference = 0;
    }

    private HiroLiveObservations(ja7 target, b10 resolved, Object observationResponse) {
        area = resolved;
        samePlace = !area.b.isEmpty() && area.b.equals(target.c);
        expectObservation = observationResponse instanceof sh;
        oldJis = target.c;
        oldName = target.b;
        oldObservation = target.g;
        oldCode = target.h;
        oldCondition = target.i;
        oldReference = target.j;
    }

    public static HiroLiveObservations begin(ja7 target, Object requested, b10 area, Object observationResponse) {
        ja7 request = requested instanceof ja7 ? (ja7) requested : null;
        boolean card = target.d == h66.b;
        if (!card && (request == null || request.d != h66.b)) return PASSTHROUGH;
        // Configuration can change while the coroutines await network. The object supplied
        // to the native state transaction is current, whereas request was read at dispatch.
        if (request == null || !Objects.equals(target.a, request.a)) return null;
        if (area == null || area.b == null || area.b.isEmpty()) return card ? null : PASSTHROUGH;
        boolean current = "current".equals(target.a);
        if (current ? !HiroSunset.currentSelectionMatches(area.b) : !area.b.equals(target.c)) return null;
        return card ? new HiroLiveObservations(target, area, observationResponse) : PASSTHROUGH;
    }

    public void conditionApplied() {
        if (area != null) receivedCondition = true;
    }

    public void finish(ja7 target) {
        finishAt(target, System.currentTimeMillis());
    }

    void finishAt(ja7 target, long now) {
        if (area == null) return;
        if ("current".equals(target.a)) {
            if (!HiroSunset.currentSelectionMatches(area.b)) {
                target.c = oldJis;
                target.b = oldName;
                target.g = oldObservation;
                target.h = oldCode;
                target.i = oldCondition;
                target.j = oldReference;
                return;
            }
            // Native mapping only rewrites jisCode when displayName changes. Municipalities
            // sharing a name must still retain the exact resolved ID for future offline reads.
            target.c = area.b;
            if (area.c != null) target.b = area.c;
        }
        boolean usableOld = samePlace && oldObservation != null && recent(oldObservation.a, now);
        boolean usableIncoming = expectObservation && target.g != null && recent(target.g.a, now);
        if (!usableIncoming || (usableOld && target.g.a < oldObservation.a)) {
            target.g = usableOld ? oldObservation : vh.i;
        }
        // The condition uses a forecast publication timestamp. Its successful result can
        // legitimately be older than the observation, so the limit only governs fallback.
        boolean hasPrevious = samePlace && oldCode != 0 && oldReference > 0 && oldReference <= now;
        boolean hasIncoming = receivedCondition && target.j > 0 && target.j <= now;
        if (!hasIncoming || (hasPrevious && target.j < oldReference)) {
            // A legitimate successful forecast may be published hours before the observation.
            // Its issue time still has a meaningful ordering against another successful reply.
            boolean keepPrevious = hasPrevious && (hasIncoming || recent(oldReference, now));
            target.h = keepPrevious ? oldCode : 0;
            target.i = keepPrevious ? oldCondition : "";
            target.j = keepPrevious ? oldReference : 0;
        }
    }

    static boolean recent(long timestamp, long now) {
        return timestamp > 0 && timestamp <= now && timestamp >= now - MAX_AGE_MS;
    }
}

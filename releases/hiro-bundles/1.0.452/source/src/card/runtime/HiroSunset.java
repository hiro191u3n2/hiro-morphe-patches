import android.content.Context;
import android.content.SharedPreferences;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Reuses the daily forecasts returned to Yahoo's own live widget, keyed by forecast date and municipality. */
public final class HiroSunset {
    private static final String FILE = "hiro_live_sunset_v1";
    private static final String CURRENT_NAME = "current.name";
    private static final String CURRENT_JIS = "current.jis";
    private static final String MISSING = "--:--";
    static final ZoneId JAPAN = ZoneId.of("Asia/Tokyo");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter REVISION = new DateTimeFormatterBuilder()
            .appendPattern("uuuu-MM-dd'T'HH:mm:ss").appendFraction(ChronoField.NANO_OF_SECOND, 0, 9, true)
            .toFormatter(Locale.ROOT);

    private static volatile String selectedCurrentJis;

    // The resolver may suspend first on the saved area, and again on GPS/geocoding.
    // A cancelled native continuation can disappear without a completion callback.
    private static final Map<Object, Resolution> resolutions = new WeakHashMap<>();
    private static long nextResolution, latestAnswer, latestFresh, selectionGeneration;

    private static final class Resolution {
        final long sequence, generation;
        final Set<String> supersededCaches = new HashSet<>();
        b10 cached;
        Resolution(long sequence, long generation) {
            this.sequence = sequence;
            this.generation = generation;
        }
    }

    public static synchronized void beginResolution(Object frame, ja7 request) {
        if (request != null && "current".equals(request.a))
            resolutions.put(frame, new Resolution(++nextResolution, selectionGeneration));
    }

    public static synchronized void cachedArea(Object frame, b10 cached) {
        Resolution lookup = resolutions.get(frame);
        if (lookup != null) lookup.cached = cached;
    }

    public static synchronized void select(Context context, b10 area, Object frame) {
        Resolution lookup = resolutions.remove(frame);
        if (lookup == null || area == null || !"current".equals(area.a)) return;
        // r99.m returns the identical saved object on a cache hit. A GPS result, including
        // a successful screen-on catch-up, constructs a new area. A later read of the same
        // old cache cannot invalidate the geocode that was refreshing it.
        boolean fresh = area != lookup.cached;
        if (!fresh && lookup.supersededCaches.contains(area.b) &&
                !java.util.Objects.equals(selectedCurrentJis, area.b)) return;
        if (lookup.sequence < latestAnswer &&
                (!fresh || lookup.sequence < latestFresh || lookup.generation != selectionGeneration || lookup.cached == null ||
                 !java.util.Objects.equals(selectedCurrentJis, lookup.cached.b))) return;
        latestAnswer = Math.max(latestAnswer, lookup.sequence);
        if (fresh) {
            latestFresh = lookup.sequence;
            // A different worker may already hold the old saved area, even when it started
            // later. That snapshot cannot undo this fix. A genuinely different saved city
            // or a new request after this completion can still announce a subsequent move.
            for (Resolution pending : resolutions.values()) {
                if (selectedCurrentJis != null && !selectedCurrentJis.equals(area.b))
                    pending.supersededCaches.add(selectedCurrentJis);
                if (lookup.cached != null && !java.util.Objects.equals(lookup.cached.b, area.b))
                    pending.supersededCaches.add(lookup.cached.b);
            }
        }
        select(context, area);
    }

    private HiroSunset() {}

    static boolean currentSelectionMatches(String jis) {
        // In-process requests always call select() before either async repository.
        // Nothing can resume from an earlier process after that process terminates.
        String selected = selectedCurrentJis;
        return selected == null || selected.equals(jis);
    }

    // Remember the area at native request dispatch, before its asynchronous forecast fetch.
    // A slow response for a previous municipality must never select that municipality again.
    public static synchronized void select(Context context, b10 area) {
        if (area == null || !"current".equals(area.a)) return;
        SharedPreferences prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        String jis = area.b == null ? "" : area.b;
        if (selectedCurrentJis != null && !selectedCurrentJis.equals(jis)) selectionGeneration++;
        selectedCurrentJis = jis;
        String name = area.c == null ? "" : area.c;
        if (!jis.equals(prefs.getString(CURRENT_JIS, "")) ||
                !name.equals(prefs.getString(CURRENT_NAME, ""))) {
            prefs.edit().putString(CURRENT_NAME, name).putString(CURRENT_JIS, jis).apply();
        }
    }

    public static void capture(Context context, b10 area, Object result) {
        captureAt(context, area, result, LocalDateTime.now(JAPAN));
    }

    static void captureForDate(Context context, b10 area, Object result, LocalDate today) {
        captureAt(context, area, result, today.atTime(LocalTime.MAX));
    }

    static synchronized void captureAt(Context context, b10 area, Object result, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        String lastPublished = REVISION.format(now);
        if (area == null || area.b == null || area.b.trim().isEmpty()) return;
        SharedPreferences prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        SharedPreferences.Editor changes = prefs.edit();
        boolean changed = false;
        if (result instanceof mr3 && ((mr3) result).c != null) {
            // Replace this municipality's available dates as one snapshot. A transport error
            // keeps valid same-day data. An explicitly missing sunset produces the placeholder.
            Map<String, String> incoming = new HashMap<>();
            Set<String> unpublished = new HashSet<>();
            String newest = "";
            for (gq3 day : ((mr3) result).c) {
                if (day == null || day.a == null || day.a.a == null || day.a.a.isBefore(today)) continue;
                LocalDateTime reference = day.b == null ? null : day.b.a;
                String key = day.a.a + "/" + area.b;
                if (reference != null && reference.isAfter(now)) {
                    unpublished.add(key);
                    continue;
                }
                String revision = reference == null ? "" : REVISION.format(reference);
                if (revision.compareTo(newest) > 0) newest = revision;
                String time = day.r == null || day.r.a == null ? MISSING : TIME.format(day.r.a);
                String previous = incoming.get(key);
                String candidate = revision + "|" + time;
                if (previous == null || supersedes(candidate, previous)) incoming.put(key, candidate);
            }
            String todayPrefix = today.toString();
            String previousSnapshot = "";
            for (Map.Entry<String, ?> stored : prefs.getAll().entrySet()) {
                String key = stored.getKey();
                int separator = key.indexOf('/');
                if (separator < 0) continue;
                // Drop expired rows, including rows for previous locations.
                if (key.substring(0, separator).compareTo(todayPrefix) < 0) {
                    changes.remove(key);
                    changed = true;
                    continue;
                }
                if (!key.substring(separator + 1).equals(area.b)) continue;
                String value = (String) stored.getValue();
                String storedRevision = revisionOf(value);
                // Older installations could persist a bad future issue and then reject every
                // real update as older. Discard that row before merging valid incoming rows.
                if (storedRevision.compareTo(lastPublished) > 0) {
                    changes.remove(key);
                    changed = true;
                    continue;
                }
                if (storedRevision.compareTo(previousSnapshot) > 0) previousSnapshot = storedRevision;
                String next = incoming.remove(key);
                // Ignoring a future-dated row is not evidence that its date was omitted.
                if (unpublished.remove(key) && next == null) continue;
                String version = next == null ? newest : revisionOf(next);
                // Two native requests can finish out of order for the same location.
                if (next == null && version.isEmpty()) continue;
                // Keep an authoritative omission as a dated tombstone until that day passes.
                // A later-arriving older forecast cannot resurrect it.
                if (next == null) next = version + "|" + MISSING;
                if (!next.equals(value) && supersedes(next, value)) {
                    changes.putString(key, next);
                    changed = true;
                }
            }
            // On first sight, retain the distinction between an explicitly rejected date
            // and one genuinely omitted from this issue. A valid late row may fill that
            // date, subject to any authoritative omission from an earlier snapshot.
            for (String key : unpublished)
                incoming.putIfAbsent(key, previousSnapshot + "|" + MISSING);
            // An older snapshot may arrive after a newer snapshot omitted a previously
            // unseen date. An absence has no row on a fresh installation to act as a tombstone.
            for (Map.Entry<String, String> entry : incoming.entrySet()) {
                if (revisionOf(entry.getValue()).compareTo(previousSnapshot) < 0) continue;
                changes.putString(entry.getKey(), entry.getValue());
                changed = true;
            }
        }
        if (changed) changes.apply();
    }

    private static boolean supersedes(String candidate, String previous) {
        int order = revisionOf(candidate).compareTo(revisionOf(previous));
        // Within one publication a missing duplicate adds no information. An actual later
        // issue can explicitly remove that date's sunset.
        return order > 0 || (order == 0 && !candidate.endsWith("|" + MISSING));
    }

    private static String revisionOf(String value) {
        return value.substring(0, value.indexOf('|'));
    }

    static synchronized boolean matchesDisplayArea(Context context, ja7 widget) {
        if (widget == null) return false;
        if (!"current".equals(widget.a)) return true;
        return matchesCurrent(context.getSharedPreferences(FILE, Context.MODE_PRIVATE), widget.c);
    }

    private static boolean matchesCurrent(SharedPreferences prefs, String committedJis) {
        if (committedJis == null || committedJis.isEmpty()) return false;
        String selected = prefs.getString(CURRENT_JIS, null);
        // An existing widget may have a committed municipality before its first patched request.
        return selected == null || committedJis.equals(selected);
    }

    public static String read(Context context, ja7 widget) {
        return readAt(context, widget, LocalDateTime.now(JAPAN));
    }

    static String readForDate(Context context, ja7 widget, LocalDate day) {
        return readAt(context, widget, day.atTime(LocalTime.MAX));
    }

    static synchronized String readAt(Context context, ja7 widget, LocalDateTime now) {
        if (widget == null) return MISSING;
        SharedPreferences prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        String jis = widget.c;
        // App widget instances finish independently. The global resolved area may already
        // be B while a widget still holds A's observations, even when the names are equal.
        if ("current".equals(widget.a) && !matchesCurrent(prefs, jis)) return MISSING;
        if (jis == null || jis.isEmpty()) return MISSING;
        String value = prefs.getString(now.toLocalDate() + "/" + jis, null);
        if (value == null || revisionOf(value).compareTo(REVISION.format(now)) > 0) return MISSING;
        return value.substring(value.indexOf('|') + 1);
    }
}

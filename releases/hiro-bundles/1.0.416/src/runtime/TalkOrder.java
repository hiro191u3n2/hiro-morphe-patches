package app.zipper.knot;

import java.util.*;
import java.util.function.Consumer;

/** Store only a room's stable ID. Each result uses the latest row object supplied by LINE. */
final class TalkOrder {
    private final Map<String, Integer> ranks = new LinkedHashMap<>();
    private final Consumer<String> save;

    TalkOrder(String saved, Consumer<String> save) {
        this.save = save;
        if (!saved.isEmpty()) for (String id : saved.split("\n")) {
            if (!id.isEmpty()) ranks.putIfAbsent(id, ranks.size());
        }
    }

    synchronized List<?> arrange(List<?> rows, List<String> ids, Set<?> pinned) {
        if (rows.size() != ids.size()) return rows;
        Set<String> seen = new HashSet<>();
        for (String id : ids) {
            if (id == null || id.isEmpty() || id.indexOf('\n') >= 0 || !seen.add(id)) return rows;
        }
        int before = ranks.size();
        for (String id : ids) ranks.putIfAbsent(id, ranks.size());
        if (ranks.size() != before) save.accept(String.join("\n", ranks.keySet()));

        List<Integer> indices = new ArrayList<>(ids.size());
        for (int i = 0; i < ids.size(); i++) indices.add(i);
        Comparator<Integer> order = Comparator.<Integer, Boolean>comparing(i -> !pinned.contains(ids.get(i)))
                .thenComparingInt(i -> ranks.get(ids.get(i)));
        indices.sort(order);
        List<Object> sorted = null;
        for (int i = 0; i < rows.size(); i++) {
            int from = indices.get(i);
            if (from != i && sorted == null) sorted = new ArrayList<>(rows);
            if (sorted != null) sorted.set(i, rows.get(from));
        }
        return sorted == null ? rows : sorted;
    }
}

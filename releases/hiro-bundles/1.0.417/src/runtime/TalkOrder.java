package app.zipper.knot;

import java.util.*;

final class TalkOrder {
    static ArrayList<String> decode(String value) {
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        for (String id : value.split("\n")) if (!id.isEmpty()) ids.add(id);
        return new ArrayList<>(ids);
    }

    static boolean move(List<String> ids, String id, int step) {
        int from = ids.indexOf(id), to = from + step;
        if (from < 0 || to < 0 || to >= ids.size()) return false;
        Collections.swap(ids, from, to);
        return true;
    }

    static List<?> arrange(List<?> rows, String[] ids, long[] times, List<String> selected) {
        Map<String, Integer> rank = new HashMap<>();
        for (String id : selected) rank.putIfAbsent(id, rank.size());
        ArrayList<Integer> indices = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) indices.add(i);
        // Stable sort preserves LINE's order for identical timestamps and duplicate IDs.
        indices.sort((a, b) -> {
            int first = rank.getOrDefault(ids[a], Integer.MAX_VALUE);
            int second = rank.getOrDefault(ids[b], Integer.MAX_VALUE);
            if (first != second) return Integer.compare(first, second);
            return first == Integer.MAX_VALUE ? Long.compare(times[b], times[a]) : 0;
        });
        List<Object> output = null;
        for (int i = 0; i < rows.size(); i++) {
            int index = indices.get(i);
            if (index != i && output == null) output = new ArrayList<>(rows);
            if (output != null) output.set(i, rows.get(index));
        }
        return output == null ? rows : output;
    }
}

package app.zipper.knot;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Cache preferences only. LINE owns each snapshot's rows, times and previews. */
final class RankedTalks {
    private static final int FREE = Integer.MAX_VALUE;
    private String encoded = "";
    private Map<String,Integer> ranks = Collections.emptyMap();

    private synchronized Map<String,Integer> ranks(String value) {
        if (!value.equals(encoded)) {
            Map<String,Integer> parsed = new HashMap<>();
            for (String id : TalkOrder.decode(value)) parsed.put(id, parsed.size());
            ranks = parsed;
            encoded = value;
        }
        return ranks;
    }

    List<?> arrange(List<?> rows, String selection, Method getId, Method getTime)
            throws ReflectiveOperationException {
        int size = rows.size();
        if (size < 2) return rows;
        Map<String,Integer> selected = ranks(selection);
        int[] rank = selected.isEmpty() ? null : new int[size];
        long[] times = new long[size];
        boolean ordered = true;
        int i = 0;
        for (Object row : rows) {
            int pos = rank == null ? FREE : selected.getOrDefault(getId.invoke(row), FREE);
            if (rank != null) rank[i] = pos;
            if (pos == FREE) {
                Long value = (Long)getTime.invoke(row);
                times[i] = value == null ? Long.MIN_VALUE : value;
            }
            if (i > 0 && compare(i-1, i, rank, times) > 0) ordered = false;
            i++;
        }
        if (ordered) return rows;
        Integer[] indices = new Integer[size];
        for (i=0; i<size; i++) indices[i]=i;
        Arrays.sort(indices, (a,b) -> compare(a,b,rank,times));
        List<Object> result = new ArrayList<>(size);
        for (int index : indices) result.add(rows.get(index));
        return result;
    }

    private static int compare(int a, int b, int[] rank, long[] times) {
        int order = rank == null ? 0 : Integer.compare(rank[a], rank[b]);
        return order != 0 ? order : Long.compare(times[b], times[a]);
    }
}

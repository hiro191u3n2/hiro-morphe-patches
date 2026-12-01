package app.zipper.knot;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public class TalkOrderTest {
    record Row(String id, int unread, String preview) {}
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static List<?> arrange(TalkOrder o, Set<String> pins, Row... rows) {
        List<Row> input=List.of(rows);
        return o.arrange(input, input.stream().map(Row::id).toList(), pins);
    }
    public static void main(String[] args) throws Exception {
        AtomicReference<String> saved=new AtomicReference<>("");
        AtomicInteger writes=new AtomicInteger();
        TalkOrder order=new TalkOrder("", value->{writes.incrementAndGet();saved.set(value);});
        Row a=new Row("aa",0,"a"), b=new Row("bb",0,"b"), c=new Row("cc",0,"c"), d=new Row("dd",1,"d");
        Row latestB=new Row("bb",2,"new message");
        check(arrange(order,Set.of(),a,b,c).equals(List.of(a,b,c)));
        check(arrange(order,Set.of(),latestB,a,c).equals(List.of(a,latestB,c)));
        check(arrange(order,Set.of(),d,latestB,c,a).equals(List.of(a,latestB,c,d)));
        check(arrange(order,Set.of("cc"),c,b,a,d).equals(List.of(c,a,b,d)));
        check(arrange(order,Set.of("cc","bb"),c,b,d,a).equals(List.of(b,c,a,d)));
        check(arrange(order,Set.of(),c,d).equals(List.of(c,d)));
        check(arrange(order,Set.of(),d,c,b,a).equals(List.of(a,b,c,d)));
        check(writes.get()==2);
        TalkOrder restart=new TalkOrder(saved.get(),s->{throw new AssertionError();});
        check(arrange(restart,Set.of(),d,c,b,a).equals(List.of(a,b,c,d)));
        check(arrange(restart,Set.of()).isEmpty());
        check(arrange(restart,Set.of(),b,a,b).equals(List.of(b,a,b)));
        TalkOrder reset=new TalkOrder("",s->{});
        check(arrange(reset,Set.of(),d,c,b,a).equals(List.of(d,c,b,a)));
        var pool=Executors.newFixedThreadPool(4);
        try {
            var work=new ArrayList<Future<?>>();
            for(int i=0;i<100;i++){Row fresh=new Row("x"+i,0,"");work.add(pool.submit(()->arrange(order,Set.of(),fresh,c,b,a)));}
            for(var task:work)task.get();
        } finally { pool.shutdown(); }
        check(new HashSet<>(Arrays.asList(saved.get().split("\n"))).size()==104);
        System.out.println("PASS initial order, new messages with latest row data, new rooms, pin/unpin, subset, hide/reappear, persistence, empty and duplicate input, reset and 100 concurrent arrivals");
    }
}

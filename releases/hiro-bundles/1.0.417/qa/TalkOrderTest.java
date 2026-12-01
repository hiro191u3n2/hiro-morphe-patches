package app.zipper.knot;
import java.util.*;
public class TalkOrderTest {
    record Row(String id, String preview, Long time) {}
    static List<?> order(List<String> selected, Row... rows) {
        var ids=Arrays.stream(rows).map(Row::id).toArray(String[]::new);
        var times=Arrays.stream(rows).mapToLong(r->r.time==null?Long.MIN_VALUE:r.time).toArray();
        return TalkOrder.arrange(List.of(rows),ids,times,selected);
    }
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args) {
        Row a=new Row("u-a","A",10L), b=new Row("u-b","B",100L), c=new Row("u-c","C",20L),d=new Row("u-d","D",null);
        var selection=TalkOrder.decode("u-c\nu-a");
        check(order(selection,b,a,c,d).equals(List.of(c,a,b,d)));
        check(TalkOrder.move(selection,"u-a",-1));
        check(!TalkOrder.move(selection,"u-a",-1)&&!TalkOrder.move(selection,"u-c",1));
        check(order(selection,b,c,d,a).equals(List.of(a,c,b,d)));
        Row fresh=new Row("u-d","latest",500L), newRoom=new Row("u-x","new room",700L);
        check(order(selection,d,c,a,b).equals(List.of(a,c,b,d)));
        check(order(selection,fresh,b,a,c).equals(List.of(a,c,fresh,b)));
        check(order(selection,newRoom,b,fresh,a,c).equals(List.of(a,c,newRoom,fresh,b)));
        selection.remove("u-a");
        check(order(selection,fresh,a,b,c).equals(List.of(c,fresh,b,a)));
        check(order(TalkOrder.decode(String.join("\n",selection)),b,c,fresh).equals(List.of(c,fresh,b)));
        check(order(selection,fresh,a,b).equals(List.of(fresh,b,a)));
        check(order(List.of(),d,c,b,a).equals(List.of(b,c,a,d)));
        Row tie1=new Row("u-e","e",100L);
        check(order(List.of(),tie1,b,a).equals(List.of(tie1,b,a)));
        check(order(List.of(),b,tie1,a).equals(List.of(b,tie1,a)));
        check(order(selection).isEmpty());
        check(TalkOrder.decode("a\na\n\nb").equals(List.of("a","b")));
        System.out.println("PASS ordered selected subset, arrow moves and limits, changing unread preview and new chats, unpin, no selection, unseen selected row, stable ties, missing time and persistence");
    }
}

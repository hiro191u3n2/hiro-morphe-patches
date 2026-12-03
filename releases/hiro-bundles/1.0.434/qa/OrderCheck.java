package app.zipper.knot;
import java.util.*;
public class OrderCheck {
 public static final class Room {
  final String id; final Long time; static int idCalls,timeCalls;
  Room(String id,Long time){this.id=id;this.time=time;}
  public String id(){idCalls++;return id;}public Long time(){timeCalls++;return time;}
 }
 public static void main(String[] args)throws Exception{
  var random=new Random(26192);var cache=new RankedTalks();var id=Room.class.getMethod("id");var time=Room.class.getMethod("time");
  for(int i=0;i<2000;i++){
   var rows=new ArrayList<Room>();int n=random.nextInt(160);String[] ids=new String[n];long[] times=new long[n];
   for(int j=0;j<n;j++){ids[j]="u"+random.nextInt(45);Long t=random.nextInt(6)==0?null:(long)random.nextInt(20);times[j]=t==null?Long.MIN_VALUE:t;rows.add(new Room(ids[j],t));}
   String selection=new String[]{"","u1\nu2","u3\nu12\nu1","u4\nu4","u93"}[i%5];
   var wanted=TalkOrder.arrange(rows,ids,times,TalkOrder.decode(selection));
   var got=cache.arrange(rows,selection,id,time);
   if(!wanted.equals(got)||(wanted==rows)!=(got==rows))throw new AssertionError(i);
  }
  Room.idCalls=Room.timeCalls=0;var rows=List.of(new Room("a",3L),new Room("b",2L),new Room("c",1L));
  if(cache.arrange(rows,"",id,time)!=rows||Room.idCalls!=0)throw new AssertionError("empty selection");
  Room.idCalls=Room.timeCalls=0;
  if(cache.arrange(rows,"a\nb",id,time)!=rows||Room.timeCalls!=1)throw new AssertionError("fixed rows");
  System.out.println("2000 randomized snapshots match prior order and identity; zero ID lookups without selection; no time lookup on fixed rooms");
 }
}

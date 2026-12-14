package android.os;
import java.util.ArrayList;
public class Handler {
 public static ArrayList<Runnable> queue=new ArrayList<>();
 public Handler(Looper loop){if(loop!=Looper.getMainLooper()) throw new AssertionError("wrong thread");}
 public boolean post(Runnable r){queue.add(r);return true;}
 public static void drain(){while(!queue.isEmpty()) queue.remove(0).run();}
}

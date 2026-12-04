import android.content.Context;
import java.util.*;

/** Captures the production scheduler/WorkManager boundary, without initiating external weather requests. */
final class HiroLiveRefreshWork {
    static final List<int[]> calls=new ArrayList<>();
    static int cancelCount;
    static boolean accepted=true, throwing;
    public static boolean enqueue(Context c,int[] ids) {
        if(throwing)throw new IllegalStateException("simulated WorkManager setup failure");
        calls.add(ids.clone());return accepted;
    }
    public static void cancel(Context c){cancelCount++;}
}

import android.content.Context;
import java.util.*;

/** Captures the production scheduler/WorkManager boundary, without initiating external weather requests. */
final class HiroLiveRefreshWork {
    static final List<int[]> calls=new ArrayList<>();
    static int cancelCount;
    static boolean accepted=true, throwing;
    static Runnable lastFailure, lastCommit;
    static boolean holdCommit;
    static boolean lastReplace;
    public static boolean enqueue(Context c,int[] ids) {
        return enqueue(c,ids,false,()->{},()->{});
    }
    public static boolean enqueue(Context c,int[] ids,boolean replace,Runnable persisted,Runnable failure) {
        lastFailure=failure;lastReplace=replace;
        if(throwing)throw new IllegalStateException("simulated WorkManager setup failure");
        calls.add(ids.clone());lastCommit=persisted;
        if(accepted && !holdCommit)persisted.run();
        return accepted;
    }
    static void holdForCommit(android.content.BroadcastReceiver receiver,Context context) {}
    public static void cancel(Context c){cancelCount++;}
}

/** Capture local-only invalidations separately from the connected weather queue. */
class HiroLiveOfflineDraw {
    static int calls, cancels;
    static boolean lastReplace;
    public static void enqueueIfNeeded(Context c,int[] ids){enqueueIfNeeded(c,ids,true);}
    public static void enqueueIfNeeded(Context c,int[] ids,boolean replace){calls++;lastReplace=replace;}
    public static void cancel(Context c){cancels++;}
}

/** The scheduler consumes the same persisted publication token as the real retry bridge. */
class HiroLiveObservationRetry {
    static boolean isCurrent(Context context,String token) {
        return token!=null && token.equals(HiroLiveSchedule.preferences(context).getString("hiro.live.retry.token",null));
    }
}

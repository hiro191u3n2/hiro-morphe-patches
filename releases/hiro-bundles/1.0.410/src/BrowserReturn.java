package app.hiro.newx.back;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import com.arkivanov.decompose.router.stack.a;
import com.x.android.main.MainActivity;
import com.x.android.main.cy0;
import com.x.android.main.ea;
import com.x.models.profile.f0;
import com.x.navigation.ft;
import com.x.navigation.mm;
import com.x.navigation.wd;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Return through Android's task stack when X pops the route opened by Berry. */
public final class BrowserReturn {
    static final String BERRY = "jp.ejimax.berrybrowser";
    private static final Map<MainActivity, BrowserReturn> visits = new WeakHashMap<>();
    private final Intent launch;
    private Object destination;
    private long backUntil;
    private BrowserReturn(Intent launch) { this.launch = launch; }

    private static boolean isXWebLink(Intent intent) {
        if (intent == null || !Intent.ACTION_VIEW.equals(intent.getAction())
                || (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return false;
        Uri url = intent.getData();
        if (url == null || !("https".equalsIgnoreCase(url.getScheme()) || "http".equalsIgnoreCase(url.getScheme()))) return false;
        String host = url.getHost();
        return "x.com".equalsIgnoreCase(host) || "www.x.com".equalsIgnoreCase(host)
            || "mobile.x.com".equalsIgnoreCase(host) || "twitter.com".equalsIgnoreCase(host)
            || "www.twitter.com".equalsIgnoreCase(host) || "mobile.twitter.com".equalsIgnoreCase(host)
            || "t.co".equalsIgnoreCase(host);
    }

    private static ActivityManager.AppTask currentTask(MainActivity activity) {
        ActivityManager manager = (ActivityManager) activity.getSystemService(Context.ACTIVITY_SERVICE);
        if (manager == null) return null;
        try {
            for (ActivityManager.AppTask task : manager.getAppTasks()) {
                ActivityManager.RecentTaskInfo info = task.getTaskInfo();
                int id = Build.VERSION.SDK_INT >= 29 ? info.taskId : info.id;
                if (id == activity.getTaskId()) return task;
            }
        } catch (SecurityException | IllegalArgumentException unavailable) { /* Task may have gone away. */ }
        return null;
    }

    private static String taskOwner(ActivityManager.AppTask task) {
        if (task == null) return null;
        try {
            ComponentName base = task.getTaskInfo().baseActivity;
            return base == null ? null : base.getPackageName();
        } catch (SecurityException | IllegalArgumentException unavailable) { return null; }
    }

    private static boolean fromBerry(MainActivity activity, boolean newIntent) {
        if (BERRY.equals(activity.getCallingPackage())) return true;
        if (Build.VERSION.SDK_INT >= 35) {
            try {
                android.app.ComponentCaller caller = newIntent ? activity.getCurrentCaller() : activity.getInitialCaller();
                if (caller != null && caller.getPackage() != null) return BERRY.equals(caller.getPackage());
            } catch (IllegalStateException | SecurityException unavailable) { /* Use the launch referrer. */ }
        }
        Uri referrer = activity.getReferrer();
        if (referrer != null && "android-app".equals(referrer.getScheme()))
            return BERRY.equals(referrer.getHost());
        return BERRY.equals(taskOwner(currentTask(activity)));
    }

    public static synchronized void open(MainActivity activity, boolean newIntent) {
        visits.remove(activity);
        Intent intent = activity.getIntent();
        if (isXWebLink(intent) && fromBerry(activity, newIntent)) visits.put(activity, new BrowserReturn(intent));
    }
    public static void redelivered(MainActivity activity) { open(activity, true); }

    // X's parser supplies the exact destination, including routes containing extra media or tab arguments.
    public static synchronized void resolved(Intent input, List<?> route) {
        if (visits.isEmpty() || route == null || route.isEmpty()) return;
        for (BrowserReturn visit : visits.values()) {
            if (input != visit.launch) continue;
            Object last = route.get(route.size() - 1);
            visit.destination = last instanceof wd && ((wd) last).c != null ? ((wd) last).c : last;
        }
    }

    private boolean matches(Object route) {
        if (destination != null && destination.equals(route)) return true;
        // Restored activities can skip the intent parser. Use the actual profile key or post ID.
        List<String> path = launch.getData().getPathSegments();
        if (route instanceof ft && path.size() == 1 && ((ft) route).a instanceof f0)
            return path.get(0).equalsIgnoreCase(((f0) ((ft) route).a).b);
        if (route instanceof mm && path.size() >= 2 && "status".equals(path.get(path.size()-2)))
            return Long.toString(((mm) route).b).equals(path.get(path.size()-1));
        return false;
    }

    public static synchronized void committed() {
        for (Map.Entry<MainActivity, BrowserReturn> e : visits.entrySet()) {
            MainActivity activity = e.getKey();
            if (activity != null && activity.hasWindowFocus())
                e.getValue().backUntil = SystemClock.uptimeMillis() + 750;
        }
    }

    private static Object config(Object item) {
        return item instanceof com.arkivanov.decompose.b ? ((com.arkivanov.decompose.b) item).a : item;
    }
    private static List<?> routes(Object state) {
        if (state instanceof a) return ((a) state).c;
        return state instanceof List ? (List<?>) state : null;
    }
    private boolean popped(Object current, Object previous) {
        List<?> now = routes(current), was = routes(previous);
        if (now == null || was == null || was.size() <= now.size()
                || !matches(config(was.get(was.size()-1)))) return false;
        for (int i = 0; i < now.size(); i++) {
            if (!java.util.Objects.equals(config(now.get(i)), config(was.get(i)))) return false;
        }
        return true;
    }
    private static ea owner(MainActivity activity) {
        if (activity.m == null) return null;
        Object state = activity.m.u.a();
        if (!(state instanceof a) || !(((a) state).a.b instanceof cy0)) return null;
        return ((cy0) ((a) state).a.b).a;
    }

    // Called by X's existing observers of both the root stack and the active tab's nested stack.
    public static synchronized void changed(ea root, Object current, Object previous) {
        if (visits.isEmpty()) return;
        long now = SystemClock.uptimeMillis();
        for (Map.Entry<MainActivity, BrowserReturn> e : visits.entrySet()) {
            MainActivity activity = e.getKey();
            BrowserReturn visit = e.getValue();
            if (activity != null && visit.backUntil > now && owner(activity) == root && visit.popped(current, previous)) {
                finish(activity);
                return;
            }
        }
    }
    static synchronized void finish(MainActivity activity) {
        visits.remove(activity);
        if (activity.isFinishing() || activity.isDestroyed()) return;
        ActivityManager.AppTask task = currentTask(activity);
        if (!activity.isTaskRoot() && !activity.getPackageName().equals(taskOwner(task))) {
            activity.finish();
            return;
        }
        // A standalone X task can be above the launcher. Resume Berry's launcher task
        // without a URL, CLEAR_TASK, CLEAR_TOP or a second copy of the search page.
        Intent browser = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(BERRY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { activity.startActivity(browser); }
        catch (android.content.ActivityNotFoundException | SecurityException unavailable) { /* Android restores the previous task. */ }
        if (activity.isTaskRoot() || task == null) activity.finishAndRemoveTask();
        else {
            try { task.finishAndRemoveTask(); }
            catch (SecurityException | IllegalArgumentException unavailable) { activity.finish(); }
        }
    }

    static synchronized void finishLanding(MainActivity activity) {
        if (visits.containsKey(activity)) finish(activity);
        else activity.finishAndRemoveTask();
    }

    // A directly opened root destination may have no synthetic parent to pop.
    static synchronized boolean finishRoot(MainActivity activity) {
        BrowserReturn visit = visits.get(activity);
        if (visit == null) return false;
        ea root = owner(activity);
        if (root == null) return false;
        Object value = root.u0.a();
        if (!(value instanceof a)) return false;
        a stack = (a) value;
        Object active = stack.a.a;
        if (!stack.b.isEmpty() || !visit.matches(active)) return false;
        finish(activity);
        return true;
    }
}

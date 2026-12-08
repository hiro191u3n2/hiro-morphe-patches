package app.hiro.newx.back;

import androidx.activity.a0;
import com.arkivanov.decompose.router.stack.a;
import com.arkivanov.decompose.value.d;
import com.x.android.main.MainActivity;
import com.x.android.main.lz0;
import com.x.android.main.db;
import com.x.android.main.landing.g;
import com.x.main.api.landing.o1;
import com.x.navigation.me;
import com.x.navigation.ne;
import java.util.List;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;

/** Earliest AndroidX callback, reached only after later screen and overlay handlers decline Back. */
public final class RootExit1248 extends a0 {
    private final MainActivity activity;
    private boolean selectingHome;

    private RootExit1248(MainActivity activity) {
        super(true);
        this.activity = activity;
    }

    public static void install(MainActivity activity) {
        BrowserReturn1248.open(activity, false);
        activity.getOnBackPressedDispatcher().a(new RootExit1248(activity));
    }

    private g eligibleLanding() {
        if (activity.n == null) return null;
        Object shell = activity.n.u.a();
        if (!(shell instanceof a)) return null;
        Object component = ((a)shell).a.b;
        if (!(component instanceof lz0)) return null;
        db root = ((lz0)component).a;
        Object route = root.y0.a();
        if (!(route instanceof a)) return null;
        a stack = (a)route;
        if (!stack.b.isEmpty() || !(stack.a.a instanceof ne)) return null;
        g landing = root.m0;
        if (landing == null) return null;
        d nested = landing.c();
        Object pages = nested == null ? null : nested.a();
        if (pages != null && (!(pages instanceof List) || !((List<?>)pages).isEmpty())) return null;
        o1 current = landing.q();
        me tab = current == null ? null : current.q();
        return tab == me.HOME || tab == me.EXPLORE || tab == me.NOTIFICATIONS || tab == me.DM ? landing : null;
    }

    @Override public void handleOnBackPressed() {
        if (selectingHome || activity.isFinishing() || activity.isDestroyed()) return;
        if (BrowserReturn1248.finishRoot(activity)) return;
        g landing = eligibleLanding();
        if (landing == null) {
            // This callback is last in priority. Invoke the stock ComponentActivity fallback.
            androidx.activity.n.X(activity);
            return;
        }
        selectingHome = true;
        Function0<Object> complete = () -> {
            if (!activity.isFinishing() && !activity.isDestroyed()) BrowserReturn1248.finishLanding(activity);
            return null;
        };
        if (landing.q().q() == me.HOME) complete.invoke();
        else {
            try { landing.d(me.HOME, complete); }
            catch (RuntimeException unavailable) { complete.invoke(); }
        }
    }
}

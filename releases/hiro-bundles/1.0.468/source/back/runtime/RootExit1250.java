package app.hiro.newx.back;

import androidx.activity.a0;
import com.arkivanov.decompose.router.stack.a;
import com.arkivanov.decompose.value.d;
import com.x.android.main.MainActivity;
import com.x.android.main.rz0;
import com.x.android.main.lb;
import com.x.android.main.landing.g;
import com.x.main.api.landing.p1;
import com.x.navigation.ef;
import com.x.navigation.ff;
import java.util.List;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;

/** Earliest AndroidX callback, reached only after later screen and overlay handlers decline Back. */
public final class RootExit1250 extends a0 {
    private final MainActivity activity;
    private boolean selectingHome;

    private RootExit1250(MainActivity activity) {
        super(true);
        this.activity = activity;
    }

    public static void install(MainActivity activity) {
        BrowserReturn1250.open(activity, false);
        activity.getOnBackPressedDispatcher().a(new RootExit1250(activity));
    }

    private g eligibleLanding() {
        if (activity.o == null) return null;
        Object shell = activity.o.u.b();
        if (!(shell instanceof a)) return null;
        Object component = ((a)shell).a.b;
        if (!(component instanceof rz0)) return null;
        lb root = ((rz0)component).a;
        Object route = root.F0.b();
        if (!(route instanceof a)) return null;
        a stack = (a)route;
        if (!stack.b.isEmpty() || !(stack.a.a instanceof ff)) return null;
        g landing = root.s0;
        if (landing == null) return null;
        d nested = landing.c();
        Object pages = nested == null ? null : nested.b();
        if (pages != null && (!(pages instanceof List) || !((List<?>)pages).isEmpty())) return null;
        p1 current = landing.q();
        ef tab = current == null ? null : current.r();
        return tab == ef.HOME || tab == ef.EXPLORE || tab == ef.NOTIFICATIONS || tab == ef.DM ? landing : null;
    }

    @Override public void handleOnBackPressed() {
        if (selectingHome || activity.isFinishing() || activity.isDestroyed()) return;
        if (BrowserReturn1250.finishRoot(activity)) return;
        g landing = eligibleLanding();
        if (landing == null) {
            // This callback is last in priority. Invoke the stock ComponentActivity fallback.
            androidx.activity.n.a0(activity);
            return;
        }
        selectingHome = true;
        Function0<Object> complete = () -> {
            if (!activity.isFinishing() && !activity.isDestroyed()) BrowserReturn1250.finishLanding(activity);
            return null;
        };
        if (landing.q().r() == ef.HOME) complete.invoke();
        else {
            try { landing.e(ef.HOME, complete); }
            catch (RuntimeException unavailable) { complete.invoke(); }
        }
    }
}

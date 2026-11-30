package app.hiro.newx.back;

import androidx.activity.a0;
import com.arkivanov.decompose.router.stack.a;
import com.arkivanov.decompose.value.d;
import com.x.android.main.MainActivity;
import com.x.android.main.cy0;
import com.x.android.main.ea;
import com.x.android.main.landing.g;
import com.x.main.api.landing.n1;
import com.x.navigation.vd;
import com.x.navigation.wd;
import java.util.List;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;

/** Earliest AndroidX callback, reached only after later screen and overlay handlers decline Back. */
public final class RootExit1246 extends a0 {
    private final MainActivity activity;
    private boolean selectingHome;

    private RootExit1246(MainActivity activity) {
        super(true);
        this.activity = activity;
    }

    public static void install(MainActivity activity) {
        BrowserReturn.open(activity, false);
        activity.getOnBackPressedDispatcher().a(new RootExit1246(activity));
    }

    private g eligibleLanding() {
        if (activity.m == null) return null;
        Object shell = activity.m.u.a();
        if (!(shell instanceof a)) return null;
        Object component = ((a)shell).a.b;
        if (!(component instanceof cy0)) return null;
        ea root = ((cy0)component).a;
        Object route = root.u0.a();
        if (!(route instanceof a)) return null;
        a stack = (a)route;
        if (!stack.b.isEmpty() || !(stack.a.a instanceof wd)) return null;
        g landing = root.i0;
        if (landing == null) return null;
        d nested = landing.c();
        Object pages = nested == null ? null : nested.a();
        if (pages != null && (!(pages instanceof List) || !((List<?>)pages).isEmpty())) return null;
        n1 current = landing.q();
        vd tab = current == null ? null : current.q();
        return tab == vd.HOME || tab == vd.EXPLORE || tab == vd.NOTIFICATIONS || tab == vd.DM ? landing : null;
    }

    @Override public void handleOnBackPressed() {
        if (selectingHome || activity.isFinishing() || activity.isDestroyed()) return;
        if (BrowserReturn.finishRoot(activity)) return;
        g landing = eligibleLanding();
        if (landing == null) {
            // This callback is last in priority. Invoke the stock ComponentActivity fallback.
            androidx.activity.n.W(activity);
            return;
        }
        selectingHome = true;
        Function0<Object> complete = () -> {
            if (!activity.isFinishing() && !activity.isDestroyed()) BrowserReturn.finishLanding(activity);
            return null;
        };
        if (landing.q().q() == vd.HOME) complete.invoke();
        else {
            try { landing.e(vd.HOME, complete); }
            catch (RuntimeException unavailable) { complete.invoke(); }
        }
    }
}

import android.content.Context;

/** Prioritizes the initial home-screen transfer when Glance needs a new session for a live widget. */
public final class HiroLiveRenderWork {
    private HiroLiveRenderWork() {}

    public static void prepare(ma6 builder, xy session, Context context) {
        if (!session.i || !(session.e instanceof t66)) return;
        try {
            if (!HiroLiveSchedule.interactive(context)) return;
            a9d spec = (a9d) builder.b;
            if (spec.r == c18.a) spec.q = true;
        } catch (RuntimeException unavailable) {
            android.util.Log.w("HiroLiveWeather", "Using standard Glance scheduling", unavailable);
        }
    }
}

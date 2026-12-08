import android.content.Context;

/** Replaces the original application's background location permission predicate in tests. */
public final class yb6 {
    public static boolean a(Context context) {
        return context.getSharedPreferences("areaTest", Context.MODE_PRIVATE).getBoolean("allowed", true);
    }
}

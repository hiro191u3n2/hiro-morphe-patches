import android.content.Context;

/** Mirrors the Yahoo permission predicate while allowing controlled permission scenarios. */
public final class yb6 {
    public static boolean a(Context context) {
        return context.getSharedPreferences("movementTest",Context.MODE_PRIVATE).getBoolean("locationAllowed",true);
    }
}

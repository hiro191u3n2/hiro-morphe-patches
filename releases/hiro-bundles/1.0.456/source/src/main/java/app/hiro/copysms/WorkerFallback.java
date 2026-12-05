package app.hiro.copysms;

import android.database.sqlite.SQLiteException;
import android.os.Handler;
import android.util.Log;

/** Optional history/UI effects must not prevent the remaining enabled actions. */
public final class WorkerFallback {
    private WorkerFallback() {}

    private static Long missingHistory() {
        // Never put the query, exception text or message body into logs.
        Log.w("OtpHelper", "History insert failed. Continuing with no history detail for this detection.");
        return 0L;
    }

    public static Object insert(i5.v db, boolean readOnly, boolean transaction, g8.c action, w7.c cont) {
        try {
            return a.a.H(db, readOnly, transaction, action, cont);
        } catch (SQLiteException failed) {
            return missingHistory();
        }
    }

    public static Object resumeHistory(Object result) {
        try {
            c6.y.Z(result); // Kotlin throwOnFailure: preserve cancellation and unrelated failures.
            return result;
        } catch (SQLiteException failed) {
            return missingHistory();
        }
    }

    public static void toast(b6.y worker, Handler main, Runnable action) {
        try {
            CopyOrder.toast(worker, main, () -> {
                try {
                    action.run();
                } catch (RuntimeException unavailable) {
                    Log.w("OtpHelper", "Android could not show the code-detected toast.");
                }
            });
        } catch (RuntimeException unavailable) {
            Log.w("OtpHelper", "Android could not queue the code-detected toast.");
        }
    }
}

package app.hiro.copysms;

import android.database.sqlite.SQLiteException;
import android.os.Handler;
import android.os.Build;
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

    public static boolean sourceAllowed(b6.y worker, boolean sms) {
        if (Build.VERSION.SDK_INT < 37) return true;
        try {
            return sms ? ListenerLifecycle.smsAllowed(worker.a) : ListenerLifecycle.notificationAllowed(worker.a);
        } catch (RuntimeException unavailable) {
            // A queued detection has no current authorization when the source grant cannot be verified.
            return false;
        }
    }

    public static void toast(b6.y worker, Handler main, Runnable action, boolean sms) {
        try {
            CopyOrder.toast(worker, main, () -> {
                try {
                    if (sourceAllowed(worker, sms)) action.run();
                } catch (RuntimeException unavailable) {
                    Log.w("OtpHelper", "Android could not show the code-detected toast.");
                }
            });
        } catch (RuntimeException unavailable) {
            Log.w("OtpHelper", "Android could not queue the code-detected toast.");
        }
    }
}

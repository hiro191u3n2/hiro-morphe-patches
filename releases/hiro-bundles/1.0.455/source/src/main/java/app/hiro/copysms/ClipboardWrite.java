package app.hiro.copysms;

import android.app.AppOpsManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.os.Process;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.widget.Toast;

public final class ClipboardWrite {
    // String resources in the supported APK: code_copied_to_clipboard and code_failed_to_access_clipboard.
    private static final int COPIED = 2131558470;
    private static final int COPY_FAILED = 2131558474;

    private ClipboardWrite() {}

    public static ClipData plainText(CharSequence value) {
        return ClipData.newPlainText("", value);
    }

    private static boolean explicitlyDenied(Context context) {
        if (Build.VERSION.SDK_INT < 37) return false;
        try {
            AppOpsManager ops = context.getSystemService(AppOpsManager.class);
            if (ops == null) return false;
            // AOSP ClipboardService may return normally without setting a clip on this operation's denial.
            int mode = ops.checkOpNoThrow("android:write_clipboard", Process.myUid(), context.getOpPackageName());
            return mode == AppOpsManager.MODE_IGNORED || mode == AppOpsManager.MODE_ERRORED;
        } catch (RuntimeException unavailable) {
            // A vendor may omit this operation or reject the query. The write still enforces its own policy.
            return false;
        }
    }

    public static boolean write(Context context, String code, boolean sensitive, boolean confirm) {
        boolean copied = false;
        try {
            ClipboardManager clipboard =
                    (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null && !explicitlyDenied(context)) {
                ClipData clip = plainText(code);
                PersistableBundle flags = new PersistableBundle();
                flags.putBoolean("android.content.extra.IS_SENSITIVE", sensitive);
                clip.getDescription().setExtras(flags);
                clipboard.setPrimaryClip(clip);
                copied = true;
            }
        } catch (RuntimeException unavailable) {
            // An unavailable service or user policy must leave the notification's copy action available.
        }
        if (confirm) {
            final int feedback = copied ? COPIED : COPY_FAILED;
            new Handler(Looper.getMainLooper()).post(() -> {
                try {
                    Toast.makeText(context, feedback, Toast.LENGTH_SHORT).show();
                } catch (RuntimeException unavailable) {
                    // A failed toast cannot change the result of the completed clipboard operation.
                }
            });
        }
        return copied;
    }
}

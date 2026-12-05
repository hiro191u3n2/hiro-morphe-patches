package app.hiro.copysms;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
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

    public static boolean write(Context context, String code, boolean sensitive, boolean confirm) {
        boolean copied = false;
        try {
            ClipboardManager clipboard =
                    (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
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

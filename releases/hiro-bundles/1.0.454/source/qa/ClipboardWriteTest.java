package app.hiro.copysms;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.Looper;
import android.widget.Toast;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowClipboardManager;
import org.robolectric.shadows.ShadowToast;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 37, manifest = Config.NONE, shadows = {ClipboardWriteTest.ConditionalClipboard.class, ClipboardWriteTest.CapturedToast.class})
public class ClipboardWriteTest {
    @Implements(ClipboardManager.class)
    public static class ConditionalClipboard extends ShadowClipboardManager {
        static boolean reject;
        @Override @Implementation
        protected void setPrimaryClip(ClipData clip) {
            if (reject) throw new SecurityException("Blocked by test policy");
            super.setPrimaryClip(clip);
        }
    }

    @Implements(Toast.class)
    public static class CapturedToast extends ShadowToast {
        static int lastMessage;
        @Implementation
        protected static Toast makeText(Context context, int id, int duration) {
            lastMessage = id;
            return new Toast(context);
        }
    }

    @Test public void optionalFeedbackUsesTheLocalizedSuccessAndFailureResourceIds() {
        Context context = RuntimeEnvironment.getApplication();
        assertTrue(ClipboardWrite.write(context, "test-1234", true, true));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(2131558470, CapturedToast.lastMessage);
        ConditionalClipboard.reject = true;
        try {
            assertFalse(ClipboardWrite.write(context, "test-1234", true, true));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(2131558474, CapturedToast.lastMessage);
        } finally {
            ConditionalClipboard.reject = false;
        }
        CapturedToast.lastMessage = 0;
        assertTrue(ClipboardWrite.write(context, "test-1234", true, false));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(0, CapturedToast.lastMessage);
    }

    @Test public void workerWriteCompletesBeforeReturnAndUsesSensitiveFlag() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        FutureTask<Boolean> result = new FutureTask<>(() -> ClipboardWrite.write(context, "test-1234", true, false));
        new Thread(result).start();
        assertTrue(result.get(2, TimeUnit.SECONDS));
        ClipData clip = context.getSystemService(ClipboardManager.class).getPrimaryClip();
        assertEquals("test-1234", clip.getItemAt(0).getText());
        assertEquals("", clip.getDescription().getLabel());
        assertTrue(clip.getDescription().getExtras().getBoolean("android.content.extra.IS_SENSITIVE"));
    }

    @Test public void honorsOptOutOfSensitiveFlag() {
        Context context = RuntimeEnvironment.getApplication();
        assertTrue(ClipboardWrite.write(context, "test-4567", false, false));
        ClipData clip = context.getSystemService(ClipboardManager.class).getPrimaryClip();
        assertFalse(clip.getDescription().getExtras().getBoolean("android.content.extra.IS_SENSITIVE", true));
    }

    @Test public void deniedWriteReportsFailureAndPreservesExistingClipboard() {
        Context context = RuntimeEnvironment.getApplication();
        ClipboardManager clipboard = context.getSystemService(ClipboardManager.class);
        clipboard.setPrimaryClip(ClipData.newPlainText("", "before"));
        ConditionalClipboard.reject = true;
        try {
            assertFalse(ClipboardWrite.write(context, "test-7890", true, false));
        } finally {
            ConditionalClipboard.reject = false;
        }
        assertEquals("before", clipboard.getPrimaryClip().getItemAt(0).getText());
    }

    @Test public void unavailableClipboardReportsFailure() {
        Context context = new ContextWrapper(RuntimeEnvironment.getApplication()) {
            @Override public Object getSystemService(String name) {
                return CLIPBOARD_SERVICE.equals(name) ? null : super.getSystemService(name);
            }
        };
        assertFalse(ClipboardWrite.write(context, "test-9012", true, false));
    }
}

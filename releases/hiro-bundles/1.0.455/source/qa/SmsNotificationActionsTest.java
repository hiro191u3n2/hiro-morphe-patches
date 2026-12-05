package app.hiro.copysms;

import android.app.Notification;
import android.content.Context;
import android.os.UserHandle;
import android.provider.Telephony;
import android.service.notification.StatusBarNotification;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 37, manifest = Config.NONE, shadows = SmsNotificationActionsTest.SmsRole.class)
public class SmsNotificationActionsTest {
    @Implements(Telephony.Sms.class)
    public static class SmsRole {
        static String defaultPackage;
        @Implementation protected static String getDefaultSmsPackage(Context context) {
            return defaultPackage;
        }
    }

    private static StatusBarNotification notification(String packageName) {
        Notification notification = new Notification();
        return new StatusBarNotification(packageName, packageName, 17, null, 1000, 1000,
                notification, UserHandle.of(0), null, 0L);
    }

    @Test public void onlyMatchesMessagesFromTheDefaultSmsApp() {
        Context context = RuntimeEnvironment.getApplication();
        SmsRole.defaultPackage = "example.sms";
        assertTrue(SmsNotificationActions.fromDefaultSmsApp(context, notification("example.sms")));
        assertFalse(SmsNotificationActions.fromDefaultSmsApp(context, notification("example.mail")));
        StatusBarNotification work = new StatusBarNotification("example.sms","example.sms",17,null,1000,1000,
                new Notification(),UserHandle.of(10),null,0L);
        assertFalse(SmsNotificationActions.fromDefaultSmsApp(context,work));
        SmsRole.defaultPackage = null;
        assertFalse(SmsNotificationActions.fromDefaultSmsApp(context, notification("example.mail")));
    }

    @Test public void japaneseMarkReadAndUnreadAreDistinct() {
        assertEquals("mark as read", SmsNotificationActions.readActionTitle("既読にする"));
        assertEquals("", SmsNotificationActions.readActionTitle("Mark as unread"));
        assertEquals("", SmsNotificationActions.readActionTitle("返信"));
        assertEquals("", SmsNotificationActions.readActionTitle("Mark all as read"));
        assertEquals("mark as read", SmsNotificationActions.readActionTitle("Mark as read"));
        assertEquals("", SmsNotificationActions.readActionTitle(null));
    }

    @Test public void nullEntryInMultilineNotificationIsEmpty() {
        assertEquals("", SmsNotificationActions.lineText(null));
        assertEquals("received", SmsNotificationActions.lineText("received"));
    }
}

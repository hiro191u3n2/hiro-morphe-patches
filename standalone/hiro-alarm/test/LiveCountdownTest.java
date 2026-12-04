package app.hiro.clock;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import java.util.ArrayList;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowBuild;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37)
public class LiveCountdownTest {
    Context context;
    NotificationManager manager;

    @Before public void init() {
        ShadowBuild.setManufacturer("samsung");
        context = RuntimeEnvironment.getApplication();
        manager = context.getSystemService(NotificationManager.class);
        Shadows.shadowOf(manager).setNotificationsEnabled(true);
    }

    private Notification posted() {
        return Shadows.shadowOf(manager).getNotification(TimerNotifications.RUNNING_ID);
    }

    private void click(MainActivity page, String label) {
        ArrayList<View> views = new ArrayList<>();
        page.body.findViewsWithText(views, label, View.FIND_VIEWS_WITH_TEXT);
        assertTrue(views.stream().anyMatch(v -> v instanceof Button && ((Button)v).getText().equals(label) && v.performClick()));
    }

    @Test public void galaxyTimerUsesPromotablePlatformCountdownOnAndroid17() {
        Countdown timer = Countdown.read(context);
        assertTrue(timer.start(context, 60000));
        Notification n = posted();
        assertNotNull(n);
        assertTrue(n.hasPromotableCharacteristics());
        assertTrue(n.isRequestPromotedOngoing());
        assertFalse(n.extras.containsKey("android.ongoingActivityNoti.style"));
        assertNull(n.getShortCriticalText());
        assertEquals(timer.wallDeadline, n.when);
        assertTrue(n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER));
        assertTrue(n.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN));
        assertTrue(n.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("終了予定"));
        timer.pause(context);assertNull(posted());
        assertTrue(timer.start(context, 0));assertEquals(timer.wallDeadline, posted().when);
        timer.reset(context);assertNull(posted());
    }

    @Test @Config(sdk=36) public void firstAndroid16ReleaseKeepsCompatiblePromotionRequest() {
        Countdown timer = Countdown.read(context);
        assertTrue(timer.start(context, 60000));
        assertTrue(posted().extras.getBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING));
        assertTrue(posted().extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN));
    }

    @Test public void timerButtonOpensTheSettingsForTheBlockingChannel() {
        manager.createNotificationChannel(new NotificationChannel(TimerNotifications.RUNNING_CHANNEL,
                "カウントダウン中", NotificationManager.IMPORTANCE_MIN));
        var page = Robolectric.buildActivity(MainActivity.class).setup();
        click(page.get(), "残り時間のライブ通知を許可");
        Intent opened = Shadows.shadowOf(page.get()).getNextStartedActivity();
        assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, opened.getAction());
        assertEquals(TimerNotifications.RUNNING_CHANNEL, opened.getStringExtra(Settings.EXTRA_CHANNEL_ID));
        assertEquals(context.getPackageName(), opened.getStringExtra(Settings.EXTRA_APP_PACKAGE));
        assertTrue(TimerNotifications.promotionStatus(context).contains("重要度が最小"));
        page.pause().stop().destroy();
    }

    @Test public void settingsStayAvailableBeforeAndDuringCountdown() {
        var page = Robolectric.buildActivity(MainActivity.class).setup();
        click(page.get(), "残り時間のライブ通知を許可");
        Intent opened = Shadows.shadowOf(page.get()).getNextStartedActivity();
        assertEquals(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS, opened.getAction());
        assertEquals(context.getPackageName(), opened.getStringExtra(Settings.EXTRA_APP_PACKAGE));
        Countdown.read(context).start(context, 60000);
        page.get().countdown.refresh(true);
        click(page.get(), "Galaxyのライブ通知を確認");
        var dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        String report = Shadows.shadowOf(dialog).getMessage().toString();
        assertTrue(report, report.contains("通知形式の条件　適合"));
        assertTrue(report, report.contains("配信された通知　"));
        dialog.dismiss();
        Shadows.shadowOf(manager).setNotificationsEnabled(false);
        click(page.get(), "残り時間のライブ通知を許可");
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, Shadows.shadowOf(page.get()).getNextStartedActivity().getAction());
        page.pause().stop().destroy();
    }
}

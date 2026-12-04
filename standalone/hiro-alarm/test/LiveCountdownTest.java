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

    @Test public void minuteIconFollowsTheRunningTimerAndDoesNotWakeThePhone() {
        var page = Robolectric.buildActivity(MainActivity.class).setup();
        page.get().countdown.minutes.setValue(2);
        page.get().countdown.seconds.setValue(1);
        click(page.get(), "開始");
        Countdown timer = Countdown.read(context);
        ArrayList<View> views = new ArrayList<>();
        page.get().body.findViewsWithText(views, "通知アイコンに残り分数を表示", View.FIND_VIEWS_WITH_TEXT);
        var toggle = (android.widget.Switch) views.get(0);
        assertFalse(toggle.isChecked());
        toggle.performClick();
        assertTrue(TimerStatusIcon.enabled(context));
        Notification n = posted();
        assertEquals(android.graphics.drawable.Icon.TYPE_BITMAP, n.getSmallIcon().getType());
        assertTrue(n.isRequestPromotedOngoing());
        assertTrue(n.hasPromotableCharacteristics());
        assertEquals(timer.wallDeadline, n.when);
        var alarms = Shadows.shadowOf(context.getSystemService(android.app.AlarmManager.class));
        var tick = alarms.getScheduledAlarms().stream()
                .filter(a -> a.getType() == android.app.AlarmManager.ELAPSED_REALTIME).findFirst().get();
        assertEquals(timer.deadline - 120_000, tick.getTriggerAtMs());
        assertFalse(tick.isAllowWhileIdle());
        assertTrue(alarms.getScheduledAlarms().stream().anyMatch(a -> a.getType() == android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP));
        page.pause();
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(61));
        new Reconcile().onReceive(context, new Intent(TimerStatusIcon.UPDATE));
        assertEquals("1", TimerStatusIcon.label(timer.left()));
        assertEquals(timer.wallDeadline, posted().when);
        assertFalse(alarms.getScheduledAlarms().stream().anyMatch(a -> a.getType() == android.app.AlarmManager.ELAPSED_REALTIME));
        timer.pause(context);
        new Reconcile().onReceive(context, new Intent(TimerStatusIcon.UPDATE));
        assertNull(posted());
        assertTrue(timer.start(context, 0));
        assertNotNull(posted());
        page.resume();
        views.clear();
        page.get().body.findViewsWithText(views, "通知アイコンに残り分数を表示", View.FIND_VIEWS_WITH_TEXT);
        assertTrue(((android.widget.Switch)views.get(0)).isChecked());
        views.get(0).performClick();
        assertEquals(android.graphics.drawable.Icon.TYPE_RESOURCE, posted().getSmallIcon().getType());
        page.pause().stop().destroy();
    }

    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void numericIconsPaintVisibleDigitsInsideTheStatusBarMask() {
        for (long left : new long[]{1, 99 * 60_000L, Countdown.MAX_DURATION}) {
            var drawable = (android.graphics.drawable.BitmapDrawable) TimerStatusIcon.icon(left).loadDrawable(context);
            var bmp = drawable.getBitmap();
            int painted = 0;
            for (int y = 0; y < bmp.getHeight(); y++) {
                for (int x = 0; x < bmp.getWidth(); x++) {
                    if (android.graphics.Color.alpha(bmp.getPixel(x, y)) == 0) continue;
                    assertTrue(x > 0 && x < bmp.getWidth() - 1 && y > 0 && y < bmp.getHeight() - 1);
                    painted++;
                }
            }
            assertTrue("visible area for " + TimerStatusIcon.label(left), painted > 150);
        }
    }

    @Test public void iconUpdateDoesNotBringBackADismissedNotification() {
        Timetable.prefs(context).edit().putBoolean(TimerStatusIcon.PREFERENCE, true).commit();
        Countdown timer = Countdown.read(context);
        assertTrue(timer.start(context, 90_000));
        manager.cancel(TimerNotifications.RUNNING_ID);
        new Reconcile().onReceive(context, new Intent(TimerStatusIcon.UPDATE));
        assertNull(posted());
        var alarms = Shadows.shadowOf(context.getSystemService(android.app.AlarmManager.class)).getScheduledAlarms();
        assertEquals(1, alarms.size());
        assertEquals(android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP, alarms.get(0).getType());
    }

    @Test public void longTimersChangeFromHoursToMinutesAtTheCorrectBoundary() {
        assertEquals("100h", TimerStatusIcon.label(Countdown.MAX_DURATION));
        assertEquals("2h", TimerStatusIcon.label(99 * 60_000L + 1));
        assertEquals("99", TimerStatusIcon.label(99 * 60_000L));
        assertEquals("2", TimerStatusIcon.label(60_001));
        assertEquals("1", TimerStatusIcon.label(1));
        Timetable.prefs(context).edit().putBoolean(TimerStatusIcon.PREFERENCE, true).commit();
        Countdown t = Countdown.read(context);
        assertTrue(t.start(context, 100 * 60_000L));
        var alarms = Shadows.shadowOf(context.getSystemService(android.app.AlarmManager.class));
        assertEquals(t.deadline - 99 * 60_000L, alarms.getScheduledAlarms().stream()
                .filter(a -> a.getType() == android.app.AlarmManager.ELAPSED_REALTIME).findFirst().get().getTriggerAtMs());
        t.reset(context);
        assertTrue(alarms.getScheduledAlarms().isEmpty());
        new Reconcile().onReceive(context, new Intent(TimerStatusIcon.UPDATE));
        assertNull(posted());
    }
}

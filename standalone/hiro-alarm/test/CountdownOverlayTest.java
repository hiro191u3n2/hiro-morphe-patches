package app.hiro.clock;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.input.InputManager;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inspector.WindowInspector;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSettings;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37, qualifiers="ja-rJP-w360dp-h780dp-mdpi")
public class CountdownOverlayTest {
    Context c;
    ServiceController<CountdownOverlay> service;
    PowerManager power;

    @Before public void init() {
        c = RuntimeEnvironment.getApplication();
        ShadowSettings.setCanDrawOverlays(true);
        power = c.getSystemService(PowerManager.class);
        Shadows.shadowOf(power).setIsInteractive(true);
    }
    @After public void clean() {
        if (service != null) service.destroy();
    }

    private Countdown start(long duration) {
        Countdown timer = Countdown.read(c);
        assertTrue(timer.start(c, duration));
        Intent command = Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService();
        assertNotNull(command);
        assertEquals(CountdownOverlay.class.getName(), command.getComponent().getClassName());
        service = Robolectric.buildService(CountdownOverlay.class).create();
        assertEquals(android.app.Service.START_STICKY, service.get().onStartCommand(command, 0, 1));
        return timer;
    }

    private LinearLayout overlay() {
        for (View v : WindowInspector.getGlobalWindowViews()) {
            if (v.getLayoutParams() instanceof WindowManager.LayoutParams) {
                WindowManager.LayoutParams p = (WindowManager.LayoutParams) v.getLayoutParams();
                if (p.type == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        && "カウントダウンの残り時間".contentEquals(p.getTitle())) return (LinearLayout) v;
            }
        }
        return null;
    }

    private String digits() { return ((TextView) overlay().getChildAt(2)).getText().toString(); }
    private void advance(int ms) { Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); }

    @Test public void countdownIsTranslucentRightAlignedAndDoesNotInterceptOtherApps() {
        var activity = Robolectric.buildActivity(MainActivity.class).setup();
        Countdown t = start(152000);
        activity.pause().stop().destroy();
        LinearLayout pill = overlay();
        assertNotNull(pill);
        WindowManager.LayoutParams p = (WindowManager.LayoutParams) pill.getLayoutParams();
        assertEquals(Gravity.TOP | Gravity.RIGHT, p.gravity);
        assertTrue(p.x > 0 && p.y > 0);
        assertTrue((p.getFitInsetsTypes() & WindowInsets.Type.statusBars()) != 0);
        assertTrue(p.isFitInsetsIgnoringVisibility());
        assertTrue(p.alpha > 0 && p.alpha < 1);
        assertTrue(p.alpha <= c.getSystemService(InputManager.class).getMaximumObscuringOpacityForTouch());
        int passThrough = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        assertEquals(passThrough, p.flags & passThrough);
        assertEquals(0, p.flags & (WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON));
        assertEquals("02:32", digits());advance(1000);assertEquals("02:31", digits());
        t.pause(c);assertNull(overlay());
        service.destroy();service=null;
        start(0);
        assertEquals("02:31", digits());
        Countdown.read(c).reset(c);assertNull(overlay());
    }

    @Test public void screenOffStopsTicksAndWakeRecalculatesFromTheSameDeadline() {
        Countdown t = start(3_601_000);
        assertEquals("01:00:01", digits());
        Shadows.shadowOf(power).setIsInteractive(false);
        c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));advance(2200);
        assertEquals(View.GONE, overlay().getVisibility());
        assertEquals("01:00:01", digits());
        Shadows.shadowOf(power).setIsInteractive(true);
        c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));advance(0);
        assertEquals(View.VISIBLE, overlay().getVisibility());assertEquals("59:59", digits());
        t.reset(c);
    }

    @Test public void expiryRemovesWindowWithoutConsumingTheAlarm() {
        Countdown t = start(1500);
        advance(500);assertEquals("00:01", digits());
        advance(1000);assertNull(overlay());
        assertTrue(t.fire(c, t.generation, System.currentTimeMillis()));
        assertEquals(Countdown.RINGING, Countdown.read(c).phase);
        Notification done = TimerNotifications.finished(c,t.ringingAlarm());
        assertEquals("停止", done.actions[0].title);
        assertTrue(t.dismiss(c,t.ringing));assertNull(overlay());
    }

    @Test public void switchUsesExistingOverlayPermissionAndKeepsTimerWhenDisabled() {
        ShadowSettings.setCanDrawOverlays(false);
        var activity = Robolectric.buildActivity(MainActivity.class).setup();
        ArrayList<View> views = new ArrayList<>();
        activity.get().body.findViewsWithText(views, "残り時間を右上に表示", View.FIND_VIEWS_WITH_TEXT);
        Switch toggle = (Switch) views.get(0);
        assertFalse(toggle.isChecked());toggle.performClick();
        assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Shadows.shadowOf(activity.get()).getNextStartedActivity().getAction());
        activity.pause();ShadowSettings.setCanDrawOverlays(true);activity.resume();
        assertTrue(toggle.isChecked());
        Countdown t = start(60000);
        // The panel can rebuild as the persisted phase changes.
        advance(0);views.clear();activity.get().body.findViewsWithText(views,"残り時間を右上に表示",View.FIND_VIEWS_WITH_TEXT);
        ((Switch) views.get(0)).performClick();
        assertNull(overlay());assertEquals(Countdown.RUNNING,Countdown.read(c).phase);
        assertTrue(t.left() > 0);activity.pause().stop().destroy();
    }

    @Test public void stickyRestartUsesPersistedDeadlineAndStaleStartsCannotReviveIt() {
        Countdown t = start(3600000);
        assertEquals("01:00:00", digits());
        service.destroy();service = null;
        assertNull(overlay());advance(1700);
        service = Robolectric.buildService(CountdownOverlay.class).create();
        assertEquals(android.app.Service.START_STICKY,service.get().onStartCommand(null,0,2));
        assertEquals("59:59",digits());
        t.reset(c);
        assertNull(overlay());
        assertEquals(android.app.Service.START_NOT_STICKY,
                service.get().onStartCommand(new Intent(c,CountdownOverlay.class),0,3));
        assertNull(overlay());
        assertNull(Shadows.shadowOf(c.getSystemService(NotificationManager.class)).getNotification(TimerNotifications.OVERLAY_ID));
    }

    @Test public void updateRetiresTheOldIconAlarmAndLiveNoticeButKeepsExpiry() throws Exception {
        ShadowSettings.setCanDrawOverlays(false);
        Countdown t = Countdown.read(c);assertTrue(t.start(c, 60000));
        Timetable.prefs(c).edit().putBoolean("timer_status_icon",true).commit();
        Intent oldAction = new Intent(c, Reconcile.class).setAction("app.hiro.clock.TIMER_STATUS_ICON");
        PendingIntent stale = PendingIntent.getBroadcast(c,0,oldAction,Timetable.FLAGS);
        c.getSystemService(AlarmManager.class).setExact(AlarmManager.ELAPSED_REALTIME, 30000,stale);
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        Shadows.shadowOf(manager).setNotificationsEnabled(true);
        manager.notify(731, TimerNotifications.overlayService(c));
        new Reconcile().onReceive(c,new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
        assertNull(Shadows.shadowOf(manager).getNotification(731));
        assertFalse(Timetable.prefs(c).contains("timer_status_icon"));
        assertNull(PendingIntent.getBroadcast(c,0,oldAction,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_NO_CREATE));
        Alarm regular = Alarm.fresh();
        regular.due = System.currentTimeMillis() + 300_000;
        Timetable.install(c,regular);
        long regularDue = regular.due;
        new Reconcile().onReceive(c,new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
        assertEquals(regularDue,Timetable.load(c,regular.id).due);
        assertEquals(t.deadline,Countdown.read(c).deadline);
        assertEquals(2,Shadows.shadowOf(c.getSystemService(AlarmManager.class)).getScheduledAlarms().size());
        assertFalse(TimerNotifications.overlayService(c).extras.getBoolean("android.requestPromotedOngoing"));
        var pkg = c.getPackageManager().getPackageInfo(c.getPackageName(),PackageManager.GET_PERMISSIONS|PackageManager.GET_META_DATA);
        assertFalse(Arrays.asList(pkg.requestedPermissions).contains("android.permission.POST_PROMOTED_NOTIFICATIONS"));
        assertTrue(pkg.applicationInfo.metaData==null || !pkg.applicationInfo.metaData.containsKey("com.samsung.android.support.ongoing_activity"));
    }
}

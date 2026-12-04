package app.hiro.clocknext;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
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

    @Test public void overlayHasLargerControlsAndOnlyTakesTouchesWithinItsWindow() {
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
        assertEquals(57, pill.getMinimumHeight());
        assertEquals(30, pill.getChildAt(0).getLayoutParams().height);
        assertEquals(31.5f, ((TextView) pill.getChildAt(2)).getTextSize(), 0.1f);
        int alpha = ((android.graphics.drawable.GradientDrawable)pill.getBackground()).getColor().getDefaultColor() >>> 24;
        assertTrue(alpha * p.alpha / 255 > 0.78 && alpha * p.alpha / 255 < 1.0);
        assertEquals(0, p.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        assertTrue((p.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL) != 0);
        assertTrue((p.flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0);
        assertEquals(0, p.flags & (WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON));
        assertEquals("02:32", digits());advance(1000);assertEquals("02:31", digits());
        t.pause(c);assertNull(overlay());
        service.destroy();service=null;
        start(0);
        assertEquals("02:31", digits());
        Countdown.read(c).reset(c);assertNull(overlay());
    }

    private void touch(View view, long down, int action, float x, float y) {
        MotionEvent motion = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        view.dispatchTouchEvent(motion);
        motion.recycle();
    }

    @Test public void tapOpensDurationWheelsWithoutResettingAndOnlyRestartsOnApply() {
        Countdown current = start(152000);
        LinearLayout pill = overlay();
        long down = SystemClock.uptimeMillis();
        touch(pill,down,MotionEvent.ACTION_DOWN,40,24);advance(40);
        touch(pill,down,MotionEvent.ACTION_UP,40,24);
        Intent opened = Shadows.shadowOf(service.get()).getNextStartedActivity();
        assertNotNull(opened);
        assertEquals(TimerSettingsActivity.class.getName(), opened.getComponent().getClassName());
        assertEquals(opened.getComponent(), Shadows.shadowOf(TimerNotifications.overlayService(c).contentIntent).getSavedIntent().getComponent());
        var screen = Robolectric.buildActivity(TimerSettingsActivity.class, opened).setup();
        assertEquals(current.deadline, Countdown.read(c).deadline);
        ArrayList<View> matches = new ArrayList<>();
        screen.get().body.findViewsWithText(matches,"15分", View.FIND_VIEWS_WITH_TEXT);
        assertTrue(matches.stream().anyMatch(v -> v instanceof android.widget.Button && v.performClick()));
        assertEquals(current.deadline, Countdown.read(c).deadline);
        screen.recreate();
        matches.clear();screen.get().body.findViewsWithText(matches,"この時間で再スタート",View.FIND_VIEWS_WITH_TEXT);
        assertTrue(matches.stream().anyMatch(v -> v instanceof android.widget.Button && v.performClick()));
        Countdown replacement = Countdown.read(c);
        assertEquals(900000,replacement.duration);
        assertTrue(replacement.generation > current.generation);
        assertFalse(replacement.fire(c,current.generation,System.currentTimeMillis()));
        assertEquals(1,Shadows.shadowOf(c.getSystemService(AlarmManager.class)).getScheduledAlarms().size());
        screen.pause().stop().destroy();
    }

    @Test public void longPressMovesWindowAndRemembersReleaseWithoutOpeningSettings() {
        start(152000);advance(30);
        LinearLayout pill = overlay();
        var position = (WindowManager.LayoutParams) pill.getLayoutParams();
        int x = position.x, y = position.y;
        long down = SystemClock.uptimeMillis();
        touch(pill,down,MotionEvent.ACTION_DOWN,45,22);
        advance(ViewConfiguration.getLongPressTimeout()+100);
        touch(pill,down,MotionEvent.ACTION_MOVE,20,104);
        touch(pill,down,MotionEvent.ACTION_UP,20,104);
        assertEquals(x+25,position.x);assertEquals(y+82,position.y);
        assertNull(Shadows.shadowOf(service.get()).getNextStartedActivity());
        service.get().onConfigurationChanged(new Configuration(c.getResources().getConfiguration()));
        advance(30);pill = overlay();
        position = (WindowManager.LayoutParams) pill.getLayoutParams();
        assertEquals(x+25,position.x,1);assertEquals(y+82,position.y,1);
        down = SystemClock.uptimeMillis();
        touch(pill,down,MotionEvent.ACTION_DOWN,30,22);
        advance(ViewConfiguration.getLongPressTimeout()+100);
        touch(pill,down,MotionEvent.ACTION_MOVE,9000,-9000);
        touch(pill,down,MotionEvent.ACTION_UP,9000,-9000);
        assertEquals(0,position.x);assertEquals(0,position.y);
        assertNull(Shadows.shadowOf(service.get()).getNextStartedActivity());
    }

    @Test public void aCancelledDragRestoresThePositionAndAnEarlySwipeDoesNotMoveOrOpen() {
        start(152000);advance(40);
        LinearLayout pill = overlay();
        WindowManager.LayoutParams p = (WindowManager.LayoutParams)pill.getLayoutParams();
        int x = p.x, y = p.y;
        long down = SystemClock.uptimeMillis();
        touch(pill,down,MotionEvent.ACTION_DOWN,50,24);
        advance(20);touch(pill,down,MotionEvent.ACTION_MOVE,10,66);
        advance(ViewConfiguration.getLongPressTimeout()+100);
        touch(pill,down,MotionEvent.ACTION_UP,10,66);
        assertEquals(x,p.x);assertEquals(y,p.y);
        down=SystemClock.uptimeMillis();touch(pill,down,MotionEvent.ACTION_DOWN,50,24);
        advance(ViewConfiguration.getLongPressTimeout()+100);touch(pill,down,MotionEvent.ACTION_MOVE,20,88);
        assertTrue(p.y>y);touch(pill,down,MotionEvent.ACTION_CANCEL,20,88);
        assertEquals(x,p.x);assertEquals(y,p.y);
        assertNull(Shadows.shadowOf(service.get()).getNextStartedActivity());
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
        Intent oldAction = new Intent(c, Reconcile.class).setAction("app.hiro.clocknext.TIMER_STATUS_ICON");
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

    @Test public void unreadableSavedPositionUsesDefaultForThatAxisWithoutStoppingTheTimer(){
        Timetable.prefs(c).edit().putString("timer_overlay_right","invalid")
                .putFloat("timer_overlay_top",0.5f).commit();
        Countdown timer=start(60000);
        advance(30);
        LinearLayout pill=overlay();
        assertNotNull(pill);
        var p=(WindowManager.LayoutParams)pill.getLayoutParams();
        assertEquals(10,p.x);
        assertTrue(p.y>6);
        assertEquals(60000,timer.duration);
        assertEquals(Countdown.RUNNING,Countdown.read(c).phase);
        assertNotNull(c.getSystemService(AlarmManager.class).getNextAlarmClock());
    }

    @Test public void overlaySwitchStaysInSyncAcrossTwoVisibleTimerPanels(){
        var home=Robolectric.buildActivity(MainActivity.class).setup();
        var settings=Robolectric.buildActivity(TimerSettingsActivity.class).setup();
        try{
            ArrayList<View> fromHome=new ArrayList<>(),fromSettings=new ArrayList<>();
            home.get().body.findViewsWithText(fromHome,"残り時間を右上に表示",View.FIND_VIEWS_WITH_TEXT);
            settings.get().body.findViewsWithText(fromSettings,"残り時間を右上に表示",View.FIND_VIEWS_WITH_TEXT);
            Switch first=(Switch)fromHome.get(0),second=(Switch)fromSettings.get(0);
            assertTrue(first.isChecked());assertTrue(second.isChecked());
            second.performClick();advance(0);
            assertFalse(first.isChecked());assertFalse(second.isChecked());
            first.performClick();advance(0);
            assertTrue(second.isChecked());assertTrue(first.isChecked());
        }finally{
            settings.pause().stop().destroy();home.pause().stop().destroy();
        }
    }

    @Test public void permissionWithdrawnWhileOverlayIsVisibleRemovesOnlyTheOverlay(){
        Countdown original=start(60000);advance(30);assertNotNull(overlay());
        ShadowSettings.setCanDrawOverlays(false);
        android.app.AppOpsManager ops=c.getSystemService(android.app.AppOpsManager.class);
        Shadows.shadowOf(ops).setMode(android.app.AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,android.os.Process.myUid(),
            c.getPackageName(),android.app.AppOpsManager.MODE_IGNORED);
        advance(30);
        assertNull(overlay());
        assertNull(Shadows.shadowOf(c.getSystemService(NotificationManager.class)).getNotification(TimerNotifications.OVERLAY_ID));
        Countdown saved=Countdown.read(c);
        assertEquals(Countdown.RUNNING,saved.phase);
        assertEquals(original.deadline,saved.deadline);
        assertNotNull(c.getSystemService(AlarmManager.class).getNextAlarmClock());
    }

    @Test public void staleRestartButtonAtExpiryCannotSwallowTheTimerAlarm(){
        ShadowSettings.setCanDrawOverlays(false);
        Countdown timer=Countdown.read(c);assertTrue(timer.start(c,1000));
        var page=Robolectric.buildActivity(TimerSettingsActivity.class).setup();
        try{
            ArrayList<View> buttons=new ArrayList<>();
            page.get().body.findViewsWithText(buttons,"この時間で再スタート",View.FIND_VIEWS_WITH_TEXT);
            View button=buttons.get(0);
            org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(1000));
            assertTrue(button.performClick());
            Countdown saved=Countdown.read(c);assertEquals(timer.generation,saved.generation);
            assertTrue(saved.fire(c,timer.generation,System.currentTimeMillis()));
            assertTrue(saved.dismiss(c,timer.generation));
        }finally{page.pause().stop().destroy();}
    }

}

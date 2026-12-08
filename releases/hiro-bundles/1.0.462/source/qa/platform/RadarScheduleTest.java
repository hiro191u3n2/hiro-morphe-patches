package app.hiro.yradar;

import static org.junit.Assert.*;

import android.app.AlarmManager;
import android.app.Application;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.hardware.display.DisplayManagerGlobal;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Display;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowAlarmManager;
import org.robolectric.shadows.ShadowAlarmManager.ScheduledAlarm;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37}, application=Application.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class RadarScheduleTest {
    static final long FIVE = 300_000;
    static final String RADAR = RadarWidgetProvider.class.getName();
    static final String OTHER = "jp.co.yahoo.android.weather.feature.widget.LiveWidgetReceiver";
    private Application app;
    private PowerManager power;
    private DisplayManager displays;
    private AlarmManager alarms;
    private AppWidgetManager widgets;

    @Before public void setup() throws Exception {
        app = RuntimeEnvironment.getApplication();
        power = app.getSystemService(PowerManager.class);
        displays = app.getSystemService(DisplayManager.class);
        alarms = app.getSystemService(AlarmManager.class);
        widgets = AppWidgetManager.getInstance(app);
        RadarRenderer.calls.clear();
        RadarRenderer.lastSignal = null;
        RadarRenderer.block = null;
        ShadowAlarmManager.setAutoSchedule(false);
        ShadowAlarmManager.setCanScheduleExactAlarms(false);
        Shadows.shadowOf(power).setIsInteractive(true);
        Shadows.shadowOf(displays.getDisplay(Display.DEFAULT_DISPLAY)).setState(Display.STATE_ON);
        idle();
    }

    @After public void tearDown() throws Exception {
        RadarSchedule.get(app).stop();
        if (RadarRenderer.block != null) RadarRenderer.block.countDown();
        dropProcess();
    }

    private static void idle() { Shadows.shadowOf(Looper.getMainLooper()).idle(); }
    private static void advance(long ms) { Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); }
    private static Field field(String name) throws Exception {
        Field f = RadarSchedule.class.getDeclaredField(name); f.setAccessible(true); return f;
    }
    private void dropProcess() throws Exception {
        RadarSchedule old = (RadarSchedule)field("instance").get(null);
        if (old == null) return;
        ((Handler)field("main").get(old)).removeCallbacksAndMessages(null);
        if (field("panelRegistered").getBoolean(old))
            displays.unregisterDisplayListener((DisplayManager.DisplayListener)field("panelListener").get(old));
        if (field("powerRegistered").getBoolean(old))
            app.unregisterReceiver((BroadcastReceiver)field("powerListener").get(old));
        field("instance").set(null, null);
    }
    private void bind(int id, String provider) {
        AppWidgetProviderInfo info = new AppWidgetProviderInfo();
        info.provider = new ComponentName(app.getPackageName(), provider);
        Shadows.shadowOf(widgets).addBoundWidget(id, info);
    }
    private void init() { RadarSchedule.get(app).reconcile(false); idle(); }
    private void broadcast(String action) { app.sendBroadcast(new Intent(action)); idle(); }
    private void screen(boolean on) { Shadows.shadowOf(power).turnScreenOn(on); idle(); }
    private void panel(int state) throws Exception {
        Shadows.shadowOf(displays.getDisplay(Display.DEFAULT_DISPLAY)).setState(state);
        int event = DisplayManagerGlobal.class.getField("EVENT_DISPLAY_STATE_CHANGED").getInt(null);
        String name = android.os.Build.VERSION.SDK_INT >= 37 ? "handleDisplayEvents" : "handleDisplayEvent";
        Method dispatch = DisplayManagerGlobal.class.getDeclaredMethod(name, int.class, int.class, boolean.class);
        dispatch.setAccessible(true);
        dispatch.invoke(DisplayManagerGlobal.getInstance(), Display.DEFAULT_DISPLAY, event, false);
        idle();
    }
    private void consume(int... ids) throws Exception {
        int[] actual = RadarRenderer.calls.poll(2, TimeUnit.SECONDS);
        assertNotNull("renderer must run now", actual);
        Arrays.sort(actual); Arrays.sort(ids); assertArrayEquals(ids, actual);
        if (RadarRenderer.block == null) {
            // Completion returns from the real background worker to the main looper.
            for (int i = 0; i < 50 && field("active").get(RadarSchedule.get(app)) != null; ++i) {
                idle(); Thread.sleep(5);
            }
        }
        idle();
        assertTrue("duplicate network fetch", RadarRenderer.calls.isEmpty());
    }
    private List<ScheduledAlarm> alarms() {
        return Shadows.shadowOf(alarms).getScheduledAlarms().stream().filter(a ->
            a.operation != null && RadarSchedule.TICK.equals(Shadows.shadowOf(a.operation).getSavedIntent().getAction())
        ).collect(Collectors.toList());
    }
    private ScheduledAlarm nonwaking() {
        assertEquals(1, alarms().size());
        ScheduledAlarm a = alarms().get(0);
        assertEquals(AlarmManager.ELAPSED_REALTIME, a.getType());
        assertFalse(a.isAllowWhileIdle());
        assertTrue(Shadows.shadowOf(a.operation).isImmutable());
        return a;
    }

    @Test public void fiveMinuteCadenceDoesNotRequestLiveWeatherOrDuplicateAtCoincidentAlarm() throws Exception {
        bind(41, OTHER); bind(17, RADAR); bind(22, RADAR);
        init(); consume(17,22);
        assertEquals(SystemClock.elapsedRealtime()+FIVE, nonwaking().getTriggerAtMs());
        advance(FIVE-1); assertTrue(RadarRenderer.calls.isEmpty());
        advance(1); consume(17,22);
        RadarSchedule.get(app).alarmFired(); broadcast(Intent.ACTION_USER_PRESENT);
        assertTrue(RadarRenderer.calls.isEmpty());
        advance(FIVE); consume(17,22);
    }

    @Test public void offCancelsInFlightAndIgnoresRepeatedAlarmThenWakeFetchesImmediately() throws Exception {
        bind(72, RADAR); RadarRenderer.block = new CountDownLatch(1); init(); consume(72);
        CancellationSignal inFlight = RadarRenderer.lastSignal;
        screen(false); assertTrue(inFlight.isCanceled());
        RadarRenderer.block = null;
        advance(2*FIVE); RadarSchedule.get(app).alarmFired(); idle();
        assertTrue(RadarRenderer.calls.isEmpty()); nonwaking();
        screen(true); consume(72);
        broadcast(Intent.ACTION_SCREEN_ON); broadcast(Intent.ACTION_USER_PRESENT);
        assertTrue(RadarRenderer.calls.isEmpty());
        advance(FIVE-1); assertTrue(RadarRenderer.calls.isEmpty()); advance(1); consume(72);
    }

    @Test public void alwaysOnDisplaySkipsPlacementAndDisplayAloneRecovers() throws Exception {
        panel(Display.STATE_DOZE);
        bind(7, RADAR); init(); assertTrue(RadarRenderer.calls.isEmpty());
        advance(FIVE); RadarSchedule.get(app).alarmFired(); idle(); assertTrue(RadarRenderer.calls.isEmpty());
        panel(Display.STATE_ON); consume(7);
        broadcast(Intent.ACTION_SCREEN_ON); assertTrue(RadarRenderer.calls.isEmpty());
        panel(Display.STATE_DOZE_SUSPEND); advance(FIVE); assertTrue(RadarRenderer.calls.isEmpty());
        panel(Display.STATE_ON); consume(7);
    }

    @Test public void coldRestartKeepsDeadlineThenColdWakeRecoversAfterOffProcessDeath() throws Exception {
        bind(3, RADAR); init(); consume(3);
        long deadline = nonwaking().getTriggerAtMs();
        advance(50_000); dropProcess(); init(); assertTrue(RadarRenderer.calls.isEmpty());
        assertEquals(deadline, nonwaking().getTriggerAtMs());
        screen(false); ScheduledAlarm a = nonwaking(); dropProcess();
        Shadows.shadowOf(power).setIsInteractive(true);
        Shadows.shadowOf(alarms).fireAlarm(a); idle(); consume(3);
    }

    @Test public void noRadarWidgetsNeverScheduleOrReceivePowerEvents() throws Exception {
        bind(1, OTHER); init(); screen(false); screen(true); advance(2*FIVE);
        assertTrue(RadarRenderer.calls.isEmpty()); assertTrue(alarms().isEmpty());
        assertFalse(field("panelRegistered").getBoolean(RadarSchedule.get(app)));
        assertFalse(field("powerRegistered").getBoolean(RadarSchedule.get(app)));
    }

    @Test public void removingLastRadarReleasesListenersAndCancelsPendingFetch() throws Exception {
        bind(2, RADAR); RadarRenderer.block = new CountDownLatch(1); init(); consume(2);
        bind(2, OTHER);
        new RadarWidgetProvider().onDisabled(app);
        assertTrue(RadarRenderer.lastSignal.isCanceled()); assertTrue(alarms().isEmpty());
        screen(false); screen(true); advance(2*FIVE); assertTrue(RadarRenderer.calls.isEmpty());
    }
}

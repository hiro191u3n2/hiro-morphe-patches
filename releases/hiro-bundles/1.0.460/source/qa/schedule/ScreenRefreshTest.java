import android.app.AlarmManager;
import android.app.Application;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.hardware.display.DisplayManager;
import android.hardware.display.DisplayManagerGlobal;
import android.view.Display;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.UserManager;
import android.provider.Settings;

import jp.co.yahoo.android.weather.feature.widget.LiveWidgetReceiver;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.Implementation;
import org.robolectric.shadows.ShadowAppWidgetManager;
import org.robolectric.shadows.ShadowAlarmManager;
import org.robolectric.shadows.ShadowAlarmManager.ScheduledAlarm;
import org.robolectric.shadows.ShadowSystemClock;
import java.lang.reflect.Field;
import java.time.Duration;
import java.util.*;
import static org.junit.Assert.*;

/** Runs the production scheduler using Android 16/17 platform alarms, power and broadcasts.
 * Work enqueue/cancel are recorded at the exact production bridge boundary. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37},application=Application.class,shadows={ScreenRefreshTest.CountingWidgetManager.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class ScreenRefreshTest {
    @Implements(AppWidgetManager.class)
    public static class CountingWidgetManager extends ShadowAppWidgetManager {
        static int reads;static boolean unavailable, empty;
        @Implementation @Override protected int[] getAppWidgetIds(ComponentName provider){
            reads++;
            if(unavailable)throw new IllegalStateException("widget service starting");
            if(empty)return new int[0];
            return super.getAppWidgetIds(provider);
        }
    }
    static final String LIVE = "jp.co.yahoo.android.weather.feature.widget.LiveWidgetReceiver";
    static final String FORECAST = "jp.co.yahoo.android.weather.feature.widget.ForecastWidgetReceiver";
    static final String TICK = "jp.co.yahoo.android.weather.type1.HIRO_LIVE_DUE";
    static final long TEN=600_000;
    Application app;
    AlarmManager alarms;
    PowerManager power;
    AppWidgetManager widgets;

    // Lose only process-owned Java receivers/handlers/singleton. The platform clock, bound
    // widget IDs, persisted scheduler preferences and system-held PendingIntent survive.
    static void dropProcess() throws Exception{
        Field instance=HiroLiveSchedule.class.getDeclaredField("instance");instance.setAccessible(true);
        Object old=instance.get(null);if(old==null)return;
        Field main=old.getClass().getDeclaredField("main");main.setAccessible(true);
        ((Handler)main.get(old)).removeCallbacksAndMessages(null);
        Field cx=old.getClass().getDeclaredField("app");cx.setAccessible(true);
        Field receiver=old.getClass().getDeclaredField("powerEvents");receiver.setAccessible(true);
        try{((Context)cx.get(old)).unregisterReceiver((BroadcastReceiver)receiver.get(old));}
        catch(IllegalArgumentException notRegistered){}
        try{
            Field displayEvents=old.getClass().getDeclaredField("displayEvents");displayEvents.setAccessible(true);
            ((Context)cx.get(old)).getSystemService(DisplayManager.class).unregisterDisplayListener((DisplayManager.DisplayListener)displayEvents.get(old));
        }catch(NoSuchFieldException notUsedInControl){}
        instance.set(null,null);
    }
    @After public void tearDownProcess() throws Exception{dropProcess();}
    @Before public void setup() throws Exception{
        dropProcess();CountingWidgetManager.empty=false;HiroLiveRefreshWork.holdCommit=false;CountingWidgetManager.reads=0;CountingWidgetManager.unavailable=false;
        app=RuntimeEnvironment.getApplication();power=app.getSystemService(PowerManager.class);
        alarms=app.getSystemService(AlarmManager.class);widgets=AppWidgetManager.getInstance(app);
        // Robolectric supplies a synthetic host process label; model this as the app's main
        // process for the Application.onCreate path. A separate test sets a secondary label.
        app.getApplicationInfo().processName=Application.getProcessName();
        ShadowAlarmManager.setAutoSchedule(false);
        ShadowAlarmManager.setCanScheduleExactAlarms(false);
        Shadows.shadowOf(power).setIsInteractive(true);
        Display display=app.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);Shadows.shadowOf(display).setState(Display.STATE_ON);idle();
        HiroLiveOfflineDraw.calls=HiroLiveOfflineDraw.cancels=0;
        HiroLiveRefreshWork.calls.clear();HiroLiveRefreshWork.cancelCount=0;
        HiroLiveRefreshWork.accepted=true;HiroLiveRefreshWork.throwing=false;
        LiveWidgetReceiver.receives=LiveWidgetReceiver.consumed=0;
        Shadows.shadowOf(app.getSystemService(UserManager.class)).setUserUnlocked(true);
    }
    static void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
    static void advance(long ms){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));}
    static void dormantTime(long ms){ShadowSystemClock.advanceBy(Duration.ofMillis(ms));}
    void bind(int id,String provider){
        AppWidgetProviderInfo info=new AppWidgetProviderInfo();info.provider=new ComponentName(app.getPackageName(),provider);
        Shadows.shadowOf(widgets).addBoundWidget(id,info);
    }
    void init(){HiroLiveSchedule.initialize(app);idle();}
    void power(boolean on){Shadows.shadowOf(power).turnScreenOn(on);idle();}
    void event(String action){app.sendBroadcast(new Intent(action));idle();}
    List<ScheduledAlarm> scheduled(){
        List<ScheduledAlarm> ours=new ArrayList<>();
        for(ScheduledAlarm a:Shadows.shadowOf(alarms).getScheduledAlarms()){
            if(a.operation!=null&&TICK.equals(Shadows.shadowOf(a.operation).getSavedIntent().getAction()))ours.add(a);
        }
        return ours;
    }
    ScheduledAlarm singleton(){
        List<ScheduledAlarm> list=scheduled();assertEquals("expected just one app refresh alarm",1,list.size());
        ScheduledAlarm a=list.get(0);
        assertEquals(AlarmManager.ELAPSED_REALTIME,a.getType());
        assertFalse("must not wake or allow while idle",a.isAllowWhileIdle());
        assertTrue("immutable",Shadows.shadowOf(a.operation).isImmutable());
        Intent i=Shadows.shadowOf(a.operation).getSavedIntent();
        assertEquals(new ComponentName(app.getPackageName(),LIVE),i.getComponent());
        assertTrue(a.getTriggerAtMs()>=SystemClock.elapsedRealtime());
        return a;
    }
    int calls(){return HiroLiveRefreshWork.calls.size();}
    void lastIds(int... ids){
        assertTrue("no refresh",calls()>0);
        int[] actual=HiroLiveRefreshWork.calls.get(calls()-1).clone();Arrays.sort(actual);Arrays.sort(ids);
        assertArrayEquals(ids,actual);
    }
    void tick(ScheduledAlarm a) throws Exception{
        Shadows.shadowOf(alarms).fireAlarm(a);idle();
        assertTrue("scheduled PendingIntent must reach the live manifest receiver",LiveWidgetReceiver.consumed>0);
    }
    @Test public void noInstalledLiveWidgetNeverStartsWeatherWork(){
        bind(44,FORECAST);init();init();
        power(false);advance(3*TEN);power(true);event(Intent.ACTION_USER_PRESENT);advance(3*TEN);
        assertEquals(0,calls());assertTrue(scheduled().isEmpty());
        assertTrue("no screen listener retained",
            Shadows.shadowOf(app).getReceiversForIntent(new Intent(Intent.ACTION_SCREEN_ON)).isEmpty());
    }
    @Test public void steadyInteractiveTenMinutesIncludesOnlyCurrentWidgets(){
        bind(22,LIVE);bind(98,FORECAST);bind(17,LIVE);init();init();
        singleton();int start=calls();
        advance(TEN-1);assertEquals("no early refresh",start,calls());
        advance(1);assertEquals(start+1,calls());lastIds(17,22);
        advance(TEN);assertEquals(start+2,calls());lastIds(17,22);
        init();singleton();
        assertEquals(1,Shadows.shadowOf(app).getReceiversForIntent(new Intent(Intent.ACTION_SCREEN_ON)).size());
    }
    @Test public void screenOffSuppressesStaleDueAndTenMinuteHandlerEvenIfCpuIsAwake() throws Exception{
        bind(7,LIVE);init();int start=calls();
        power(false);assertFalse(HiroLiveSchedule.interactive(app));assertTrue(HiroLiveRefreshWork.cancelCount>0);
        ScheduledAlarm recovery=singleton();
        dormantTime(Math.max(0,recovery.getTriggerAtMs()-SystemClock.elapsedRealtime()));tick(recovery);
        assertEquals(start,calls());ScheduledAlarm next=singleton();
        assertTrue("sleep watchdog at least 10 min",next.getTriggerAtMs()-SystemClock.elapsedRealtime()>=TEN);
        advance(2*TEN);assertEquals(start,calls());
        power(true);assertEquals(start+1,calls());lastIds(7);
        event(Intent.ACTION_SCREEN_ON);event(Intent.ACTION_USER_PRESENT);assertEquals(start+1,calls());
        advance(TEN-1);assertEquals(start+1,calls());advance(1);assertEquals(start+2,calls());
    }
    @Test public void competingTimerAlarmUnlockAndInitializeCoalesce() throws Exception{
        bind(77,LIVE);init();
        int start=calls();ScheduledAlarm last=singleton();
        // Deliver the same operation late after the main-thread timer already ran.
        Intent old=new Intent(Shadows.shadowOf(last.operation).getSavedIntent());
        advance(TEN);assertEquals(start+1,calls());
        assertTrue(HiroLiveSchedule.receive(null,app,old));event(Intent.ACTION_USER_PRESENT);init();
        assertEquals(start+1,calls());singleton();
        power(false);power(true);assertEquals(start+2,calls());
        power(false);power(true);assertEquals("each genuine power-on triggers refresh",start+3,calls());
    }
    @Test public void coldProcessRestoresElapsedCadenceWithoutDuplicateFetch() throws Exception{
        bind(12,LIVE);init();assertEquals(1,calls());ScheduledAlarm due=singleton();
        long deadline=due.getTriggerAtMs();
        advance(2*60_000L);dropProcess();init();
        assertEquals(1,calls());assertEquals(deadline,singleton().getTriggerAtMs());
        advance(deadline-SystemClock.elapsedRealtime());assertEquals(2,calls());lastIds(12);
    }
    @Test public void coldWakeRecoversFromSystemRetainedPendingIntent() throws Exception{
        bind(15,LIVE);init();power(false);ScheduledAlarm alarm=singleton();int start=calls();
        dropProcess();Shadows.shadowOf(power).setIsInteractive(true);
        dormantTime(Math.max(1,alarm.getTriggerAtMs()-SystemClock.elapsedRealtime()));
        // No dynamic listener remains; this is the Android-provided fallback route.
        tick(alarm);assertEquals(start+1,calls());lastIds(15);singleton();
        event(Intent.ACTION_USER_PRESENT);assertEquals(start+1,calls());
    }
    @Test public void offWatchdogThenProcessDeathKeepsTenMinuteRecovery() throws Exception {
        bind(15,LIVE);init();power(false);
        ScheduledAlarm off=singleton();
        dormantTime(off.getTriggerAtMs()-SystemClock.elapsedRealtime());
        int start=calls();tick(off);
        ScheduledAlarm recovery=singleton();
        assertEquals(start,calls());
        assertEquals(TEN,recovery.getTriggerAtMs()-SystemClock.elapsedRealtime());
        assertEquals(TEN,recovery.getWindowLengthMs());
        dropProcess();Shadows.shadowOf(power).setIsInteractive(true);
        dormantTime(recovery.getTriggerAtMs()-SystemClock.elapsedRealtime());
        tick(recovery);assertEquals(start+1,calls());lastIds(15);
    }
    @Test public void exactAccessUsesNonWakingAlarmSurvivingProcessDeath() throws Exception {
        ShadowAlarmManager.setCanScheduleExactAlarms(true);
        bind(15,LIVE);init();int start=calls();
        ScheduledAlarm due=singleton();
        assertEquals(0L,due.getWindowLengthMs());
        dropProcess();
        dormantTime(due.getTriggerAtMs()-SystemClock.elapsedRealtime());
        tick(due);assertEquals(start+1,calls());lastIds(15);
        assertEquals(0L,singleton().getWindowLengthMs());
    }
    @Test public void lockedProfileKeepsBoundWidgetAndRecoversOnUserUnlocked() throws Exception{
        bind(22,LIVE);init();power(false);dropProcess();
        UserManager um=app.getSystemService(UserManager.class);
        Shadows.shadowOf(um).setUserUnlocked(false);int start=calls();init();
        assertEquals(start,calls());singleton();
        Shadows.shadowOf(power).setIsInteractive(true);Shadows.shadowOf(um).setUserUnlocked(true);
        event(Intent.ACTION_USER_UNLOCKED);assertEquals(start+1,calls());lastIds(22);
    }
    @Test public void rebootInvalidatesOldElapsedDeadline() throws Exception{
        bind(31,LIVE);init();int start=calls();dropProcess();Settings.Global.putInt(app.getContentResolver(),Settings.Global.BOOT_COUNT,9);
        init();assertEquals(start+1,calls());lastIds(31);
    }
    @Test public void enqueueFailureRetriesOnScreenAndOffCancelsRetry(){
        bind(31,LIVE);HiroLiveRefreshWork.accepted=false;init();assertEquals(1,calls());
        advance(59_999);assertEquals(1,calls());
        advance(1);assertEquals(2,calls());
        power(false);advance(TEN);assertEquals(2,calls());HiroLiveRefreshWork.accepted=true;
        power(true);assertEquals(3,calls());advance(TEN);assertEquals(4,calls());
    }
    @Test public void sharedLocationRemainsAvailableToOtherModernProviders(){
        bind(77,LIVE);power(false);assertFalse(HiroSharedWidgetLocation.needed(app));power(true);assertTrue(HiroSharedWidgetLocation.needed(app));power(false);
        for(String target:new String[]{"ForecastWidgetReceiver","RadarWidgetReceiver","GraphWidgetReceiver","WeugcWidgetReceiver"}){
            bind(8,"jp.co.yahoo.android.weather.feature.widget."+target);
            assertTrue("shared location for "+target,HiroSharedWidgetLocation.needed(app));
            bind(8,LIVE);assertFalse(HiroSharedWidgetLocation.needed(app));
        }
    }
    // Robolectric's device adapter emits just the "basic" flag when setState changes.
    // Enter through the framework's real display event dispatcher with the platform state flag
    // as the display service does; the production listener is never called directly here.
    void signalDisplay(String flag,int id) throws ReflectiveOperationException {
        Class<?> global=DisplayManagerGlobal.class;
        int api = android.os.Build.VERSION.SDK_INT;
        String event = api < 36 && flag.equals("EVENT_DISPLAY_STATE_CHANGED")
                ? "EVENT_DISPLAY_CHANGED" : flag;
        int bit = global.getField(event).getInt(null);
        if (api < 35) {
            java.lang.reflect.Method deliver = global.getDeclaredMethod("handleDisplayEvent", int.class, int.class);
            deliver.setAccessible(true);
            deliver.invoke(DisplayManagerGlobal.getInstance(), id, bit);
        } else {
            String name = api >= 37 ? "handleDisplayEvents" : "handleDisplayEvent";
            java.lang.reflect.Method deliver = global.getDeclaredMethod(name, int.class, int.class, boolean.class);
            deliver.setAccessible(true);
            deliver.invoke(DisplayManagerGlobal.getInstance(), id, bit, false);
        }
        idle();
    }
    void panel(int state) throws ReflectiveOperationException {
        Display display=app.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        Shadows.shadowOf(display).setState(state);
        signalDisplay("EVENT_DISPLAY_STATE_CHANGED",Display.DEFAULT_DISPLAY);
        assertEquals(state,display.getState());
    }
    @Test public void defaultPanelOffDozeAndAodSuspendWhileCpuRemainsInteractive() throws Exception {
        bind(52,LIVE);init();int start=calls();
        for(int state:new int[]{Display.STATE_OFF,Display.STATE_DOZE,Display.STATE_DOZE_SUSPEND,Display.STATE_ON_SUSPEND,Display.STATE_UNKNOWN}){
            panel(state);assertTrue(power.isInteractive());assertFalse("panel state "+state,HiroLiveSchedule.interactive(app));
            advance(2*TEN);HiroLiveSchedule.receive(null,app,new Intent(TICK));idle();assertEquals(start,calls());
            assertTrue("sleep keeps a single non-wake alarm",scheduled().size()==1);
        }
        panel(Display.STATE_ON);assertEquals("proximity release refreshes without SCREEN_ON",start+1,calls());lastIds(52);
        event(Intent.ACTION_SCREEN_ON);assertEquals(start+1,calls());
    }
    @Test public void eitherScreenWakeOrderingProducesASingleFreshRequest() throws Exception {
        bind(52,LIVE);init();int start=calls();
        panel(Display.STATE_DOZE);power(false);
        panel(Display.STATE_ON);assertEquals(start,calls());power(true);assertEquals(start+1,calls());
        power(false);panel(Display.STATE_OFF);power(true);assertEquals(start+1,calls());
        panel(Display.STATE_ON);assertEquals(start+2,calls());lastIds(52);singleton();
    }
    @Test public void brightnessOnlyAndDuplicateStateEventsDoNotRunRefreshOrReconcile() throws Exception{
        bind(52,LIVE);init();int start=calls();long due=singleton().getTriggerAtMs();
        int queryCount=CountingWidgetManager.reads;assertTrue(queryCount>0);
        for(int i=0;i<5;i++){
            signalDisplay("EVENT_DISPLAY_BRIGHTNESS_CHANGED",Display.DEFAULT_DISPLAY);
            signalDisplay("EVENT_DISPLAY_STATE_CHANGED",Display.DEFAULT_DISPLAY);
        }
        assertEquals(start,calls());assertEquals(due,singleton().getTriggerAtMs());
        assertEquals("unchanged display should not query widget ids again",queryCount,CountingWidgetManager.reads);
    }
    @Test public void pairedPowerEventsDeferredUntilPanelIsAlreadyOnStillRefreshOnce(){
        bind(52,LIVE);init();int start=calls(), canceled=HiroLiveRefreshWork.cancelCount;
        // The system reports a contiguous past sleep/wake after delivering both late.
        event(Intent.ACTION_SCREEN_OFF);event(Intent.ACTION_SCREEN_ON);event(Intent.ACTION_USER_PRESENT);
        assertEquals(start+1,calls());assertEquals(canceled,HiroLiveRefreshWork.cancelCount);lastIds(52);
    }
    @Test public void anObservedPanelCycleAndItsDeferredPowerPairAreOnlyOneWake() throws Exception {
        bind(52,LIVE);init();int start=calls();panel(Display.STATE_OFF);panel(Display.STATE_ON);
        assertEquals(start+1,calls());
        event(Intent.ACTION_SCREEN_OFF);event(Intent.ACTION_SCREEN_ON);event(Intent.ACTION_USER_PRESENT);
        assertEquals(start+1,calls());
    }
    @Test public void newDeferredCycleAfterScreenFirstWakeIsNotLost() throws Exception {
        bind(52,LIVE);init();int start=calls();
        power(false);panel(Display.STATE_OFF);power(true);panel(Display.STATE_ON);
        assertEquals(start+1,calls());advance(5_000);
        event(Intent.ACTION_SCREEN_OFF);event(Intent.ACTION_SCREEN_ON);event(Intent.ACTION_USER_PRESENT);
        assertEquals(start+2,calls());lastIds(52);
    }
    @Test public void muchLaterIndependentScreenCycleIsNotSuppressedByEarlierProximityWake() throws Exception {
        bind(52,LIVE);init();
        // Proximity can re-light the display without a corresponding protected SCREEN_ON.
        // A later independent coalesced pair should request a refresh in its own right.
        for(long elapsed:new long[]{6_000,11*60_000L}){
            panel(Display.STATE_OFF);panel(Display.STATE_ON);
            advance(elapsed);int start=calls();event(Intent.ACTION_SCREEN_OFF);event(Intent.ACTION_SCREEN_ON);
            assertEquals(start+1,calls());lastIds(52);
        }
    }
    @Test public void secondaryDisplayUpdatesDoNotReconcileThePrimary() throws Exception {
        bind(52,LIVE);init();int start=calls(),reads=CountingWidgetManager.reads;
        int external=org.robolectric.shadows.ShadowDisplayManager.addDisplay("w600dp-h480dp-xhdpi");
        Display other=app.getSystemService(DisplayManager.class).getDisplay(external);Shadows.shadowOf(other).setState(Display.STATE_OFF);
        signalDisplay("EVENT_DISPLAY_STATE_CHANGED",external);
        assertEquals(start,calls());assertEquals(reads,CountingWidgetManager.reads);
        org.robolectric.shadows.ShadowDisplayManager.removeDisplay(external);
    }
    @Test public void sharedPeriodicWorkerDoesNotStartAnotherLiveUpdateEarly(){
        bind(52,LIVE);init();int start=calls();advance(TEN/2);
        assertEquals(Boolean.TRUE,HiroSharedWidgetLocation.periodicLive(app));idle();assertEquals(start,calls());
        advance(TEN/2);assertEquals(start+1,calls());
    }
    @Test public void addingOrRemovingCurrentIdsReplacesOnlyTheirPendingWorkEvenAfterRestart() throws Exception{
        bind(5,LIVE);init();int start=calls();lastIds(5);
        dropProcess();bind(18,LIVE);init();assertEquals(start+1,calls());lastIds(5,18);int canceled=HiroLiveRefreshWork.cancelCount;
        assertTrue("stale queued id set cancelled",canceled>0);
        bind(5,FORECAST);HiroLiveSchedule.receive(null,app,new Intent(AppWidgetManager.ACTION_APPWIDGET_DELETED));idle();
        assertEquals(start+2,calls());lastIds(18);assertTrue(HiroLiveRefreshWork.cancelCount>canceled);
    }
    @Test public void widgetServiceFailureWithALiveScheduleRetriesWhenAvailable(){
        bind(5,LIVE);init();int start=calls();advance(TEN/2);CountingWidgetManager.unavailable=true;
        init();assertEquals(start,calls());CountingWidgetManager.unavailable=false;
        advance(TEN/2);assertEquals(start+1,calls());lastIds(5);
    }
    @Test public void applicationStartupInAnotherProcessSkipsTimers(){
        bind(5,LIVE);String original=app.getApplicationInfo().processName;
        app.getApplicationInfo().processName=original+".other";
        init();assertEquals(0,calls());assertTrue(scheduled().isEmpty());
        app.getApplicationInfo().processName=original;init();assertEquals(1,calls());
    }
    @Test public void disabledLastWidgetCancelsWithoutChangingForecastLifecycle(){
        bind(4,LIVE);bind(5,LIVE);bind(30,FORECAST);init();singleton();
        bind(4,FORECAST);
        assertFalse(HiroLiveSchedule.receive(null,app,new Intent(AppWidgetManager.ACTION_APPWIDGET_DELETED)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,4)));
        idle();singleton();
        bind(5,FORECAST);
        assertFalse(HiroLiveSchedule.receive(null,app,new Intent(AppWidgetManager.ACTION_APPWIDGET_DISABLED)));
        idle();int after=calls();assertTrue(scheduled().isEmpty());
        power(false);power(true);advance(TEN*2);
        assertEquals(after,calls());
        assertFalse(HiroLiveSchedule.receive(null,app,new Intent("qa.unrelated.action")));
    }

    @Test public void firstPlacementRetriesDiscoveryAfterWidgetServiceReturns() {
        bind(91,LIVE);
        CountingWidgetManager.unavailable=true;
        HiroLiveSchedule.receive(null,app,new Intent(AppWidgetManager.ACTION_APPWIDGET_ENABLED));idle();
        assertEquals(0,calls());
        CountingWidgetManager.unavailable=false;
        advance(60_000);
        assertEquals(1,calls());lastIds(91);
    }
    @Test public void firstLockedPlacementRecoversOnUnlockAndSurvivesProcessLoss() throws Exception {
        bind(92,LIVE);
        UserManager users=app.getSystemService(UserManager.class);
        Shadows.shadowOf(users).setUserUnlocked(false);
        HiroLiveSchedule.receive(null,app,new Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE));idle();
        assertEquals(0,calls());
        dropProcess();init();
        Shadows.shadowOf(users).setUserUnlocked(true);
        event(Intent.ACTION_USER_UNLOCKED);
        assertEquals(1,calls());lastIds(92);
    }
    @Test public void coldStartupTransientFailureRecoversAndConfirmedEmptyStops() {
        CountingWidgetManager.unavailable=true;init();
        CountingWidgetManager.unavailable=false;
        bind(93,LIVE);advance(60_000);
        assertEquals(1,calls());lastIds(93);
        bind(93,FORECAST);
        HiroLiveSchedule.receive(null,app,new Intent(AppWidgetManager.ACTION_APPWIDGET_DISABLED));idle();
        assertTrue(scheduled().isEmpty());
    }
    @Test public void sharedLocationPreservesOriginalDecisionWhenWidgetServiceIsUnavailable() {
        bind(94,FORECAST);power(false);CountingWidgetManager.unavailable=true;
        assertTrue(HiroSharedWidgetLocation.needed(app));
    }
    // The real worker callback is injected at the validated start of its non-resumed work path.
    // Older production revisions have no callback and therefore leave the original deadline.
    void simulateScheduledWorkerStarting() throws Exception {
        try {HiroLiveSchedule.class.getDeclaredMethod("workerStarted",Context.class).invoke(null,app);}
        catch(NoSuchMethodException absentInPriorRelease) {}
    }
    @Test public void delayedConnectedWorkerRebasesTenMinutesAfterExecutionAcrossRestart() throws Exception {
        bind(95,LIVE);init();assertEquals(1,calls());
        // WorkManager kept the request offline and started it one second before the old timer.
        advance(TEN-1_000);simulateScheduledWorkerStarting();
        dropProcess();init();advance(1_000);
        assertEquals("avoid immediately repeating the reconnect fetch",1,calls());
        advance(TEN-1_001);assertEquals(1,calls());
        advance(1);assertEquals(2,calls());lastIds(95);
    }
    @Test public void ordinaryWorkerDelaysKeepTheSameTenMinuteGridAcrossRepeatedStarts() throws Exception {
        bind(109,LIVE);init();
        long origin=SystemClock.elapsedRealtime();
        for(int slot=1;slot<=4;slot++){
            long delay=new long[]{120_000,180_000,60_000,150_000}[slot-1];
            advance(delay);simulateScheduledWorkerStarting();
            if(slot==2){dropProcess();init();}
            advance(TEN-delay-1);
            assertEquals("no early fetch in slot "+slot,slot,calls());
            advance(1);
            assertEquals("ten-minute deadline for slot "+slot,slot+1,calls());
            assertEquals(origin+(slot+1)*TEN,singleton().getTriggerAtMs());
        }
    }
    @Test public void delayedSystemDeliveryRestoresTheTenMinuteGridWithoutBacklog() throws Exception {
        bind(113,LIVE);init();
        long origin=SystemClock.elapsedRealtime();
        for(int slot=1;slot<=3;slot++){
            ScheduledAlarm due=singleton();
            dropProcess();
            long delayedBy=new long[]{120_000,180_000,60_000}[slot-1];
            long target=origin+slot*TEN+delayedBy;
            dormantTime(target-SystemClock.elapsedRealtime());
            tick(due);
            assertEquals("single submission after late system delivery",slot+1,calls());
            assertEquals("next original grid deadline",origin+(slot+1)*TEN,singleton().getTriggerAtMs());
        }
    }

    @Test public void uncommittedDatabaseHandoffRecoversOneMinuteAfterColdAlarm() throws Exception {
        bind(123,LIVE);init();assertEquals(1,calls());
        ScheduledAlarm first=singleton();
        dropProcess();
        dormantTime(first.getTriggerAtMs()-SystemClock.elapsedRealtime());
        HiroLiveRefreshWork.holdCommit=true;
        tick(first);assertEquals(2,calls());
        long original=SystemClock.elapsedRealtime();
        assertEquals(original+60_000,singleton().getTriggerAtMs());
        assertEquals(original+60_000,HiroLiveSchedule.preferences(app).getLong("nextElapsed",0));
        // The in-memory callback is lost before WorkManager persists the request.
        dropProcess();init();
        advance(59_999);assertEquals(2,calls());
        HiroLiveRefreshWork.holdCommit=false;
        advance(1);assertEquals(3,calls());lastIds(123);
        assertEquals("the recovered handoff preserves the original slot",original+TEN,singleton().getTriggerAtMs());
    }
    @Test public void delayedDatabaseCommitAdvancesOnlyTheCurrentAwakeSubmission() {
        bind(124,LIVE);HiroLiveRefreshWork.holdCommit=true;init();
        long start=SystemClock.elapsedRealtime();
        Runnable firstCommit=HiroLiveRefreshWork.lastCommit;
        assertEquals(start+60_000,singleton().getTriggerAtMs());
        power(false);power(true);
        Runnable nextCommit=HiroLiveRefreshWork.lastCommit;
        firstCommit.run();idle();assertEquals(start+60_000,singleton().getTriggerAtMs());
        advance(7000);nextCommit.run();idle();
        assertEquals("database delay must not shift fetch phase",start+TEN,singleton().getTriggerAtMs());
        advance(TEN-7_000);Runnable late=HiroLiveRefreshWork.lastCommit;
        bind(124,FORECAST);HiroLiveSchedule.receive(null,app,new Intent(AppWidgetManager.ACTION_APPWIDGET_DISABLED));idle();
        late.run();idle();assertTrue(scheduled().isEmpty());
    }
    @Test public void transientEmptyInventoryOnColdAlarmRecoversPreviousWidgets() throws Exception {
        bind(125,LIVE);init();ScheduledAlarm due=singleton();
        dropProcess();dormantTime(due.getTriggerAtMs()-SystemClock.elapsedRealtime());
        CountingWidgetManager.empty=true;
        tick(due);assertEquals(1,calls());
        long retry=SystemClock.elapsedRealtime()+60_000;
        assertEquals(retry,singleton().getTriggerAtMs());
        advance(20_000);dropProcess();init();
        assertEquals("restart cannot postpone membership check",retry,singleton().getTriggerAtMs());
        CountingWidgetManager.empty=false;
        advance(40_000);assertEquals(2,calls());lastIds(125);
        assertEquals(SystemClock.elapsedRealtime()+TEN-60_000,singleton().getTriggerAtMs());
    }
    @Test public void firstPlacementEmptyThenConfirmedNoWidgetsStopsWithoutPolling() throws Exception {
        bind(127,LIVE);CountingWidgetManager.empty=true;
        HiroLiveSchedule.receive(null,app,new Intent(AppWidgetManager.ACTION_APPWIDGET_ENABLED));idle();
        assertEquals(0,calls());singleton();
        advance(30_000);init();assertEquals(0,calls());singleton();
        advance(30_000);assertTrue(scheduled().isEmpty());assertEquals(0,calls());
        assertFalse(HiroLiveSchedule.preferences(app).contains("discover"));
    }

    private static final String PUB_TOKEN="hiro.live.retry.token";
    private void retryToken(String token) {
        HiroLiveSchedule.preferences(app).edit().putString(PUB_TOKEN,token).commit();
    }
    private long currentObservationSlot(){
        long now=System.currentTimeMillis();
        return now-Math.floorMod(now,TEN);
    }

    @Test public void freshPublicationRephasesOnceAndPreservesNewDeadlineAcrossProcessDeath() throws Exception {
        bind(131,LIVE);init();
        long first=singleton().getTriggerAtMs();
        advance(4*60_000);
        String token="successful-publication";
        retryToken(token);
        long expected=SystemClock.elapsedRealtime()+TEN;
        HiroLiveSchedule.publicationCaughtUp(app,currentObservationSlot(),token);
        assertEquals("worker callback cannot modify main-thread scheduling yet",first,singleton().getTriggerAtMs());
        idle();
        assertEquals(expected,singleton().getTriggerAtMs());
        assertEquals(expected,HiroLiveSchedule.nextRegularDeadline(app));
        advance(30_000);
        HiroLiveSchedule.publicationCaughtUp(app,currentObservationSlot(),token);
        idle();assertEquals("same follow-up cannot keep postponing work",expected,singleton().getTriggerAtMs());
        dropProcess();init();assertEquals(expected,singleton().getTriggerAtMs());
        advance(expected-SystemClock.elapsedRealtime()-1);assertEquals(1,calls());
        advance(1);assertEquals(2,calls());
    }

    @Test public void provisionalCommitAndNewerRetryGenerationWinOverOldPublication() {
        assertEquals(0,HiroLiveSchedule.nextRegularDeadline(app));
        bind(132,LIVE);HiroLiveRefreshWork.holdCommit=true;init();
        long provisional=singleton().getTriggerAtMs();
        long regular=SystemClock.elapsedRealtime()+TEN;
        assertEquals(regular,HiroLiveSchedule.nextRegularDeadline(app));
        String token="already-running-followup";
        retryToken(token);advance(15_000);
        HiroLiveSchedule.publicationCaughtUp(app,currentObservationSlot(),token);idle();
        assertEquals(provisional,singleton().getTriggerAtMs());
        assertEquals(regular,HiroLiveSchedule.nextRegularDeadline(app));
        HiroLiveRefreshWork.lastCommit.run();idle();assertEquals(regular,singleton().getTriggerAtMs());
        retryToken(token);
        HiroLiveSchedule.publicationCaughtUp(app,currentObservationSlot(),token);
        retryToken("superseded-on-main");idle();
        assertEquals("verify token again when the main thread handles the callback",regular,singleton().getTriggerAtMs());
        power(false);assertEquals(0,HiroLiveSchedule.nextRegularDeadline(app));
        retryToken("asleep");
        long sleepingAlarm=singleton().getTriggerAtMs();
        HiroLiveSchedule.publicationCaughtUp(app,currentObservationSlot(),"asleep");idle();
        assertEquals(sleepingAlarm,singleton().getTriggerAtMs());
        assertEquals(0,HiroLiveSchedule.nextRegularDeadline(app));
    }

    @Test public void previousOrFutureSampleCannotRephaseEvenWhenRetryIsCurrent() {
        bind(133,LIVE);init();long first=singleton().getTriggerAtMs();
        advance(180_000);String token="matching";retryToken(token);
        long slot=currentObservationSlot();
        for(long invalid:new long[]{0,slot-1,System.currentTimeMillis()+10_000,slot+TEN}){
            HiroLiveSchedule.publicationCaughtUp(app,invalid,token);idle();
            assertEquals("invalid observation "+invalid,first,singleton().getTriggerAtMs());
        }
        HiroLiveSchedule.publicationCaughtUp(app,slot,token);
        bind(133,FORECAST);HiroLiveSchedule.receive(null,app,new Intent(AppWidgetManager.ACTION_APPWIDGET_DISABLED));idle();
        assertTrue(scheduled().isEmpty());assertEquals(0,HiroLiveSchedule.nextRegularDeadline(app));
    }

    @Test public void reconnectionClockDoesNotSuppressGenuineWakeOrChangedMembership() throws Exception {
        bind(95,LIVE);init();advance(TEN-1_000);simulateScheduledWorkerStarting();
        power(false);power(true);assertEquals(2,calls());
        bind(96,LIVE);HiroLiveSchedule.receive(null,app,new Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE));idle();
        assertEquals(3,calls());lastIds(95,96);
    }

    @Test public void databaseWriteFailureRetriesOnlyForTheActiveSubmission() {
        bind(91,LIVE);init();
        Runnable first=HiroLiveRefreshWork.lastFailure;
        assertNotNull(first);
        first.run();idle();
        advance(59_999);assertEquals(1,calls());
        advance(1);assertEquals(2,calls());
        // Late duplicate callback from the previous request must not reset the new deadline.
        first.run();idle();advance(60_000);assertEquals(2,calls());
        Runnable second=HiroLiveRefreshWork.lastFailure;
        power(false);second.run();idle();advance(2*TEN);assertEquals(2,calls());
        power(true);assertEquals(3,calls());
        Runnable last=HiroLiveRefreshWork.lastFailure;
        bind(91,FORECAST);HiroLiveSchedule.receive(null,app,new Intent(AppWidgetManager.ACTION_APPWIDGET_DISABLED));idle();
        last.run();idle();advance(TEN);assertEquals(3,calls());assertTrue(scheduled().isEmpty());
    }
    @Test public void replaceOnlyForNewMembershipOrPhysicallyObservedWake() {
        bind(91,LIVE);init();assertTrue(HiroLiveRefreshWork.lastReplace);
        advance(TEN);assertFalse("regular tick keeps queued network work",HiroLiveRefreshWork.lastReplace);
        event(Intent.ACTION_SCREEN_OFF);event(Intent.ACTION_SCREEN_ON);
        assertFalse("deferred reports should not restart an already running request",HiroLiveRefreshWork.lastReplace);
        power(false);power(true);assertTrue(HiroLiveRefreshWork.lastReplace);
        bind(92,LIVE);HiroLiveSchedule.receive(null,app,new Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE));idle();
        assertTrue("membership replacement survives a failed previous cancel",HiroLiveRefreshWork.lastReplace);lastIds(91,92);
    }

    @Test public void offlineRedrawKeepsNormalWorkAndReplacesForActualWakeAndMembership() {
        bind(91,LIVE);init();assertTrue(HiroLiveOfflineDraw.lastReplace);
        advance(TEN);assertFalse("regular tick keeps pending local redraw",HiroLiveOfflineDraw.lastReplace);
        power(false);power(true);assertTrue(HiroLiveOfflineDraw.lastReplace);
        advance(TEN);assertFalse(HiroLiveOfflineDraw.lastReplace);
        bind(92,LIVE);HiroLiveSchedule.receive(null,app,new Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE));idle();
        assertTrue(HiroLiveOfflineDraw.lastReplace);lastIds(91,92);
    }

    @Test public void confirmedLiveOnlyMembershipDefersGpsEvenIfBinderLaterFails() {
        bind(93,LIVE);power(false);
        assertFalse(HiroSharedWidgetLocation.needed(app));
        CountingWidgetManager.unavailable=true;
        assertFalse(HiroSharedWidgetLocation.needed(app));
        CountingWidgetManager.unavailable=false;
        bind(94,FORECAST);assertTrue(HiroSharedWidgetLocation.needed(app));
        CountingWidgetManager.unavailable=true;
        assertTrue(HiroSharedWidgetLocation.needed(app));
    }

    @Test public void repeatedNetworkSubmissionFailuresCannotStartOneMinuteLocalDrawLoop() {
        bind(98,LIVE);HiroLiveRefreshWork.accepted=false;init();
        assertEquals(1,HiroLiveOfflineDraw.calls);
        advance(TEN-1);assertEquals(1,HiroLiveOfflineDraw.calls);
        advance(1);assertEquals(2,HiroLiveOfflineDraw.calls);
        int net=calls();assertTrue(net>=10);
        power(false);assertTrue(HiroLiveOfflineDraw.cancels>0);advance(TEN);assertEquals(2,HiroLiveOfflineDraw.calls);
        power(true);assertEquals(3,HiroLiveOfflineDraw.calls);
        bind(98,FORECAST);HiroLiveSchedule.receive(null,app,new Intent(AppWidgetManager.ACTION_APPWIDGET_DISABLED));idle();
        advance(TEN);assertEquals(3,HiroLiveOfflineDraw.calls);
    }

    @Test public void upgradeReplacesLegacyQueuedJobAndRenewsPreviouslyUntrackedCurrentArea() {
        bind(99,LIVE);
        android.content.SharedPreferences prefs=HiroLiveSchedule.preferences(app);
        prefs.edit().putBoolean("active",true).putString("widgetIds","[99]")
                .putInt("boot",Settings.Global.getInt(app.getContentResolver(),Settings.Global.BOOT_COUNT,-1))
                .putLong("nextElapsed",SystemClock.elapsedRealtime()+TEN).commit();
        init();assertEquals(1,calls());assertTrue(HiroLiveRefreshWork.lastReplace);lastIds(99);
        assertTrue(prefs.getBoolean("locationDue",false));init();assertEquals(1,calls());
    }

    @Test public void wakeWhenWidgetServiceFailedOnlyDuringOff() throws Exception {
        bind(81,LIVE);bind(88,LIVE);init();int started=calls();int cancellations=HiroLiveRefreshWork.cancelCount;
        CountingWidgetManager.unavailable=true;power(false);
        CountingWidgetManager.unavailable=false;power(true);event(Intent.ACTION_USER_PRESENT);
        assertEquals("a real wake triggers immediate network refresh with recovered service",started+1,calls());
        assertTrue("off cancels the previous network work",HiroLiveRefreshWork.cancelCount>cancellations);
        lastIds(81,88);advance(TEN-1);assertEquals(started+1,calls());advance(1);assertEquals(started+2,calls());
    }
    @Test public void serviceMissingAcrossBothPowerEventsRetriesOnRecovery() throws Exception {
        bind(95,LIVE);init();int started=calls();
        CountingWidgetManager.unavailable=true;power(false);advance(5000);power(true);
        assertEquals(started,calls());CountingWidgetManager.unavailable=false;advance(60_000);
        assertEquals("wake debt survives until membership can be confirmed",started+1,calls());
        lastIds(95);event(Intent.ACTION_SCREEN_ON);assertEquals("second wake report is coalesced",started+1,calls());
    }
    @Test public void offDuringMembershipFailureSurvivesProcessRestart() throws Exception {
        bind(95,LIVE);init();int started=calls();
        CountingWidgetManager.unavailable=true;power(false);dropProcess();
        CountingWidgetManager.unavailable=false;Shadows.shadowOf(power).setIsInteractive(true);
        init();assertEquals("short sleep must survive losing the registered receiver",started+1,calls());
        event(Intent.ACTION_USER_PRESENT);assertEquals(started+1,calls());
    }
    @Test public void changingWidgetInventoryAndBusyServiceRemainSafeAcrossThirtyTwoCycles() throws Exception {
        bind(11,LIVE);bind(19,LIVE);init();
        java.util.Random sequence=new java.util.Random(449);
        for(int i=0;i<32;i++){
            int before=calls();boolean unavailableAtOff=sequence.nextBoolean();
            CountingWidgetManager.unavailable=unavailableAtOff;power(false);advance(1000+sequence.nextInt(20_000));
            assertEquals("screen off, step "+i,before,calls());
            boolean live=sequence.nextBoolean();bind(19,live?LIVE:FORECAST);
            CountingWidgetManager.unavailable=sequence.nextBoolean();power(true);
            CountingWidgetManager.unavailable=false;
            // The app observes the system callback when the launcher updates its options.
            HiroLiveSchedule.receive(null,app,new Intent(AppWidgetManager.ACTION_APPWIDGET_OPTIONS_CHANGED));idle();
            assertEquals("one refresh in each wake, step "+i,before+1,calls());
            if(live)lastIds(11,19);else lastIds(11);
            event(Intent.ACTION_USER_PRESENT);advance(3000);assertEquals(before+1,calls());
        }
    }

}

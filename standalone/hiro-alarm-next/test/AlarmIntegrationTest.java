package app.hiro.clocknext;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ServiceController;
import static org.junit.Assert.*;
import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.content.pm.*;
import android.media.*;
import android.media.session.*;
import android.os.*;
import java.time.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35,shadows={AlarmIntegrationTest.MockTransport.class,AlarmIntegrationTest.MockController.class,AlarmIntegrationTest.MockSessions.class})
public class AlarmIntegrationTest {
    Context c; RingService s;
    final long now=immediateTestTime();
    private static long immediateTestTime(){
        long sample=System.currentTimeMillis();
        // These immediate fixtures display 07:30 independently of the runner's wall clock.
        // Reserve whole-minute stamps for tests that actually construct a calendar slot.
        return sample%60000==0?sample-1:sample;
    }
    @Before public void init(){MockTransport.seeks=0;MockTransport.onSeek=null;MockTransport.preparedId=null;MockTransport.preparedQuery=null;MockTransport.pauses=0;MockTransport.searches=0;MockTransport.searchExtras=null;MockTransport.lastId=null;MockTransport.onMediaId=null;MockTransport.onSearch=null;MockTransport.plays=0;MockTransport.onPlay=null;c=RuntimeEnvironment.getApplication();Timetable.prefs(c).edit().clear().commit();
        android.net.Uri sound=android.net.Uri.parse("android.resource://"+c.getPackageName()+"/"+R.raw.wake_tone);
        org.robolectric.shadows.ShadowMediaPlayer.addMediaInfo(
          org.robolectric.shadows.util.DataSource.toDataSource(c,sound),new org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(2000,5));
        Shadows.shadowOf(c.getSystemService(UserManager.class)).setUserUnlocked(true);}
    @After public void end(){if(s!=null)s.onDestroy();}
    @Before public void resetMusicRoute(){MockSessions.keyTarget="";MockTransport.queueSelection=-1;}
    Alarm alarm(String playlist){
        Alarm a=Alarm.fresh();a.hour=7;a.minute=30;a.playlist=playlist;a.due=now;a.enabled=true;Timetable.install(c,a);return a;
    }
    void start(Alarm a){
        fire(a);
        advance(200);
    }
    void fire(Alarm a){
        if(s==null)s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(Timetable.identity(c,RingService.class,Timetable.FIRE,a.id,a.due),0,1);
    }
    @Test public void clockCorrectionJustAcrossAlarmCatchesItToday(){
        Alarm a=alarm("");long now=System.currentTimeMillis();
        a.due=now-750;Timetable.install(c,a);
        new Reconcile().onReceive(c,new Intent(Intent.ACTION_TIME_CHANGED));
        Alarm saved=Timetable.load(c,a.id);
        assertTrue("just-crossed clock alarm should fire promptly",saved.due>0 && Math.abs(saved.due-now)<2500);
        assertTrue(Timetable.fire(c,a.id,saved.due,now+2500));
    }
    @Test public void awakePlayingMetadataWithSilentOutputUsesLocalTone(){
        var audio=Shadows.shadowOf(c.getSystemService(AudioManager.class));
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        start(pinned());meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);
        audio.setIsMusicActive(false);advance(10500);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);
        assertNotNull(s.sound.tone);assertTrue(s.sound.tone.isPlaying());
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());
    }
    @Test public void queuedSnoozeGetsItsOwnAudibleWindowAfterOlderAlarm(){
        Alarm first=alarm("");first.due-=5*60_000;Timetable.store(c,first);start(first);
        Alarm waiting=alarm("");waiting.snoozeNumber=1;waiting.due-=4*60_000;Timetable.store(c,waiting);
        assertTrue(Timetable.fire(c,waiting.id,waiting.due,waiting.due));s.sync();
        long before=System.currentTimeMillis();s.finishAlarm(false);
        assertNotNull("queued snooze was silently expired",s.current);
        assertEquals(waiting.id,s.current.id);assertEquals(1,s.current.snoozeNumber);
        assertNotNull(s.sound);assertEquals(WakeAudio.Result.TONE,s.sound.state);
        long audibleAt=System.currentTimeMillis();
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(180000));
        Timetable.expire(c,s.current,audibleAt+180000);
        long next=Timetable.load(c,waiting.id).due;
        assertTrue(next>=before+300000 && next<=audibleAt+300000);
    }
    @Test public void queuedCountdownStillRingsAfterOlderAlarmTimesOut(){
        Alarm a=alarm("");start(a);
        Countdown t=Countdown.read(c);assertTrue(t.start(c,1000));
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofSeconds(1));
        assertTrue(t.fire(c,t.generation,System.currentTimeMillis()-Timetable.MAX_RING-1000));s.sync();
        long timerStamp=Countdown.read(c).ringing;assertTrue(timerStamp>0);
        s.expire.run();assertNotNull("queued countdown silently expired",s.current);
        assertEquals(Countdown.ID,s.current.id);assertEquals(timerStamp,s.current.ringing);
        s.finishAlarm(false);assertEquals(Countdown.IDLE,Countdown.read(c).phase);
    }
    @Test public void overlayAndWakeRetryOwnSeparateNotifications(){
        assertNotEquals(TimerNotifications.OVERLAY_ID,RingService.RETRIED_NOTICE);
    }
    @Test public void deletingOldEditorSnapshotAlsoCancelsCurrentAlarmClock(){
        Alarm old=alarm("");Alarm updated=Timetable.load(c,old.id);
        updated.due=old.due+400000;Timetable.cancel(c,old);Timetable.install(c,updated);
        Timetable.delete(c,old);
        assertNull(Timetable.load(c,old.id));assertNull(c.getSystemService(AlarmManager.class).getNextAlarmClock());
    }

    @Test public void snoozeKeepsRemainingDurationAfterAnHourClockCorrection(){
        Alarm a=alarm("");assertTrue(Timetable.fire(c,a.id,a.due,a.due));
        assertTrue(Timetable.finish(c,a.id,a.due,false,System.currentTimeMillis()));
        Alarm waiting=Timetable.load(c,a.id);
        // The stored RTC alarm is now an hour in the past; two minutes remain on this boot.
        long now=System.currentTimeMillis();
        waiting.due=now-3_600_000;waiting.snoozeDeadline=SystemClock.elapsedRealtime()+120_000;
        Timetable.install(c,waiting);
        new Reconcile().onReceive(c,new Intent(Intent.ACTION_TIME_CHANGED));
        Alarm saved=Timetable.load(c,a.id);
        assertEquals(1,saved.snoozeNumber);assertTrue(Math.abs(saved.due-now-120_000)<1000);
        assertFalse(Timetable.fire(c,a.id,waiting.due,now));
        assertTrue(Timetable.fire(c,a.id,saved.due,saved.due));
    }
    @Test public void staleRtcDeliveryBeforeTimeChangeBroadcastRearmsSnooze(){
        Alarm a=alarm("");assertTrue(Timetable.fire(c,a.id,a.due,a.due));
        assertTrue(Timetable.finish(c,a.id,a.due,false,System.currentTimeMillis()));
        Alarm waiting=Timetable.load(c,a.id);long now=System.currentTimeMillis();
        waiting.due=now-3_600_000;waiting.snoozeDeadline=SystemClock.elapsedRealtime()+120_000;
        Timetable.install(c,waiting);
        assertFalse(Timetable.fire(c,a.id,waiting.due,now));
        Alarm saved=Timetable.load(c,a.id);
        assertEquals(1,saved.snoozeNumber);assertTrue(Math.abs(saved.due-now-120_000)<1000);
        assertTrue(Timetable.fire(c,a.id,saved.due,saved.due));
    }
    @Test public void appleAlarmBeforeFirstUnlockUsesBundledAudibleTone(){
        Shadows.shadowOf(c.getSystemService(UserManager.class)).setUserUnlocked(false);
        screenOff();start(pinned());
        assertEquals(WakeAudio.Result.TONE,s.sound.state);assertTrue(s.sound.bundled);
        assertNotNull(s.sound.tone);assertTrue(s.sound.tone.isPlaying());
        assertEquals(0,MockTransport.plays);
    }
    @Test public void malformedSavedSongDoesNotDiscardTheAlarm() throws Exception {
        Alarm a=alarm("朝");org.json.JSONObject raw=new org.json.JSONObject(a.encode());
        raw.put("choice",new org.json.JSONObject().put("label","朝").put("tracks","bad"));
        Timetable.prefs(c).edit().putString("alarm."+a.id,raw.toString()).commit();
        start(a);assertNotNull(s.current);assertEquals(a.id,s.current.id);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);assertTrue(s.sound.tone.isPlaying());
    }
    @Implements(AlarmManager.class)
    public static class RejectingAlarmManager extends org.robolectric.shadows.ShadowAlarmManager {
        static boolean refuse;
        static String refusedId;
        @Implementation @Override protected void setAlarmClock(AlarmManager.AlarmClockInfo info,PendingIntent operation){
            if(refuse || (refusedId!=null && refusedId.equals(Shadows.shadowOf(operation).getSavedIntent().getStringExtra("id"))))throw new IllegalStateException("alarm scheduling limit");
            super.setAlarmClock(info,operation);
        }
    }
    @Test @Config(shadows=RejectingAlarmManager.class)
    public void rejectedEditPreservesOldScheduledAndStoredAlarm(){
        RejectingAlarmManager.refuse=false;
        Alarm previous=alarm("");Alarm edited=Timetable.load(c,previous.id);edited.hour=(edited.hour+1)%24;
        RejectingAlarmManager.refuse=true;
        try{
            assertFalse(Timetable.save(c,edited));
            assertEquals(previous.time(),Timetable.load(c,previous.id).time());
            assertEquals(previous.due,c.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
        }finally{RejectingAlarmManager.refuse=false;}
    }

    @Test public void changingVibrationDuringSnoozeKeepsNextRingAndCounter(){
        // Isolate the edit from first-open RTC reconciliation. The simulated elapsed
        // clock stays paused while the JVM wall clock runs during activity creation.
        Reconcile.onOpen(c);
        Alarm a=alarm("");Timetable.cancel(c,a);start(a);s.finishAlarm(false);
        Alarm waiting=Timetable.load(c,a.id);Editor editor=openFromWidget(waiting);
        editor.vibration.performClick();editorButton(editor,"保存").performClick();
        Alarm saved=Timetable.load(c,a.id);
        assertFalse(saved.vibrate);assertEquals(waiting.snoozeNumber,saved.snoozeNumber);
        assertEquals(waiting.due,saved.due);
        assertEquals(waiting.due,c.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
    }
    @Test public void savingMusicDuringRingingDoesNotDismissCurrentAlarm(){
        Alarm a=alarm("");start(a);long stamp=s.current.ringing;WakeAudio original=s.sound;
        Editor editor=openFromWidget(a);editor.selected(myList());editorButton(editor,"保存").performClick();
        advance(50);assertNotNull(s.current);assertSame(original,s.sound);assertEquals(stamp,s.current.ringing);
        assertEquals("list-exact",Timetable.load(c,a.id).choice.listId);
    }
    @Test public void openEditorDoesNotUndoChangesFromOtherScreenAfterRotation(){
        Alarm original=alarm("");
        var screen=Robolectric.buildActivity(Editor.class,Shadows.shadowOf(Timetable.editor(c,original.id)).getSavedIntent()).setup();
        screen.get().vibration.performClick();
        Alarm external=Timetable.load(c,original.id);
        external.enabled=false;external.hour=22;external.minute=6;external.playlist="夜の曲";Timetable.save(c,external);
        screen.recreate();editorButton(screen.get(),"保存").performClick();
        Alarm saved=Timetable.load(c,original.id);
        assertFalse(saved.vibrate);assertFalse(saved.enabled);assertEquals("22:06",saved.time());
        assertEquals("夜の曲",saved.playlist);assertEquals(0,saved.due);
        screen.pause().stop().destroy();
    }
    @Test public void staleListSwitchCannotRestoreDeletedAlarm(){
        Alarm a=alarm("");
        var screen=Robolectric.buildActivity(MainActivity.class).setup();
        var switches=new java.util.ArrayList<android.view.View>();
        screen.get().body.findViewsWithText(switches,a.time()+"のアラーム",android.view.View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        assertEquals(1,switches.size());Timetable.delete(c,a);switches.get(0).performClick();
        assertNull(Timetable.load(c,a.id));screen.pause().stop().destroy();
    }
    @Test public void delayedResetOnOneScreenDoesNotEraseAnotherScreensNewCountdown(){
        var screen=Robolectric.buildActivity(TimerSettingsActivity.class).setup();
        var obsolete=editorButton(screen.get(),"リセット");
        Countdown next=Countdown.read(c);assertTrue(next.start(c,60_000));
        obsolete.performClick();
        assertEquals(Countdown.RUNNING,Countdown.read(c).phase);assertEquals(next.deadline,Countdown.read(c).deadline);
        screen.pause().stop().destroy();
    }

    @Test public void reopeningAppRestoresLostOsReservationWithoutChangingSettings(){
        Alarm a=Alarm.fresh();a.playlist="朝";a.due=System.currentTimeMillis()+900000;Timetable.install(c,a);
        Timetable.cancel(c,a);
        assertNull(c.getSystemService(AlarmManager.class).getNextAlarmClock());
        var screen=Robolectric.buildActivity(MainActivity.class).setup();
        assertEquals(a.due,c.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
        Alarm saved=Timetable.load(c,a.id);assertEquals("朝",saved.playlist);assertEquals(a.due,saved.due);
        screen.pause().stop().destroy();
    }
    @Test @Config(shadows=RejectingAlarmManager.class)
    public void refusalForCountdownDoesNotBlockRestoringAlarmsAndRetriesOnOpen(){
        Alarm a=Alarm.fresh();a.due=System.currentTimeMillis()+900000;Timetable.store(c,a);
        Countdown t=Countdown.read(c);assertTrue(t.start(c,600000));
        var mgr=c.getSystemService(AlarmManager.class);
        mgr.cancel(PendingIntent.getForegroundService(c,0,t.alarmIntent(c),Timetable.FLAGS));
        RejectingAlarmManager.refusedId=Countdown.ID;
        try{
            new Reconcile().onReceive(c,new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
            assertEquals(a.due,mgr.getNextAlarmClock().getTriggerTime());
        }finally{RejectingAlarmManager.refusedId=null;}
        var screen=Robolectric.buildActivity(MainActivity.class).setup();
        assertEquals(2,Shadows.shadowOf(mgr).getScheduledAlarms().size());
        assertEquals(t.generation,Countdown.read(c).generation);
        screen.pause().stop().destroy();
    }
    @Test @Config(shadows=RejectingAlarmManager.class)
    public void oneRefusedAlarmCannotBlockTheFollowingAlarmsOnReboot(){
        Alarm first=Alarm.fresh(),second=Alarm.fresh();long now=System.currentTimeMillis();
        first.hour=8;first.minute=0;first.due=now+600000;
        second.hour=9;second.minute=0;second.due=now+1200000;
        Timetable.store(c,first);Timetable.store(c,second);
        RejectingAlarmManager.refusedId=first.id;
        try{
            new Reconcile().onReceive(c,new Intent(Intent.ACTION_BOOT_COMPLETED));
            assertEquals(second.due,c.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
        }finally{RejectingAlarmManager.refusedId=null;}
    }
    @Test public void coldRecoveryPreservesTheNotificationStopAndDoesNotPlayItAgain(){
        Alarm a=alarm("");Timetable.cancel(c,a);
        long stamp=now-30000;
        a.due=stamp;Timetable.store(c,a);
        assertTrue(Timetable.fire(c,a.id,stamp,now));
        new Reconcile().onReceive(c,new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
        Alarm resumed=Timetable.load(c,a.id);
        assertEquals(stamp,resumed.ringing);assertEquals(stamp,resumed.firedAt());assertEquals(now,resumed.soundSince);
        Intent recovery=onlyRecovery();
        s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(Timetable.identity(c,RingService.class,Timetable.STOP,a.id,stamp),0,1);
        s.onStartCommand(recovery,0,2);
        assertNull(s.current);Alarm stopped=Timetable.load(c,a.id);
        assertEquals(1,stopped.snoozeNumber);assertEquals(0,stopped.ringing);
    }

    @Test public void staleCountdownStopCannotDismissANewTimerAtTheSameWallTime(){
        Countdown first=Countdown.read(c);first.start(c,1000);advance(1000);
        assertTrue(first.fire(c,first.generation,now));
        Intent oldStop=Shadows.shadowOf(TimerNotifications.finished(c,first.ringingAlarm()).actions[0].actionIntent).getSavedIntent();
        assertTrue(first.dismiss(c,first.ringing));
        Countdown second=Countdown.read(c);second.start(c,1000);advance(1000);
        assertTrue(second.fire(c,second.generation,now));
        s=Robolectric.buildService(RingService.class).create().get();s.onStartCommand(oldStop,0,1);
        assertEquals(Countdown.RINGING,Countdown.read(c).phase);
        assertEquals(now,s.current.soundStart());
    }

    private Intent onlyRecovery(){
        var alarms=Shadows.shadowOf(c.getSystemService(AlarmManager.class)).getScheduledAlarms();
        assertEquals(1,alarms.size());
        return Shadows.shadowOf(alarms.get(0).operation).getSavedIntent();
    }

    @Test public void interruptedSnoozeKeepsItsOriginalThreeMinuteWindow(){
        Alarm a=Alarm.fresh();a.snoozeNumber=3;a.ringing=now-280000;
        a.soundSince=now-178000;Timetable.store(c,a);
        Reconcile.onOpen(c);
        Intent recovery=onlyRecovery();
        s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(recovery,0,1);
        assertNotNull(s.current);assertEquals(a.ringing,s.current.ringing);
        assertEquals(a.soundSince,s.current.soundSince);
        advance(3000);
        assertNull(s.current);Alarm saved=Timetable.load(c,a.id);
        assertEquals(4,saved.snoozeNumber);assertEquals(a.soundSince+Alarm.SNOOZE_INTERVAL,saved.due);
    }

    @Test public void interruptedFirstRingStillGetsItsUnansweredSnoozes(){
        Alarm a=Alarm.fresh();a.ringing=now-Timetable.MAX_RING-60000;
        a.soundSince=a.ringing;Timetable.store(c,a);
        new Reconcile().onReceive(c,new Intent(Intent.ACTION_BOOT_COMPLETED));
        Alarm saved=Timetable.load(c,a.id);
        assertTrue(saved.enabled);assertEquals(1,saved.snoozeNumber);
        assertEquals(a.soundSince+Timetable.MAX_RING+Alarm.SNOOZE_INTERVAL,saved.due);
        assertEquals(saved.due,c.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
    }

    @Test public void interruptedCountdownAcceptsTheOriginalPopupStop(){
        Countdown t=Countdown.read(c);assertTrue(t.start(c,1000));advance(1000);
        assertTrue(t.fire(c,t.generation,now));long stamp=t.ringing;
        Intent stop=Shadows.shadowOf(TimerNotifications.finished(c,t.ringingAlarm()).actions[0].actionIntent).getSavedIntent();
        Reconcile.onOpen(c);assertEquals(stamp,Countdown.read(c).ringing);
        assertEquals(Countdown.RINGING,Countdown.read(c).phase);Intent recovery=onlyRecovery();
        s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(stop,0,1);s.onStartCommand(recovery,0,2);
        assertNull(s.current);assertEquals(Countdown.IDLE,Countdown.read(c).phase);
    }

    @Test @Config(shadows=RejectingAlarmManager.class)
    public void stoppingRemainsEffectiveWhenAndroidTemporarilyRefusesTheNextSnooze(){
        Reconcile.onOpen(c);
        Alarm a=alarm("");Timetable.cancel(c,a);start(a);
        RejectingAlarmManager.refuse=true;
        try{s.finishAlarm(false);}finally{RejectingAlarmManager.refuse=false;}
        assertNull(s.current);Alarm stopped=Timetable.load(c,a.id);
        assertEquals(0,stopped.ringing);assertEquals(1,stopped.snoozeNumber);
        assertFalse(Timetable.finish(c,a.id,a.due,false,now));
        advance(10000);
        Alarm retried=Timetable.load(c,a.id);
        assertEquals(1,retried.snoozeNumber);
        assertTrue(Math.abs(retried.snoozeDeadline-stopped.snoozeDeadline)<100);
        assertEquals(retried.due,c.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
    }

    @Test public void openingTimerControlsRestoresTheInterruptedAlarmVolume(){
        AudioManager audio=c.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,3,0);
        assertTrue(new AlarmVolume(c).silenceUnverifiedMusic());
        var screen=Robolectric.buildActivity(TimerSettingsActivity.class).setup();
        assertEquals(3,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        assertFalse(audio.isStreamMute(AudioManager.STREAM_MUSIC));
        screen.pause().stop().destroy();
    }

    @Test public void coldOpenAfterMissedClockChangeKeepsTheElapsedSnoozeDeadline(){
        Alarm a=Alarm.fresh();a.snoozeNumber=1;a.snoozeBoot=Countdown.bootCount(c);
        a.snoozeDeadline=android.os.SystemClock.elapsedRealtime()+290000;
        a.due=System.currentTimeMillis()+3890000;Timetable.install(c,a);
        long before=System.currentTimeMillis();
        Reconcile.onOpen(c);
        Alarm saved=Timetable.load(c,a.id);
        assertEquals(1,saved.snoozeNumber);
        assertTrue(Math.abs(saved.due-(before+290000))<1500);
        assertEquals(saved.due,c.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
        assertEquals(1,Shadows.shadowOf(c.getSystemService(AlarmManager.class)).getScheduledAlarms().size());
    }

    @Test @Config(shadows=RejectingAlarmManager.class)
    public void earlyCountdownDeliveryAndTemporaryRefusalDoNotInterruptTheOtherAlarm(){
        Alarm a=alarm("");Timetable.cancel(c,a);start(a);
        Countdown t=Countdown.read(c);t.start(c,60000);
        var mgr=c.getSystemService(AlarmManager.class);
        mgr.cancel(PendingIntent.getForegroundService(c,0,t.alarmIntent(c),Timetable.FLAGS));
        RejectingAlarmManager.refusedId=Countdown.ID;
        try{s.onStartCommand(t.alarmIntent(c),0,2);}
        finally{RejectingAlarmManager.refusedId=null;}
        assertEquals(a.id,s.current.id);assertTrue(s.sound.tone.isPlaying());
        assertEquals(t.deadline,Countdown.read(c).deadline);advance(10000);
        assertNotNull(mgr.getNextAlarmClock());
        assertEquals(Countdown.RUNNING,Countdown.read(c).phase);
    }

    @Test public void updateDuringLegacyCountdownStillAcceptsItsNotificationStop(){
        long oldStamp=System.currentTimeMillis()-25000;
        c.createDeviceProtectedStorageContext().getSharedPreferences("countdown",Context.MODE_PRIVATE)
            .edit().putInt("phase",Countdown.RINGING).putLong("duration",30000)
            .putLong("generation",7).putLong("ringing",oldStamp).putLong("soundSince",oldStamp).commit();
        new Reconcile().onReceive(c,new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
        Intent recovery=onlyRecovery();
        s=Robolectric.buildService(RingService.class).create().get();s.onStartCommand(recovery,0,1);
        assertEquals(oldStamp,s.current.ringing);assertEquals(oldStamp,s.current.soundStart());
        s.onStartCommand(Timetable.identity(c,RingService.class,Timetable.STOP,Countdown.ID,oldStamp),0,2);
        assertNull(s.current);assertEquals(Countdown.IDLE,Countdown.read(c).phase);
    }

    @Test public void recoveringLongQueueFinishesCurrentSoundBeforeStartingWaitingSnooze(){
        Alarm owner=Alarm.fresh();owner.ringing=now-600000;owner.soundSince=now-60000;
        Alarm waiting=Alarm.fresh();waiting.snoozeNumber=2;waiting.ringing=now-1000000;
        waiting.soundSince=Alarm.WAITING_FOR_SPEAKER;
        Timetable.store(c,owner);Timetable.store(c,waiting);
        Reconcile.onOpen(c);assertEquals(waiting.ringing,Timetable.load(c,waiting.id).ringing);
        s=Robolectric.buildService(RingService.class).create().get();s.onStartCommand(onlyRecovery(),0,1);
        assertEquals(owner.id,s.current.id);s.finishAlarm(false);
        assertEquals(waiting.id,s.current.id);assertEquals(2,s.current.snoozeNumber);
        assertTrue("waiting snooze should get a fresh sound window",s.current.soundSince>=now);
        advance(200);assertTrue("queued tone should be audible",s.sound.tone.isPlaying());
    }

    @Test public void timezoneRefreshAtAlarmMinuteStillDeliversThePendingAlarm(){
        long due=System.currentTimeMillis()/60000*60000;
        var local=Instant.ofEpochMilli(due).atZone(ZoneId.systemDefault());
        Alarm a=Alarm.fresh();a.hour=local.getHour();a.minute=local.getMinute();a.due=due;
        Timetable.install(c,a);
        new Reconcile().onReceive(c,new Intent(Intent.ACTION_TIMEZONE_CHANGED));
        assertEquals(due,Timetable.load(c,a.id).due);
        assertTrue(Timetable.fire(c,a.id,due,System.currentTimeMillis()));
    }

    @Test public void coldOpenAfterTimezoneMoveRegistersTheActualLocalHour(){
        java.util.TimeZone original=java.util.TimeZone.getDefault();
        try{
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Tokyo"));
            Alarm a=Alarm.fresh();var later=ZonedDateTime.now().plusHours(6);
            a.hour=later.getHour();a.minute=later.getMinute();a.days=127;
            assertTrue(Timetable.save(c,a));long previous=a.due;
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Singapore"));
            long expected=a.next(Instant.now(),ZoneId.systemDefault());
            assertNotEquals(previous,expected);Reconcile.onOpen(c);
            assertEquals(expected,Timetable.load(c,a.id).due);
            var mgr=c.getSystemService(AlarmManager.class);
            assertEquals(expected,mgr.getNextAlarmClock().getTriggerTime());
            assertEquals(1,Shadows.shadowOf(mgr).getScheduledAlarms().size());
            assertFalse(Timetable.fire(c,a.id,previous,previous));
        }finally{java.util.TimeZone.setDefault(original);}
    }

    @Test public void oneUnreadableAlarmCannotPreventAnotherFromRinging(){
        Alarm a=alarm("");Timetable.prefs(c).edit().putInt("alarm.invalid",5).commit();
        new Reconcile().onReceive(c,new Intent(Intent.ACTION_LOCKED_BOOT_COMPLETED));
        assertNull(Timetable.load(c,"invalid"));
        start(a);assertNotNull(s.current);assertEquals(a.id,s.current.id);
        assertTrue(s.sound.tone.isPlaying());
    }

    @Test public void clockJumpDuringRingingDoesNotCancelTheRestOfTheSnoozes(){
        android.provider.Settings.Global.putInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,4);
        Alarm a=alarm("");a.snoozeNumber=1;
        long oldWall=now-3600000;a.due=oldWall;Timetable.store(c,a);
        assertTrue(Timetable.fire(c,a.id,oldWall,oldWall));
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMinutes(3));
        Timetable.expire(c,Timetable.load(c,a.id),System.currentTimeMillis());
        Alarm next=Timetable.load(c,a.id);
        assertTrue(next.enabled);assertEquals(2,next.snoozeNumber);
        assertTrue(Math.abs(next.due-System.currentTimeMillis()-120000)<1000);
    }

    @Test public void backwardClockChangeDuringRingingCannotDelayNextSnoozeByAnHour(){
        android.provider.Settings.Global.putInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,4);
        Alarm a=alarm("");a.snoozeNumber=1;
        long oldWall=now+3600000;a.due=oldWall;Timetable.store(c,a);
        assertTrue(Timetable.fire(c,a.id,oldWall,oldWall));
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMinutes(3));
        Timetable.expire(c,Timetable.load(c,a.id),System.currentTimeMillis());
        Alarm next=Timetable.load(c,a.id);assertEquals(2,next.snoozeNumber);
        assertTrue(Math.abs(next.due-System.currentTimeMillis()-120000)<1000);
    }

    @Test public void interruptedCountdownSurvivesWallClockJumpAndKeepsItsStopToken(){
        android.provider.Settings.Global.putInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,4);
        Countdown t=Countdown.read(c);t.start(c,1000);advance(1000);
        assertTrue(t.fire(c,t.generation,now-3600000));long token=t.ringing;
        new Reconcile().onReceive(c,new Intent(Intent.ACTION_TIME_CHANGED));
        assertEquals(Countdown.RINGING,Countdown.read(c).phase);
        s=Robolectric.buildService(RingService.class).create().get();s.onStartCommand(onlyRecovery(),0,1);
        assertEquals(token,s.current.ringing);advance(200);assertTrue(s.sound.tone.isPlaying());
        s.finishAlarm(false);assertEquals(Countdown.IDLE,Countdown.read(c).phase);
    }

    @Test public void countdownExpiryStillGetsDeliveredIfTheVisiblePageLosesForeground(){
        Countdown timer=Countdown.read(c);timer.start(c,1000);advance(1000);
        var mgr=c.getSystemService(AlarmManager.class);
        mgr.cancel(PendingIntent.getForegroundService(c,0,timer.alarmIntent(c),Timetable.FLAGS));
        Context background=new ContextWrapper(c){
            @Override public ComponentName startForegroundService(Intent intent){throw new IllegalStateException("left foreground");}
        };
        timer.pause(background);
        Intent wake=onlyRecovery();
        s=Robolectric.buildService(RingService.class).create().get();s.onStartCommand(wake,0,1);
        assertEquals(Countdown.ID,s.current.id);advance(200);assertTrue(s.sound.tone.isPlaying());
    }

    @Test public void damagedCountdownFieldCannotMuteAnUnrelatedClockAlarm(){
        Countdown t=Countdown.read(c);t.start(c,60000);
        var prefs=c.createDeviceProtectedStorageContext().getSharedPreferences("countdown",Context.MODE_PRIVATE);
        prefs.edit().putString("vibrate","broken").putString("deadline","broken").commit();
        Alarm a=alarm("");start(a);
        assertEquals(a.id,s.current.id);assertTrue(s.sound.tone.isPlaying());
        Countdown restored=Countdown.read(c);assertEquals(t.generation,restored.generation);
        assertEquals(Countdown.RUNNING,restored.phase);
        assertTrue(Math.abs(restored.left()-60000)<2000);
    }

    @Test public void rebootDuringExpiredSnoozeDoesNotReuseThePreviousBootClock(){
        android.provider.Settings.Global.putInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,4);
        Alarm a=alarm("");a.snoozeNumber=1;long oldWall=now-240000;
        a.due=oldWall;Timetable.store(c,a);assertTrue(Timetable.fire(c,a.id,oldWall,oldWall));
        android.provider.Settings.Global.putInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,5);
        new Reconcile().onReceive(c,new Intent(Intent.ACTION_LOCKED_BOOT_COMPLETED));
        Alarm saved=Timetable.load(c,a.id);assertEquals(2,saved.snoozeNumber);
        assertEquals(oldWall+300000,saved.due);
    }

    @Test public void staleRegularDeliveryBeforeTimezoneBroadcastCannotRingAtWrongHour(){
        java.util.TimeZone original=java.util.TimeZone.getDefault();
        try{
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Tokyo"));
            long due=System.currentTimeMillis()/60000*60000;
            var local=Instant.ofEpochMilli(due).atZone(ZoneId.systemDefault());
            Alarm a=Alarm.fresh();a.hour=local.getHour();a.minute=local.getMinute();a.due=due;Timetable.install(c,a);
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Singapore"));
            assertFalse(Timetable.fire(c,a.id,due,due));
            Alarm saved=Timetable.load(c,a.id);
            assertEquals(0,saved.ringing);assertEquals(due+3600000,saved.due);
            assertEquals(saved.due,c.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
        }finally{java.util.TimeZone.setDefault(original);}
    }

    @Test public void correctedSnoozeStartSurvivesAFollowingDeviceReboot(){
        android.provider.Settings.Global.putInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,4);
        Alarm a=alarm("");a.snoozeNumber=1;long oldWall=now-3600000;
        a.due=oldWall;Timetable.store(c,a);
        assertTrue(Timetable.fire(c,a.id,oldWall,oldWall));
        new Reconcile().onReceive(c,new Intent(Intent.ACTION_TIME_CHANGED));
        android.provider.Settings.Global.putInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,5);
        new Reconcile().onReceive(c,new Intent(Intent.ACTION_BOOT_COMPLETED));
        Alarm restored=Timetable.load(c,a.id);
        assertTrue(restored.enabled);assertEquals(oldWall,restored.ringing);assertEquals(1,restored.snoozeNumber);
    }

    @Test public void restrictedBootCounterCannotPreventTheAlarmFromFiring(){
        Alarm a=alarm("");
        Context restricted=new ContextWrapper(c){
            @Override public ContentResolver getContentResolver(){throw new SecurityException("setting unavailable");}
        };
        assertTrue(Timetable.fire(restricted,a.id,a.due,a.due));
        assertEquals(a.due,Timetable.load(c,a.id).ringing);
    }

    @Test public void aSilentLocalToneAfterStartupIsRecoveredBeforeTheAlarmEnds(){
        start(alarm(""));advance(2500);WakeAudio audio=s.sound;
        MediaPlayer first=audio.tone;assertTrue(first.isPlaying());first.pause();
        advance(6500);
        assertTrue("local alarm stayed silent",
            (audio.tone!=null && audio.tone.isPlaying()) || (audio.systemTone!=null && audio.systemTone.isPlaying()));
        s.finishAlarm(false);advance(6500);assertNull(audio.tone);assertNull(audio.systemTone);
        assertEquals(1,Timetable.all(c).get(0).snoozeNumber);
    }

    @Implements(RingtoneManager.class)
    public static class UnavailableSystemTone {
        @Implementation protected static Ringtone getRingtone(Context c,android.net.Uri uri){return null;}
        @Implementation protected static android.net.Uri getActualDefaultRingtoneUri(Context c,int type){return null;}
    }
    @Test @Config(shadows=UnavailableSystemTone.class)
    public void decoderRestartAndMissingSystemRingtoneRecoverTheBundledAlarm(){
        start(alarm(""));WakeAudio audio=s.sound;
        Shadows.shadowOf(audio.tone).invokeErrorListener(MediaPlayer.MEDIA_ERROR_SERVER_DIED,0);
        advance(6500);assertNotNull("bundled alarm was never retried",audio.tone);
        assertTrue(audio.tone.isPlaying());
        Shadows.shadowOf(audio.tone).invokeErrorListener(MediaPlayer.MEDIA_ERROR_SERVER_DIED,0);
        s.finishAlarm(false);advance(6500);assertNull(audio.tone);assertNull(audio.systemTone);
    }

    private MediaSession.QueueItem recording(String id,String artist,long index){
        Bundle extras=new Bundle();extras.putString(MediaMetadata.METADATA_KEY_ARTIST,artist);
        return new MediaSession.QueueItem(new MediaDescription.Builder().setMediaId(id)
            .setTitle("朝の曲").setExtras(extras).build(),index);
    }
    private void playingQueueItem(MediaController player,long item){
        simulateOutput(player,PlaybackState.STATE_PLAYING);
        Shadows.shadowOf(player).setPlaybackState(new PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING,0,1).setActiveQueueItemId(item).build());
    }
    @Test public void sameTitleWithDifferentQueueArtistStaysMutedUntilTheCorrectRecording(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);start(pinned());
        var shadow=(MockController)org.robolectric.shadow.api.Shadow.extract(player);
        shadow.queue=java.util.List.of(recording("cover","B",7),recording("context-id","A",8));
        meta(player,"track1","朝の曲","A");playingQueueItem(player,7);
        AudioManager audio=c.getSystemService(AudioManager.class);
        advance(2450);assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        playingQueueItem(player,8);advance(2500);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }
    @Test public void aChangedQueueItemCannotBorrowThePreviouslyVerifiedSongsVolume(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);start(pinned());
        var shadow=(MockController)org.robolectric.shadow.api.Shadow.extract(player);
        shadow.queue=java.util.List.of(recording("track1","A",1),recording("cover","B",2));
        meta(player,"track1","朝の曲","A");playingQueueItem(player,1);advance(2600);
        AudioManager audio=c.getSystemService(AudioManager.class);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);playingQueueItem(player,2);advance(850);
        assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        playingQueueItem(player,1);advance(1100);assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        advance(1900);assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }

    @Test public void temporarilyUnavailableSessionListCannotSilenceClockOrBreakStop(){
        apple(PlaybackState.STATE_PAUSED);
        MockSessions.unavailable=true;
        try{
            start(pinned());advance(34500);assertEquals(WakeAudio.Result.TONE,s.sound.state);
            assertNotNull(s.sound.tone);assertTrue(s.sound.tone.isPlaying());
            s.finishAlarm(false);assertNull(s.current);
        }finally{MockSessions.unavailable=false;}
    }

    @Test public void timerExpiringOnAnAlreadyLitLockScreenUsesOnlyTheStopPopup(){
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        Shadows.shadowOf(c.getSystemService(KeyguardManager.class)).setKeyguardLocked(true);
        Countdown t=Countdown.read(c);t.start(c,1000);advance(1000);
        s=Robolectric.buildService(RingService.class).create().get();s.onStartCommand(t.alarmIntent(c),0,1);
        Notification n=timerNotice(TimerNotifications.FINISHED_ID);
        assertEquals("停止",n.actions[0].title);assertNull(n.fullScreenIntent);
        screenOff();assertNull(s.notification(true).fullScreenIntent);
    }
    @Test public void queuedTimerLeavesSleepingAlarmControlsInPlaceUntilItsTurn(){
        screenOff();start(alarm(""));Countdown t=Countdown.read(c);t.start(c,1000);advance(1000);
        s.onStartCommand(t.alarmIntent(c),0,2);
        Notification queued=timerNotice(TimerNotifications.FINISHED_ID);
        assertNotNull(queued.actions[0].actionIntent);assertNull(queued.fullScreenIntent);
        s.finishAlarm(false);assertEquals(Countdown.ID,s.current.id);
        Notification promoted=s.notification(true);
        assertEquals(0,promoted.flags & Notification.FLAG_ONLY_ALERT_ONCE);
        PendingIntent wake=promoted.fullScreenIntent;
        assertNotNull(wake);assertTrue(wake.isImmutable());
        Bundle options=Shadows.shadowOf(wake).getOptions();assertNotNull(options);
        assertEquals(RingService.fullScreenStartMode(Build.VERSION.SDK_INT),
            ActivityOptions.fromBundle(options).getPendingIntentCreatorBackgroundActivityStartMode());
    }

    @Implements(className="android.os.SystemVibratorManager")
    public static class OfflineVibratorManager {
        @Implementation protected Vibrator getDefaultVibrator(){throw new IllegalStateException("vibrator service restarting");}
    }

    @Test @Config(shadows=OfflineVibratorManager.class)
    public void unavailableVibrationCannotPreventRingingAndStopping(){
        Alarm a=alarm("");start(a);
        assertTrue(s.sound.tone.isPlaying());s.finishAlarm(false);
        assertNull(s.current);assertEquals(1,Timetable.load(c,a.id).snoozeNumber);
    }

    @Test public void retryFromExistingPopupUsesTheNewlySavedRecording(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        Alarm a=pinned();start(a);s.sound.fallback("一時停止");
        Intent retry=Shadows.shadowOf(s.notification(true).actions[1].actionIntent).getSavedIntent();
        Editor editor=openFromWidget(a);
        MusicChoice newSong=new MusicChoice("別の朝の曲","",java.util.List.of(new MusicChoice.Track("new-id","別の曲","A")));
        editor.selected(newSong);editorButton(editor,"保存").performClick();
        s.onStartCommand(retry,0,2);advance(300);
        assertEquals("new-id",MockTransport.lastId);
        meta(player,"new-id","別の曲","A");setState(player,PlaybackState.STATE_PLAYING);
        advance(2400);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
    }

    @Implements(NotificationManager.class)
    public static class FailingNotificationUpdate extends org.robolectric.shadows.ShadowNotificationManager {
        static boolean failUpdate;
        @Implementation @Override protected void notify(int id,Notification notification){
            if(failUpdate)throw new IllegalStateException("notification update unavailable");
            super.notify(id,notification);
        }
    }
    @Test @Config(shadows=FailingNotificationUpdate.class)
    public void optionalStatusUpdateFailureDoesNotBlockAudibleFallback(){
        apple(PlaybackState.STATE_PAUSED);start(pinned());
        FailingNotificationUpdate.failUpdate=true;
        try{s.sound.fallback("再生が中断しました");advance(200);}
        finally{FailingNotificationUpdate.failUpdate=false;}
        assertNotNull(s.sound.tone);assertTrue(s.sound.tone.isPlaying());
        s.finishAlarm(false);assertNull(s.current);
    }
    @Test public void oldPlayerCallbackCannotRestartTheToneAfterStopOrTakeOverTheNextAlarm(){
        Alarm first=alarm("");start(first);WakeAudio old=s.sound;MediaPlayer oldPlayer=old.tone;
        Alarm next=alarm("");start(next);s.finishAlarm(false);
        assertEquals(next.id,s.current.id);WakeAudio live=s.sound;
        Shadows.shadowOf(oldPlayer).invokeErrorListener(MediaPlayer.MEDIA_ERROR_SERVER_DIED,0);
        advance(6500);assertSame(live,s.sound);assertNull(old.tone);assertTrue(live.tone.isPlaying());
    }

    @Test public void musicPickerSkipsSongsWithBlankTitles(){
        var screen=Robolectric.buildActivity(Editor.class).setup();MusicPicker picker=new MusicPicker(screen.get());
        android.media.MediaDescription empty=new android.media.MediaDescription.Builder().setMediaId("bad").setTitle("  ").build();
        android.media.MediaDescription good=new android.media.MediaDescription.Builder().setMediaId("good").setTitle("朝の曲").build();
        int playable=android.media.browse.MediaBrowser.MediaItem.FLAG_PLAYABLE;
        picker.show(java.util.List.of(new android.media.browse.MediaBrowser.MediaItem(empty,playable),new android.media.browse.MediaBrowser.MediaItem(good,playable)));
        assertEquals(1,picker.dialog.getListView().getAdapter().getCount());
        assertEquals("朝の曲",picker.dialog.getListView().getAdapter().getItem(0));
        picker.close();screen.pause().stop().destroy();
    }

    @Test public void weekdaysSkipWeekend(){
        Alarm a=Alarm.fresh();a.hour=7;a.minute=30;a.days=31;
        ZoneId tokyo=ZoneId.of("Asia/Tokyo");Instant from=Instant.parse("2026-12-03T22:30:00Z");
        assertEquals(Instant.parse("2026-12-06T22:30:00Z").toEpochMilli(),a.next(from,tokyo));
    }
    @Test public void changesCancelStaleOccurrenceAndPersist(){
        Alarm a=alarm("朝");a.enabled=false;Timetable.save(c,a);
        assertFalse(Timetable.fire(c,a.id,now,now));assertFalse(Timetable.load(c,a.id).enabled);
        a.enabled=true;Timetable.save(c,a);assertTrue(Timetable.load(c,a.id).due>now);
        assertEquals("朝",Timetable.load(c,a.id).playlist);
        assertNotNull(c.getSystemService(AlarmManager.class).getNextAlarmClock());
        Timetable.delete(c,a);assertNull(Timetable.load(c,a.id));assertNull(c.getSystemService(AlarmManager.class).getNextAlarmClock());
    }
    @Test public void missingAppleUsesToneAndStopSilencesItUntilFirstSnooze(){
        Alarm a=alarm("朝の曲");start(a);assertNotNull(s.sound);assertEquals(WakeAudio.Result.TONE,s.sound.state);
        assertNotNull(s.sound.tone);
        assertEquals(android.media.AudioAttributes.USAGE_ALARM,Shadows.shadowOf(s.sound.tone).getAudioAttributes().getUsage());
        WakeAudio old=s.sound;s.finishAlarm(false);assertEquals(WakeAudio.Result.ENDED,old.state);
        assertNull(old.tone);assertEquals(1,Timetable.load(c,a.id).snoozeNumber);
    }
    @Test public void snoozeIsFiveMinutesAndOldDismissIsIgnored(){
        Alarm a=alarm("");start(a);long stamp=s.current.ringing;long before=System.currentTimeMillis();s.finishAlarm(true);
        Alarm saved=Timetable.load(c,a.id);assertTrue(saved.enabled && saved.snoozeNumber==1);
        assertTrue(saved.due>=before+300000 && saved.due<=System.currentTimeMillis()+300000);
        assertFalse(Timetable.finish(c,a.id,stamp,false,before));assertEquals(1,Timetable.load(c,a.id).snoozeNumber);
    }
    @Test public void everyStopSchedulesFiveMinutesUpToTenAndOneShotThenEnds(){
        Alarm a=alarm("");
        long due=a.due;
        for(int number=0;number<=10;number++){
            assertTrue(Timetable.fire(c,a.id,due,due));
            assertFalse(Timetable.fire(c,a.id,due,due));
            long stopped=due+12_345;
            assertTrue(Timetable.finish(c,a.id,due,number%2!=0,stopped));
            assertFalse(Timetable.finish(c,a.id,due,false,stopped));
            Alarm saved=Timetable.load(c,a.id);
            if(number==10){
                assertFalse(saved.enabled);assertEquals(0,saved.due);assertEquals(0,saved.snoozeNumber);
            }else{
                assertEquals(number+1,saved.snoozeNumber);assertEquals(stopped+300_000,saved.due);
                due=saved.due;
            }
        }
    }
    @Test public void unansweredRepeatsKeepFiveMinuteCadenceAndRegularAlarmResets(){
        Alarm a=alarm("朝");a.days=127;Timetable.store(c,a);
        assertTrue(Timetable.fire(c,a.id,a.due,a.due));
        long stopped=a.due+2570;
        assertTrue(Timetable.finish(c,a.id,a.due,false,stopped));
        for(int number=1;number<=10;number++){
            long due=stopped+300_000L*number;
            assertTrue(Timetable.fire(c,a.id,due,due));
            Alarm live=Timetable.load(c,a.id);
            assertEquals(number,live.snoozeNumber);assertEquals(180_000,live.ringDuration());
            org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(180_230));
            Timetable.expire(c,live,due+180_230);
            Timetable.expire(c,live,due+180_230);
        }
        Alarm next=Timetable.load(c,a.id);
        assertTrue(next.enabled);assertEquals(0,next.snoozeNumber);
        assertEquals(a.next(Instant.ofEpochMilli(stopped+3_180_230),ZoneId.systemDefault()),next.due);
        assertTrue(Timetable.fire(c,a.id,next.due,next.due));
        assertTrue(Timetable.finish(c,a.id,next.due,false,next.due));
        assertEquals(1,Timetable.load(c,a.id).snoozeNumber);
    }
    @Test public void snoozeSurvivesRebootSkipsExpiredSlotsAndOffCancelsRemainder() throws Exception {
        Alarm a=alarm("");
        long first=System.currentTimeMillis()-13*60_000;
        a.due=first;
        org.json.JSONObject previous=new org.json.JSONObject(a.encode());
        previous.remove("snoozeNumber");previous.put("snoozed",true);
        Timetable.prefs(c).edit().putString("alarm."+a.id,previous.toString()).commit();
        assertEquals(1,Timetable.load(c,a.id).snoozeNumber);
        Timetable.reconcile(c,Intent.ACTION_BOOT_COMPLETED);
        Alarm fourth=Timetable.load(c,a.id);
        assertEquals(4,fourth.snoozeNumber);assertEquals(first+900_000,fourth.due);
        Timetable.reconcile(c,Intent.ACTION_BOOT_COMPLETED);assertEquals(fourth.due,Timetable.load(c,a.id).due);
        assertFalse(Timetable.fire(c,a.id,first,first+960_000));
        fourth.enabled=false;Timetable.save(c,fourth);
        assertEquals(0,Timetable.load(c,a.id).snoozeNumber);
        assertFalse(Timetable.fire(c,a.id,first+900_000,first+900_000));
    }
    @Test public void snoozeTimeoutSilencesAudioAndKeepsNextExactAlarm(){
        Alarm a=Alarm.fresh();a.snoozeNumber=1;
        a.due=System.currentTimeMillis()-179_000;
        Timetable.store(c,a);start(a);
        assertNotNull(s.current);assertEquals(1,s.current.snoozeNumber);
        assertTrue(s.notification(true).extras.getString(Notification.EXTRA_TITLE).contains("1/10"));
        WakeAudio previous=s.sound;
        long nextElapsed=s.current.soundDeadline+120_000;
        advance(600);assertSame(previous,s.sound);assertNotNull(s.current);
        long beforeWall=System.currentTimeMillis(),beforeElapsed=SystemClock.elapsedRealtime();
        advance(500);
        long afterElapsed=SystemClock.elapsedRealtime(),afterWall=System.currentTimeMillis();
        assertNull(s.current);assertEquals(WakeAudio.Result.ENDED,previous.state);
        Alarm next=Timetable.load(c,a.id);assertEquals(2,next.snoozeNumber);
        // The simulated elapsed clock advances immediately, independently of the JVM wall clock.
        assertTrue(next.due>=beforeWall+nextElapsed-afterElapsed && next.due<=afterWall+nextElapsed-beforeElapsed);
        assertTrue(Math.abs(next.snoozeDeadline-nextElapsed)<=afterWall-beforeWall+1);
        assertEquals(next.due,c.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
    }

    private android.view.View ringFace(RingActivity page) {
        return ((android.view.ViewGroup)page.findViewById(android.R.id.content)).getChildAt(0);
    }

    private void assertNoSnooze(android.view.View face) {
        var matches=new java.util.ArrayList<android.view.View>();
        face.findViewsWithText(matches,"スヌーズ",android.view.View.FIND_VIEWS_WITH_TEXT);
        assertTrue(matches.isEmpty());
    }

    // Send the finger path through the actual parent ScrollView, including motion outside the button.
    private void dragStop(android.view.View face,int xOffset,int dx,int dy,boolean cancel) {
        advance(180);
        float d=face.getResources().getDisplayMetrics().density;
        int width=Math.round(360*d),height=Math.round(740*d);
        face.measure(android.view.View.MeasureSpec.makeMeasureSpec(width,android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(height,android.view.View.MeasureSpec.EXACTLY));
        face.layout(0,0,width,height);
        var matches=new java.util.ArrayList<android.view.View>();
        face.findViewsWithText(matches,"アラームを停止",android.view.View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        assertEquals(1,matches.size());
        android.view.View stop=matches.get(0);
        int[] pos=new int[2],origin=new int[2];
        stop.getLocationOnScreen(pos);face.getLocationOnScreen(origin);
        float x=pos[0]-origin[0]+stop.getWidth()/2f+xOffset*d;
        float y=pos[1]-origin[1]+stop.getHeight()/2f;
        long t=SystemClock.uptimeMillis();
        int[] actions={android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_MOVE,
                cancel?android.view.MotionEvent.ACTION_CANCEL:android.view.MotionEvent.ACTION_UP};
        for(int i=0;i<actions.length;i++){
            var event=android.view.MotionEvent.obtain(t,t+i*20,actions[i],x+(i==0?0:dx*d),y+(i==0?0:dy*d),0);
            face.dispatchTouchEvent(event);event.recycle();
        }
    }

    @Test public void wakeScreenRequiresUpwardSwipeStartingOnStopAndKeepsNotificationSnooze() {
        screenOff();start(alarm(""));var screen=openRing();
        android.view.View face=ringFace(screen.get());
        assertNoSnooze(face);
        assertEquals("5分スヌーズ",s.notification(true).actions[0].title);
        dragStop(face,0,0,0,false);          // Tap
        dragStop(face,0,0,-20,false);        // Short rise
        dragStop(face,0,0,65,false);         // Down
        dragStop(face,0,90,-65,false);       // Predominantly sideways
        dragStop(face,-85,0,-90,false);      // Started on background
        dragStop(face,0,0,-80,true);         // Cancelled by the system
        assertFalse(screen.get().isFinishing());assertNotNull(s.current);
        dragStop(face,0,9,-75,false);
        assertTrue(screen.get().isFinishing());
        Intent action=Shadows.shadowOf(screen.get()).getNextStartedService();
        assertEquals(Timetable.STOP,action.getAction());
        s.onStartCommand(action,0,2);assertNull(s.current);
        assertEquals(1,Timetable.load(c,action.getStringExtra("id")).snoozeNumber);
        screen.pause().stop().destroy();
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void bothWakeSurfacesHideSnoozeAndUnlockClearsTheOverlay(){
        grantAlarmPresentation();start(alarm(""));advance(1900);
        assertNoSnooze(wakePanel());
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        var screen=openRing();assertNull(wakePanel());assertNoSnooze(ringFace(screen.get()));
        screen.pause().stop().destroy();s.finishAlarm(false);
        screenOff();start(alarm(""));advance(1900);assertNotNull(wakePanel());
        c.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));advance(100);
        assertNull(wakePanel());assertNotNull(s.current);
    }

    @Test public void simultaneousAlarmsRetainBoth(){
        Alarm a=alarm("");Alarm b=alarm("");start(a);start(b);assertEquals(a.id,s.current.id);
        s.finishAlarm(false);assertEquals(b.id,s.current.id);s.finishAlarm(false);assertNull(s.current);
    }
    @Test public void repeatsAreScheduledAfterDismissal(){
        Alarm a=alarm("");a.days=127;Timetable.store(c,a);start(a);s.finishAlarm(false);
        Alarm saved=Timetable.load(c,a.id);assertTrue(saved.enabled);assertTrue(saved.due>now);
    }
    @Test public void rebootRestoresMissedAndDoesNotReviveExpiredOneShot(){
        Alarm a=alarm("");a.due=now-60000;Timetable.store(c,a);
        Alarm old=alarm("");old.due=now-3600000;Timetable.store(c,old);
        Timetable.reconcile(c,Intent.ACTION_BOOT_COMPLETED);
        assertEquals(a.due,Timetable.load(c,a.id).due);assertFalse(Timetable.load(c,old.id).enabled);
        assertTrue(Timetable.fire(c,a.id,a.due,now));
    }
    @Test public void widgetTogglesOnlyAssignedAlarm(){
        Alarm a=alarm("a");Alarm b=alarm("b");Timetable.prefs(c).edit().putString(AlarmWidget.key(12),a.id).commit();
        Intent toggle=new Intent(AlarmWidget.TOGGLE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,12).putExtra("id",b.id);
        AlarmWidget w=new AlarmWidget();w.onReceive(c,toggle);assertTrue(Timetable.load(c,b.id).enabled);
        toggle.putExtra("id",a.id);w.onReceive(c,toggle);assertFalse(Timetable.load(c,a.id).enabled);
        w.onDeleted(c,new int[]{12});assertFalse(Timetable.prefs(c).contains(AlarmWidget.key(12)));
    }
    MediaController apple(int initial){
        ResolveInfo info=new ResolveInfo();info.activityInfo=new ActivityInfo();info.activityInfo.name="AppleSearch";info.activityInfo.packageName=AppleMusicRequest.PLAYER;
        info.activityInfo.applicationInfo=new ApplicationInfo();info.activityInfo.applicationInfo.packageName=AppleMusicRequest.PLAYER;
        Shadows.shadowOf(c.getPackageManager()).addResolveInfoForIntent(AppleMusicRequest.playlist("朝"),info);
        Shadows.shadowOf(c.getSystemService(NotificationManager.class)).setNotificationListenerAccessGranted(new ComponentName(c,PlaybackAccess.class),true);
        MediaSession session=new MediaSession(c,"external");
        MediaController controller=session.getController();
        Shadows.shadowOf(controller).setPackageName(AppleMusicRequest.PLAYER);
        ((MockController)org.robolectric.shadow.api.Shadow.extract(controller)).queueTitle="朝";
        setState(controller,initial);
        Shadows.shadowOf(c.getSystemService(MediaSessionManager.class)).addController(controller);
        return controller;
    }
    final java.util.Set<MediaSession.Token> audiblePlayers=new java.util.HashSet<>();
    void simulateOutput(MediaController player,int state){
        if(state==PlaybackState.STATE_PLAYING)audiblePlayers.add(player.getSessionToken());
        else audiblePlayers.remove(player.getSessionToken());
        Shadows.shadowOf(c.getSystemService(AudioManager.class)).setIsMusicActive(!audiblePlayers.isEmpty());
    }
    void setState(MediaController controller,int state){
        simulateOutput(controller,state);
        Shadows.shadowOf(controller).setPlaybackState(new PlaybackState.Builder().setState(state,0,1).build());
    }
    void advance(int ms){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));}
    @Test public void appleStartsAndSnoozePausesOnlyItsSession(){
        MediaController ctrl=apple(PlaybackState.STATE_PAUSED);
        c.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC,5,0);
        start(alarm("朝"));assertEquals(WakeAudio.Result.WAITING,s.sound.state);advance(1200);assertTrue(s.sound.requestSent);
        setState(ctrl,PlaybackState.STATE_PLAYING);advance(2300);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        WakeAudio old=s.sound;assertSame(ctrl,old.owned);s.finishAlarm(true);
        assertEquals(WakeAudio.Result.ENDED,old.state);
        assertEquals(1,MockTransport.pauses);
    }
    @Test public void zeroMediaPlaysAtMaximumAndSnoozeRestoresZero(){
        MediaController ctrl=apple(PlaybackState.STATE_PAUSED);AudioManager audio=c.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,0,0);
        start(alarm("朝"));advance(1200);setState(ctrl,PlaybackState.STATE_PLAYING);advance(6000);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        s.finishAlarm(true);assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }
    @Test public void unresponsiveAppleFallsBackAndStreamLossTriggersTone(){
        MediaController ctrl=apple(PlaybackState.STATE_PAUSED);start(alarm("朝"));advance(14000);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);s.finishAlarm(false);
        c.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC,5,0);
        start(alarm("朝"));advance(1200);setState(ctrl,PlaybackState.STATE_PLAYING);advance(2300);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);setState(ctrl,PlaybackState.STATE_PAUSED);advance(9800);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);
    }
    @Test public void stopPreservesAlreadyPlayingMusic(){
        apple(PlaybackState.STATE_PLAYING);start(alarm("朝"));advance(1200);assertTrue(s.sound.requestSent);advance(13000);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);s.finishAlarm(false);assertEquals(0,MockTransport.pauses);
    }
    @Test public void bufferingDuringFirstTrackDoesNotSwitchToAlarmTone(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        c.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC,5,0);
        start(alarm("朝"));advance(1200);setState(player,PlaybackState.STATE_PLAYING);advance(2300);
        setState(player,PlaybackState.STATE_BUFFERING);advance(7000);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);assertEquals(0,MockTransport.pauses);
        setState(player,PlaybackState.STATE_PLAYING);advance(2300);assertSame(player,s.sound.owned);
    }
    @Test public void latePlayingStateAfterConnectionDoesNotStopSong(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        c.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC,5,0);
        start(alarm("朝"));advance(1200);setState(player,PlaybackState.STATE_CONNECTING);advance(9500);
        setState(player,PlaybackState.STATE_PLAYING);advance(2300);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);assertEquals(0,MockTransport.pauses);
    }
    @Test public void handoffTracksPlayingSessionEvenWhenOldSessionRemains(){
        MediaController old=apple(PlaybackState.STATE_PAUSED);
        c.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC,5,0);
        start(alarm("朝"));advance(1200);setState(old,PlaybackState.STATE_PLAYING);advance(900);
        MediaController next=apple(PlaybackState.STATE_PLAYING);
        setState(old,PlaybackState.STATE_PAUSED);advance(9000);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);assertSame(next,s.sound.owned);
        s.finishAlarm(true);assertEquals(1,MockTransport.pauses);
    }
    @Test public void alreadyPlayingPreviewCanSwitchToAlarmPlaylist(){
        MediaController player=apple(PlaybackState.STATE_PLAYING);
        Shadows.shadowOf(player).setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,"試聴中").build());
        c.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC,5,0);
        start(alarm("朝"));advance(1200);assertTrue(s.sound.requestSent);
        Shadows.shadowOf(player).setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,"朝の曲").build());
        advance(2600);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);assertSame(player,s.sound.owned);
        s.finishAlarm(false);assertEquals(1,MockTransport.pauses);
    }
    @Test public void reselectingSameTrackRecognizesPositionReset(){
        MediaController player=apple(PlaybackState.STATE_PLAYING);
        c.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC,5,0);
        advance(4000);start(alarm("朝"));advance(1200);
        // Same track and reported position, but the new position anchor restarts playback.
        setState(player,PlaybackState.STATE_PLAYING);advance(2300);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);assertSame(player,s.sound.owned);
    }
    @Test public void waitingForAppleNeverOpensItsScreenFromTheService(){
        apple(PlaybackState.STATE_PAUSED);
        start(alarm("朝"));advance(9500);
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        assertNull(s.notification(true).fullScreenIntent);assertNull(s.notification(true).contentIntent);
    }
    @Test public void pendingAlarmKeepsItsOriginalScreenModeWhenItBecomesAudible(){
        screenOff();Alarm first=alarm("");start(first);
        allowAlarmScreen();Alarm second=alarm("");start(second);
        assertTrue(Timetable.load(c,first.id).wakeScreen);assertFalse(Timetable.load(c,second.id).wakeScreen);
        screenOff();s.finishAlarm(false);
        assertEquals(second.id,s.current.id);
        assertNull(timerNotice(RingService.NOTICE).fullScreenIntent);assertNull(wakePanel());
        Notification popup=timerNotice(RingService.NOTICE);
        assertEquals("停止",popup.actions[0].title);
        s.onDestroy();s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(null,0,3);
        assertEquals(second.id,s.current.id);assertNull(s.notification(true).fullScreenIntent);
        assertEquals(popup.actions[0].actionIntent,s.notification(true).actions[0].actionIntent);
    }
    @Test public void awakeEditorAndHomeKeepFocusWithDirectPopupStop(){
        allowAlarmScreen();var editor=Robolectric.buildActivity(Editor.class).setup();
        editor.windowFocusChanged(true);Alarm a=alarm("");start(a);advance(2000);
        Notification n=timerNotice(RingService.NOTICE);assertNotNull(n);
        assertNull(n.fullScreenIntent);assertNull(n.contentIntent);
        assertEquals("android.app.Notification$BigTextStyle",n.extras.getString(Notification.EXTRA_TEMPLATE));
        assertEquals(NotificationManager.IMPORTANCE_HIGH,c.getSystemService(NotificationManager.class)
                .getNotificationChannel(n.getChannelId()).getImportance());
        assertEquals(1,n.actions.length);assertEquals("停止",n.actions[0].title);
        assertNull(Shadows.shadowOf(editor.get()).getNextStartedActivity());
        // Turning the screen off after the alarm started cannot convert the popup into a wake screen.
        screenOff();s.refreshNotification();advance(7800);
        assertNull(s.notification(false).fullScreenIntent);assertNull(wakePanel());
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        Intent stop=Shadows.shadowOf(n.actions[0].actionIntent).getSavedIntent();
        assertEquals(Timetable.STOP,stop.getAction());assertEquals(a.id,stop.getStringExtra("id"));
        s.onStartCommand(stop,0,2);assertNull(s.current);assertNull(timerNotice(RingService.NOTICE));
        assertEquals(1,Timetable.load(c,a.id).snoozeNumber);
        editor.pause().stop().destroy();
    }
    @Test public void foregroundDoesNotRepeatSearchDuringStartup(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        c.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC,5,0);
        startFromAod(alarm("朝"));advance(1200);assertTrue(s.sound.requestSent);
        var screen=openRing();
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        screen.windowFocusChanged(true);
        setState(player,PlaybackState.STATE_BUFFERING);advance(7000);
        screen.windowFocusChanged(false);screen.windowFocusChanged(true);
        assertEquals(1,MockTransport.searches);
        assertNull(Shadows.shadowOf(screen.get()).getNextStartedActivity());
        screen.pause().stop().destroy();
    }
    private void startFromAod(Alarm a){
        var display=c.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(android.view.Display.DEFAULT_DISPLAY);
        Shadows.shadowOf(display).setState(android.view.Display.STATE_DOZE);
        start(a);
        Shadows.shadowOf(display).setState(android.view.Display.STATE_ON);
    }
    private org.robolectric.android.controller.ActivityController<RingActivity> openRing(){
        var screen=Robolectric.buildActivity(RingActivity.class,
            Shadows.shadowOf(s.notification(true).fullScreenIntent).getSavedIntent()).setup();
        screen.windowFocusChanged(true);return screen;
    }
    @Test public void delayedColdSessionReceivesSelectionWithoutAnActivityLaunch(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        var manager=Shadows.shadowOf(c.getSystemService(MediaSessionManager.class));
        manager.clearControllers();start(pinned());advance(1200);
        assertFalse(s.sound.requestSent);assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        manager.addController(player);advance(400);
        assertEquals("list-exact",MockTransport.lastId);
        meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);advance(2300);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);assertNull(Shadows.shadowOf(s).getNextStartedActivity());
    }
    @Test public void compatibilityLaunchReturnsOnlyTheAlarmTaskToFrontOnce(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        startFromAod(pinned());var screen=openRing();RingActivity ring=screen.get();
        var own=org.robolectric.shadows.ShadowAppTask.newInstance();
        var other=org.robolectric.shadows.ShadowAppTask.newInstance();
        var ownInfo=new ActivityManager.RecentTaskInfo();ownInfo.taskId=ring.getTaskId();
        var otherInfo=new ActivityManager.RecentTaskInfo();otherInfo.taskId=ownInfo.taskId+1;
        Shadows.shadowOf(own).setTaskInfo(ownInfo);Shadows.shadowOf(other).setTaskInfo(otherInfo);
        Shadows.shadowOf(ring.getSystemService(ActivityManager.class)).setAppTasks(java.util.List.of(other,own));
        advance(5500);assertNull(Shadows.shadowOf(ring).getNextStartedActivity());
        advance(1000);Intent request=Shadows.shadowOf(ring).getNextStartedActivity();
        assertNotNull(request);assertEquals(AppleMusicRequest.PLAYER,request.getPackage());
        assertNotEquals(0,request.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK);
        assertTrue(Shadows.shadowOf(own).hasMovedToFront());assertFalse(Shadows.shadowOf(other).hasMovedToFront());
        meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);advance(8000);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);assertNull(Shadows.shadowOf(ring).getNextStartedActivity());
        screen.pause().stop().destroy();
    }
    @Test public void missingTaskInfoStillReturnsToSameRingingOccurrence(){
        apple(PlaybackState.STATE_PAUSED);startFromAod(pinned());var screen=openRing();RingActivity ring=screen.get();
        Shadows.shadowOf(ring.getSystemService(ActivityManager.class)).setAppTasks(java.util.List.of());
        advance(6500);
        // Started activities are recorded newest first.
        Intent top=Shadows.shadowOf(ring).getNextStartedActivity();
        assertNotNull(top);assertEquals(RingActivity.class.getName(),top.getComponent().getClassName());
        assertEquals(s.current.id,top.getStringExtra("id"));assertEquals(s.current.ringing,top.getLongExtra("stamp",0));
        assertEquals(AppleMusicRequest.PLAYER,Shadows.shadowOf(ring).getNextStartedActivity().getPackage());
        screen.pause().stop().destroy();
    }
    @Test public void stoppingFromTheVisibleAlarmEndsTheBackgroundSong(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);startFromAod(pinned());var screen=openRing();
        meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);advance(2300);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        dragStop(ringFace(screen.get()),0,0,-74,false);
        Intent stop=Shadows.shadowOf(screen.get()).getNextStartedService();
        assertNotNull(stop);assertEquals(Timetable.STOP,stop.getAction());
        s.onStartCommand(stop,0,2);assertNull(s.current);assertEquals(1,MockTransport.pauses);
        screen.pause().stop().destroy();
    }
    @Test public void leavingOrStoppingRingControlsCancelsAnyScreenHandoff(){
        apple(PlaybackState.STATE_PAUSED);startFromAod(pinned());var screen=openRing();
        screen.windowFocusChanged(false);screen.pause().stop();advance(7000);
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        s.finishAlarm(false);advance(7000);assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        screen.destroy();
    }
    @Test public void stuckBufferingStillUsesAlarmTone(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        c.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC,5,0);
        start(alarm("朝"));advance(1200);setState(player,PlaybackState.STATE_PLAYING);advance(2300);
        setState(player,PlaybackState.STATE_BUFFERING);advance(22300);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);assertNotNull(s.sound.tone);
    }
    @Test public void startupWaitIsBoundedEvenWhileConnecting(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        c.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC,5,0);
        start(alarm("朝"));advance(1200);setState(player,PlaybackState.STATE_CONNECTING);advance(21500);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);
    }
    MusicChoice myList(){
        return new MusicChoice("朝","list-exact",java.util.List.of(new MusicChoice.Track("track1","朝の曲","A"),
            new MusicChoice.Track("track2","2曲目","B")));
    }
    Alarm pinned(){Alarm a=alarm("朝");a.choice=myList();Timetable.store(c,a);return a;}
    void meta(MediaController ctrl,String id,String title,String artist){
        Shadows.shadowOf(ctrl).setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_MEDIA_ID,id)
            .putString(MediaMetadata.METADATA_KEY_TITLE,title).putString(MediaMetadata.METADATA_KEY_ARTIST,artist).build());
    }
    @Test public void pausedForeignTrackIsInaudibleFromTheFirstTransportCommand(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        AudioManager audio=c.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,7,0);
        meta(player,"old","直前に止めた曲","別の歌手");
        MockTransport.onMediaId=()->setState(player,PlaybackState.STATE_PLAYING);
        start(pinned());
        assertEquals("no old audio before the first poll",0,MockTransport.volumeAtDispatch);
        advance(970);assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        assertEquals(0,MockTransport.plays);
        meta(player,"track1","朝の曲","A");advance(2500);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        s.finishAlarm(true);assertEquals(7,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }
    @Test public void unknownItemIsAlsoSilentDuringTheSearchRetry(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        start(pinned());advance(3500);
        assertEquals(1,MockTransport.searches);assertEquals(0,MockTransport.volumeAtDispatch);
        assertEquals(0,MockTransport.plays);
        meta(player,"track1","朝の曲","A");
        MockTransport.onPlay=()->setState(player,PlaybackState.STATE_PLAYING);
        advance(2600);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
    }
    void seekable(MediaController player,int state,long position){
        simulateOutput(player,state);
        Shadows.shadowOf(player).setPlaybackState(new PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY_FROM_MEDIA_ID|PlaybackState.ACTION_SEEK_TO)
            .setState(state,position,state==PlaybackState.STATE_PLAYING?1:0,SystemClock.elapsedRealtime()).build());
    }
    @Test public void earlyNowPlayingMetadataStaysSilentAndVerifiedSongIsRewoundOnce(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);meta(player,"old","前の曲","X");
        AudioManager audio=c.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,6,0);
        MockTransport.onMediaId=()->{meta(player,"track1","朝の曲","A");seekable(player,PlaybackState.STATE_PLAYING,88000);};
        start(pinned());advance(1400);
        assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));assertEquals(0,MockTransport.seeks);
        advance(500);assertEquals(1,MockTransport.seeks);assertEquals(0,MockTransport.volumeAtDispatch);
        assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        seekable(player,PlaybackState.STATE_PLAYING,0);advance(600);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        advance(4000);assertEquals(1,MockTransport.seeks);
        s.finishAlarm(false);assertEquals(6,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }
    @Test public void metadataFlipOrSessionHandoffRestartsSilentConfirmation(){
        MediaController first=apple(PlaybackState.STATE_PAUSED);start(pinned());
        AudioManager audio=c.getSystemService(AudioManager.class);
        meta(first,"track1","朝の曲","A");setState(first,PlaybackState.STATE_PLAYING);advance(950);
        assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        meta(first,"old","前の曲","X");advance(200);meta(first,"track1","朝の曲","A");advance(900);
        assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        MediaController next=apple(PlaybackState.STATE_PLAYING);meta(next,"track1","朝の曲","A");
        setState(first,PlaybackState.STATE_PAUSED);advance(1100);
        assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        advance(1100);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);assertSame(next,s.sound.owned);
    }
    @Test public void occupiedIdWithDifferentTitleIsNotTheAlarmTrack(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        meta(player,"track1","前の曲","X");start(pinned());
        assertEquals(0,MockTransport.volumeAtDispatch);
        assertEquals(MusicChoice.DIFFERENT,myList().index(player));
    }
    @Test public void stopDuringMuteSettlingNeverTouchesAppleAndRestoresVolume(){
        apple(PlaybackState.STATE_PAUSED);AudioManager audio=c.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,6,0);
        fire(pinned());advance(100);assertNull(MockTransport.lastId);assertEquals(0,MockTransport.searches);
        assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        s.finishAlarm(true);advance(5000);assertNull(MockTransport.lastId);assertEquals(0,MockTransport.plays);
        assertEquals(6,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }
    @Test public void staleActiveQueueItemBlocksEarlyMetadataUntilTheItemChanges(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);meta(player,"old","前の曲","X");start(pinned());
        var shadow=(MockController)org.robolectric.shadow.api.Shadow.extract(player);
        shadow.queue=java.util.List.of(queueItem("old","前の曲",41),queueItem("track1","朝の曲",42));
        meta(player,"track1","朝の曲","A");
        simulateOutput(player,PlaybackState.STATE_PLAYING);
        Shadows.shadowOf(player).setPlaybackState(new PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING,25000,1)
            .setActiveQueueItemId(41).build());
        advance(2300);assertEquals(0,c.getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_MUSIC));
        Shadows.shadowOf(player).setPlaybackState(new PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING,0,1)
            .setActiveQueueItemId(42).build());
        advance(2400);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
    }
    @Test public void missingSeekAcknowledgementCannotRestartOrSilenceTheAlarmIndefinitely(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);start(pinned());
        meta(player,"track1","朝の曲","A");seekable(player,PlaybackState.STATE_PLAYING,4000);
        advance(4100);assertEquals(1,MockTransport.seeks);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        assertEquals(0,MockTransport.plays);assertEquals(0,MockTransport.searches);
    }
    @Test public void aCorrectTitleWithTheForeignPlaybackPositionRemainsSilent(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        meta(player,"old","前の曲","X");seekable(player,PlaybackState.STATE_PAUSED,88000);
        start(pinned());meta(player,"track1","朝の曲","A");seekable(player,PlaybackState.STATE_PLAYING,88050);
        advance(3500);assertEquals(1,MockTransport.seeks);assertEquals(WakeAudio.Result.WAITING,s.sound.state);
        AudioManager audio=c.getSystemService(AudioManager.class);
        assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        seekable(player,PlaybackState.STATE_PLAYING,50);advance(1000);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);assertEquals(1,MockTransport.seeks);
    }
    @Test public void zeroIndexAlsoMutesTheStreamAndSnoozeRestoresItsOriginalMuteState(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);meta(player,"old","前の曲","X");
        AudioManager audio=c.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,0,0);
        boolean originalMute=audio.isStreamMute(AudioManager.STREAM_MUSIC);
        start(pinned());assertTrue(audio.isStreamMute(AudioManager.STREAM_MUSIC));
        assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        s.finishAlarm(true);assertEquals(originalMute,audio.isStreamMute(AudioManager.STREAM_MUSIC));
        assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }
    @Test public void songThatStartsJustBeforeTimeoutCanFinishSilentConfirmation(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);start(pinned());advance(11600);
        meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);
        advance(1000);assertNull(s.sound.tone);assertEquals(WakeAudio.Result.WAITING,s.sound.state);
        advance(1400);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
    }
    void allowPrepare(MediaController player,long actions){
        Shadows.shadowOf(player).setPlaybackState(new PlaybackState.Builder().setState(PlaybackState.STATE_PAUSED,45000,0)
            .setActions(actions).build());
    }
    @Test public void prepareSelectsWithoutPlayingThenStartsOnlyTheConfirmedSong(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        allowPrepare(player,PlaybackState.ACTION_PREPARE_FROM_MEDIA_ID|PlaybackState.ACTION_PLAY_FROM_MEDIA_ID);
        meta(player,"old","前の曲","X");
        AudioManager audio=c.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,5,0);start(pinned());
        assertEquals("list-exact",MockTransport.preparedId);assertEquals(0,MockTransport.volumeAtDispatch);
        advance(800);assertNull(MockTransport.lastId);assertEquals(0,MockTransport.plays);
        meta(player,"track1","朝の曲","A");
        MockTransport.onPlay=()->{
            assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
            setState(player,PlaybackState.STATE_PLAYING);
        };
        advance(2500);assertEquals(1,MockTransport.plays);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        s.finishAlarm(false);assertEquals(5,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }
    @Test public void ignoredPrepareFallsBackToTargetedPlaybackWhileStillSilent(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        allowPrepare(player,PlaybackState.ACTION_PREPARE_FROM_MEDIA_ID|PlaybackState.ACTION_PLAY_FROM_MEDIA_ID);
        meta(player,"old","前の曲","X");start(pinned());advance(1800);
        assertEquals("list-exact",MockTransport.preparedId);assertEquals("list-exact",MockTransport.lastId);
        assertEquals(0,MockTransport.volumeAtDispatch);assertEquals(0,MockTransport.plays);
        meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);advance(2300);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
    }
    @Test public void snoozingDuringSearchPreparationRestoresVolumeWithoutStartingApple(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        allowPrepare(player,PlaybackState.ACTION_PREPARE_FROM_SEARCH|PlaybackState.ACTION_PLAY_FROM_SEARCH);
        meta(player,"old","前の曲","X");
        AudioManager audio=c.getSystemService(AudioManager.class);audio.setStreamVolume(AudioManager.STREAM_MUSIC,6,0);
        start(pinned());assertEquals("朝の曲 A",MockTransport.preparedQuery);assertEquals(0,MockTransport.volumeAtDispatch);
        advance(500);s.finishAlarm(true);meta(player,"track1","朝の曲","A");advance(4000);
        assertEquals(0,MockTransport.plays);assertEquals(0,MockTransport.searches);assertNull(MockTransport.lastId);
        assertEquals(6,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }
    @Test public void matchedBufferingItemCanBecomeAudibleBeforeReportingPlaying(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);meta(player,"old","前の曲","X");
        AudioManager audio=c.getSystemService(AudioManager.class);audio.setStreamVolume(AudioManager.STREAM_MUSIC,0,0);
        start(pinned());setState(player,PlaybackState.STATE_BUFFERING);advance(500);
        assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        meta(player,"track1","朝の曲","A");advance(1400);assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        advance(2050);assertEquals(1,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        setState(player,PlaybackState.STATE_PLAYING);advance(2300);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);s.finishAlarm(false);
        assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }
    @Test public void playerThatWaitsForAudibleOutputStartsEvenFromVolumeZero(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        AudioManager audio=c.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,0,0);
        meta(player,"track1","朝の曲","A");
        MockTransport.onMediaId=()->{
            if(MockTransport.volumeAtDispatch>0)setState(player,PlaybackState.STATE_PLAYING);
        };
        start(pinned());assertEquals(0,MockTransport.volumeAtDispatch);advance(5800);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        s.finishAlarm(false);assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }
    @Test public void lateMetadataDoesNotPauseAStartingSong(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);start(pinned());
        setState(player,PlaybackState.STATE_PLAYING);advance(6000);
        assertEquals(0,MockTransport.pauses);
        meta(player,"track1","朝の曲","A");advance(2500);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
    }
    @Test public void alreadyPlayingRegisteredSongRemainsAudibleWhenPlayerKeepsItsPosition(){
        MediaController player=apple(PlaybackState.STATE_PLAYING);
        meta(player,"track1","朝の曲","A");start(pinned());advance(15000);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        assertNull(s.sound.tone);
    }
    @Test public void resumesOnlyTheRegisteredTrackIfAppleLeavesItPaused(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        MockTransport.onPlay=()->setState(player,PlaybackState.STATE_PLAYING);
        meta(player,"old","前の曲","X");start(pinned());advance(1200);
        assertEquals(0,MockTransport.plays);
        meta(player,"track1","朝の曲","A");advance(2500);
        assertEquals(1,MockTransport.plays);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        assertEquals(0,MockTransport.pauses);
    }
    @Test public void oldPlayingSongIsMutedBeforeDispatchAndConfirmedSongFadesIn(){
        MediaController ctrl=apple(PlaybackState.STATE_PLAYING);
        meta(ctrl,"old","前の曲","X");
        AudioManager audio=c.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,6,0);
        MockTransport.volumeAtDispatch=-1;start(pinned());
        assertEquals(0,MockTransport.volumeAtDispatch);
        advance(200);assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        meta(ctrl,"track1","朝の曲","A");advance(1750);
        int first=audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        assertTrue(first>0 && first<audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        advance(450);
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        assertNull(s.sound.tone);
        s.finishAlarm(false);assertEquals(6,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }
    @Test public void quietStartPrecedesBackgroundSearchRegardlessOfAdvertisedActions(){
        MediaController ctrl=apple(PlaybackState.STATE_PAUSED);
        AudioManager audio=c.getSystemService(AudioManager.class);
        Shadows.shadowOf(ctrl).setPlaybackState(new PlaybackState.Builder().setState(PlaybackState.STATE_PAUSED,0,0)
            .setActions(PlaybackState.ACTION_PLAY_FROM_SEARCH).build());
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,5,0);
        MockTransport.volumeAtDispatch=-1;start(alarm("朝"));
        assertEquals(0,MockTransport.volumeAtDispatch);
        s.finishAlarm(false);assertEquals(5,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        setState(ctrl,PlaybackState.STATE_PAUSED);
        MockTransport.volumeAtDispatch=-1;start(alarm("朝"));assertTrue(s.sound.requestSent);
        assertEquals(0,MockTransport.volumeAtDispatch);
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());s.finishAlarm(false);
        assertEquals(5,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }
    @Test public void staleMetadataDuringFadeRemutesAndDismissCancelsPendingSteps(){
        MediaController ctrl=apple(PlaybackState.STATE_PAUSED);
        AudioManager audio=c.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,6,0);
        start(pinned());meta(ctrl,"track1","朝の曲","A");setState(ctrl,PlaybackState.STATE_PLAYING);
        advance(1750);assertTrue(audio.getStreamVolume(AudioManager.STREAM_MUSIC)>0);
        meta(ctrl,"stale","前の曲","X");
        advance(80);assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        meta(ctrl,"track1","朝の曲","A");advance(140);
        s.finishAlarm(true);advance(1200);
        assertEquals(6,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }
    @Test public void exactPlaylistBeatsSameNamedSearchAndWrongArtistNeverTriggersMax(){
        MediaController ctrl=apple(PlaybackState.STATE_PAUSED);AudioManager audio=c.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,3,0);MockTransport.lastId=null;
        start(pinned());assertEquals("list-exact",MockTransport.lastId);
        meta(ctrl,"other","朝の曲","他の歌手");setState(ctrl,PlaybackState.STATE_PLAYING);advance(2600);
        assertEquals("track1",MockTransport.lastId);assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        meta(ctrl,"track1","朝の曲","A");advance(2500);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        meta(ctrl,"track2","2曲目","B");advance(1500);assertEquals(1,s.sound.currentTrack);
        s.finishAlarm(false);assertEquals(3,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }
    @Test public void repeatedWrongTrackUsesFullAlarmToneAndRestoresBothStreams(){
        MediaController ctrl=apple(PlaybackState.STATE_PAUSED);AudioManager audio=c.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,1,0);audio.setStreamVolume(AudioManager.STREAM_ALARM,2,0);
        start(pinned());meta(ctrl,"foreign","無関係","X");setState(ctrl,PlaybackState.STATE_PLAYING);advance(16000);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);
        assertEquals(1,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_ALARM),audio.getStreamVolume(AudioManager.STREAM_ALARM));
        s.finishAlarm(false);assertEquals(2,audio.getStreamVolume(AudioManager.STREAM_ALARM));
    }
    @Test public void ignoringTrackIdRetriesUsingTitleAndArtistBeforeFallback(){
        MediaController ctrl=apple(PlaybackState.STATE_PAUSED);
        AudioManager audio=c.getSystemService(AudioManager.class);audio.setStreamVolume(AudioManager.STREAM_MUSIC,4,0);
        start(pinned());meta(ctrl,"other","おすすめ曲","X");setState(ctrl,PlaybackState.STATE_PLAYING);advance(4100);
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        Bundle extras=MockTransport.searchExtras;assertNotNull(extras);
        assertEquals("朝の曲",extras.getString(android.provider.MediaStore.EXTRA_MEDIA_TITLE));
        assertEquals("A",extras.getString(android.provider.MediaStore.EXTRA_MEDIA_ARTIST));
        assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        meta(ctrl,"different-context-id","朝の曲","A");advance(2500);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);s.finishAlarm(false);
        assertEquals(4,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }
    @Test public void clockToneIsMaxWithoutChangingMusicAndOrphanSnapshotCanRecover(){
        AudioManager audio=c.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_ALARM,1,0);audio.setStreamVolume(AudioManager.STREAM_MUSIC,3,0);
        start(alarm(""));assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_ALARM),audio.getStreamVolume(AudioManager.STREAM_ALARM));
        assertEquals(3,audio.getStreamVolume(AudioManager.STREAM_MUSIC));s.finishAlarm(false);
        assertEquals(1,audio.getStreamVolume(AudioManager.STREAM_ALARM));
        new AlarmVolume(c).maximum(AudioManager.STREAM_MUSIC);new AlarmVolume(c).restore();
        assertEquals(3,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }
    @Test public void legacyNameAndPinnedSelectionsRoundTrip() throws Exception{
        Alarm legacy=Alarm.decode("old","{\"h\":7,\"m\":5,\"enabled\":true,\"playlist\":\"朝\"}");assertNull(legacy.choice);
        legacy.choice=myList();Alarm copy=Alarm.decode("old",legacy.encode());
        assertEquals("list-exact",copy.choice.listId);assertEquals("B",copy.choice.tracks.get(1).artist);
        assertEquals("vnd.android.cursor.item/playlist",AppleMusicRequest.playlist("朝").getStringExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS));
    }
    @Test public void legacyNameDoesNotBoostUnrelatedAppleQueue(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        AudioManager audio=c.getSystemService(AudioManager.class);audio.setStreamVolume(AudioManager.STREAM_MUSIC,2,0);
        start(alarm("別名"));advance(1200);
        setState(player,PlaybackState.STATE_PLAYING);advance(5000);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);
        assertTrue(s.sound.fallbackReason.contains("リスト名"));assertEquals(2,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }
    @Test public void currentTrackButtonCapturesTheActualPlayingArtistAndId(){
        MediaController player=apple(PlaybackState.STATE_PLAYING);meta(player,"m12","月","夜");
        Editor editor=Robolectric.buildActivity(Editor.class).setup().get();
        MusicChoice chosen=MusicPicker.currentTrack(editor);assertNotNull(chosen);editor.selected(chosen);
        assertEquals("m12",editor.choice.tracks.get(0).id);assertEquals("夜",editor.choice.tracks.get(0).artist);
        editor.playlist.setText("別の名前");assertNull(editor.choice);
    }
    @Test public void queuePickerSavesOnlyTheTracksTheUserChecks(){
        MediaController player=apple(PlaybackState.STATE_PLAYING);
        MockController remote=org.robolectric.shadow.api.Shadow.extract(player);
        remote.queue=java.util.List.of(queueItem("song1","朝の曲",1),queueItem("extra","おすすめ曲",2));
        Editor editor=Robolectric.buildActivity(Editor.class).setup().get();
        MusicPicker picker=new MusicPicker(editor);picker.open();
        assertEquals(2,picker.dialog.getListView().getCount());
        picker.dialog.getListView().performItemClick(null,0,0);
        picker.dialog.getButton(-1).performClick();
        assertEquals("朝",editor.choice.label);assertEquals(1,editor.choice.tracks.size());
        assertEquals("song1",editor.choice.tracks.get(0).id);
    }
    MediaSession.QueueItem queueItem(String id,String title,long index){
        return new MediaSession.QueueItem(new MediaDescription.Builder().setMediaId(id)
            .setTitle(title).setSubtitle("歌手").build(),index);
    }
    @Test public void titleAloneCannotConfirmADifferentRecording(){
        MusicChoice.Track chosen=new MusicChoice.Track("first","朝","");
        assertFalse(chosen.matches(new MusicChoice.Track("","朝","")));
        assertTrue(chosen.matches(new MusicChoice.Track("first","朝","")));
    }
    @Test public void homeAlarmUsesExactQueueItemWhenSearchAndPlaybackIdAreIgnored(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        meta(player,"old","未登録の曲","別の歌手");
        MockController shadow=org.robolectric.shadow.api.Shadow.extract(player);
        shadow.queue=java.util.List.of(
            new MediaSession.QueueItem(new MediaDescription.Builder().setTitle("朝の曲").setSubtitle("他の歌手").build(),12),
            new MediaSession.QueueItem(new MediaDescription.Builder().setTitle("朝の曲").setSubtitle("A").build(),29));
        start(pinned());advance(3500);assertEquals(-1,MockTransport.queueSelection);
        advance(3200);
        assertEquals(29,MockTransport.queueSelection);assertEquals(0,MockTransport.volumeAtDispatch);
        assertEquals(0,MockTransport.plays);
        meta(player,"contextual","朝の曲","A");MockTransport.onPlay=()->setState(player,PlaybackState.STATE_PLAYING);
        advance(3200);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());
    }
    @Test public void registeredTrackIdRetriesWhenAppleOnlyAdvertisesPlayPause(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        Shadows.shadowOf(player).setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY)
            .setState(PlaybackState.STATE_PAUSED,0,0).build());
        MockTransport.onMediaId=()->{meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);};
        start(pinned());assertNull(MockTransport.lastId);
        advance(9000);assertEquals("track1",MockTransport.lastId);assertEquals(0,MockTransport.volumeAtDispatch);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
    }
    @Test public void homeAlarmRestartsDormantAppleThenSelectsUnderMute(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        var manager=Shadows.shadowOf(c.getSystemService(MediaSessionManager.class));manager.clearControllers();
        MockSessions.keyTarget=AppleMusicRequest.PLAYER;
        AudioManager audio=c.getSystemService(AudioManager.class);audio.setStreamVolume(AudioManager.STREAM_MUSIC,6,0);
        start(pinned());advance(2000);
        var keys=Shadows.shadowOf(audio).getDispatchedMediaKeyEvents();
        assertEquals(2,keys.size());assertEquals(android.view.KeyEvent.KEYCODE_MEDIA_PLAY,keys.get(0).getKeyCode());
        assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        meta(player,"old","再開された前の曲","X");setState(player,PlaybackState.STATE_PLAYING);
        manager.addController(player);advance(350);assertTrue(MockTransport.pauses>0);
        assertEquals("list-exact",MockTransport.lastId);assertEquals(0,MockTransport.volumeAtDispatch);
        meta(player,"track1","朝の曲","A");advance(3000);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);assertNull(s.sound.tone);
        s.finishAlarm(false);assertEquals(6,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }
    @Test public void coldWakeIsCancelledOnStopAndNeverSentToAnotherPlayer(){
        apple(PlaybackState.STATE_PAUSED);Shadows.shadowOf(c.getSystemService(MediaSessionManager.class)).clearControllers();
        var audio=Shadows.shadowOf(c.getSystemService(AudioManager.class));MockSessions.keyTarget="other.player";
        start(pinned());advance(2000);assertTrue(audio.getDispatchedMediaKeyEvents().isEmpty());s.finishAlarm(false);
        MockSessions.keyTarget=AppleMusicRequest.PLAYER;start(pinned());advance(2000);s.finishAlarm(false);
        var keys=audio.getDispatchedMediaKeyEvents();assertEquals(4,keys.size());
        assertEquals(android.view.KeyEvent.KEYCODE_MEDIA_PAUSE,keys.get(3).getKeyCode());
    }
    private MediaController dormantAppleWithReceiver(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        Shadows.shadowOf(c.getSystemService(MediaSessionManager.class)).clearControllers();
        MockSessions.keyTarget="other.player";
        ResolveInfo result=new ResolveInfo();result.activityInfo=new ActivityInfo();
        result.activityInfo.applicationInfo=new ApplicationInfo();
        result.activityInfo.applicationInfo.packageName=AppleMusicRequest.PLAYER;
        result.activityInfo.packageName=AppleMusicRequest.PLAYER;result.activityInfo.name="test.PlayerButton";
        result.activityInfo.enabled=true;result.activityInfo.exported=true;
        Shadows.shadowOf(c.getPackageManager()).addResolveInfoForIntent(
            new Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(AppleMusicRequest.PLAYER),result);
        return player;
    }
    private java.util.List<Intent> appleButtons(){
        return Shadows.shadowOf((Application)c).getBroadcastIntents().stream()
            .filter(i->Intent.ACTION_MEDIA_BUTTON.equals(i.getAction()))
            .collect(java.util.stream.Collectors.toList());
    }
    @Test public void coldAppleReceivesDirectWakeWhenAndroidRemembersAnotherPlayer(){
        MediaController player=dormantAppleWithReceiver();AudioManager audio=c.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,6,0);start(pinned());advance(13000);
        assertEquals(WakeAudio.Result.WAITING,s.sound.state);assertTrue(Shadows.shadowOf(audio).getDispatchedMediaKeyEvents().isEmpty());
        assertEquals(2,appleButtons().size());
        for(Intent i:appleButtons()){
            assertEquals(new ComponentName(AppleMusicRequest.PLAYER,"test.PlayerButton"),i.getComponent());
            assertEquals(android.view.KeyEvent.KEYCODE_MEDIA_PLAY,i.getParcelableExtra(Intent.EXTRA_KEY_EVENT,android.view.KeyEvent.class).getKeyCode());
        }
        assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        MockTransport.onMediaId=()->{meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);};
        Shadows.shadowOf(c.getSystemService(MediaSessionManager.class)).addController(player);advance(2900);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);assertNull(s.sound.tone);
    }
    @Test public void stoppingBeforeAppleConnectsCancelsTheExplicitWakeAtTheSameReceiver(){
        dormantAppleWithReceiver();start(pinned());advance(1600);s.finishAlarm(false);advance(10000);
        var buttons=appleButtons();assertEquals(4,buttons.size());
        assertEquals(buttons.get(0).getComponent(),buttons.get(3).getComponent());
        assertEquals(android.view.KeyEvent.KEYCODE_MEDIA_PAUSE,
            buttons.get(3).getParcelableExtra(Intent.EXTRA_KEY_EVENT,android.view.KeyEvent.class).getKeyCode());
        assertTrue(Shadows.shadowOf(c.getSystemService(AudioManager.class)).getDispatchedMediaKeyEvents().isEmpty());
    }
    @Test public void noSessionAtTimeoutCanLaunchSelectedSongFromRetryNotification(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        var manager=Shadows.shadowOf(c.getSystemService(MediaSessionManager.class));manager.clearControllers();
        startFromAod(pinned());advance(13500);
        assertEquals("Apple Musicのプレーヤーに接続できませんでした",s.sound.fallbackReason);
        Notification n=s.notification(false);Intent retry=Shadows.shadowOf(n.actions[n.actions.length-1].actionIntent).getSavedIntent();
        var screen=Robolectric.buildActivity(RingActivity.class,retry).setup();screen.windowFocusChanged(true);advance(400);
        assertTrue(s.sound.triedScreen);assertTrue(s.sound.requestSent);
        manager.addController(player);meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);
        advance(2500);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        screen.pause().stop().destroy();
    }
    @Implements(android.media.browse.MediaBrowser.class)
    public static class RecoveringBrowser{
        static MediaController player;
        static int connections;
        android.media.browse.MediaBrowser.ConnectionCallback callback;
        @Implementation protected void __constructor__(Context context,ComponentName service,
                android.media.browse.MediaBrowser.ConnectionCallback callback,Bundle hints){this.callback=callback;}
        @Implementation protected void connect(){
            if(++connections==1){callback.onConnectionFailed();return;}
            Shadows.shadowOf(RuntimeEnvironment.getApplication().getSystemService(MediaSessionManager.class)).addController(player);
            callback.onConnected();
        }
        @Implementation protected MediaSession.Token getSessionToken(){return player.getSessionToken();}
        @Implementation protected void disconnect(){}
    }
    @Test @Config(shadows=RecoveringBrowser.class)
    public void coldPlayerConnectsOnSecondBrowseAttemptWithoutOpeningApple(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        Shadows.shadowOf(c.getSystemService(MediaSessionManager.class)).clearControllers();
        RecoveringBrowser.player=player;RecoveringBrowser.connections=0;
        ResolveInfo result=new ResolveInfo();result.serviceInfo=new ServiceInfo();
        result.serviceInfo.applicationInfo=new ApplicationInfo();
        result.serviceInfo.applicationInfo.packageName=AppleMusicRequest.PLAYER;
        result.serviceInfo.packageName=AppleMusicRequest.PLAYER;result.serviceInfo.name="test.Library";result.serviceInfo.exported=true;
        Shadows.shadowOf(c.getPackageManager()).addResolveInfoForIntent(
            new Intent(android.service.media.MediaBrowserService.SERVICE_INTERFACE).setPackage(AppleMusicRequest.PLAYER),result);
        MockTransport.onMediaId=()->{meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);};
        start(pinned());assertEquals(1,RecoveringBrowser.connections);assertFalse(s.sound.requestSent);
        advance(7000);assertEquals(2,RecoveringBrowser.connections);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());
    }
    @Test public void newPausedSessionReceivesRequestSentToDisconnectedPlayer(){
        apple(PlaybackState.STATE_PAUSED);start(pinned());advance(500);
        Shadows.shadowOf(c.getSystemService(MediaSessionManager.class)).clearControllers();
        MediaController next=apple(PlaybackState.STATE_PAUSED);
        MockTransport.onMediaId=()->{meta(next,"track1","朝の曲","A");setState(next,PlaybackState.STATE_PLAYING);};
        advance(3500);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);assertSame(next,s.sound.owned);
    }
    @Test public void fallbackNotificationCanRetryWithoutEditingTheAlarm(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);start(pinned());advance(17000);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);
        WakeAudio first=s.sound;Notification notice=s.notification(false);
        Notification.Action retry=notice.actions[notice.actions.length-1];assertEquals("登録曲を再生",retry.title);
        MockTransport.onMediaId=()->{meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);};
        assertNull(notice.fullScreenIntent);assertTrue(retry.actionIntent.isService());
        s.onStartCommand(Shadows.shadowOf(retry.actionIntent).getSavedIntent(),0,2);advance(3500);
        assertEquals(WakeAudio.Result.ENDED,first.state);assertNull(first.tone);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);assertNull(Shadows.shadowOf(s).getNextStartedActivity());
    }
    @Implements(MediaSessionManager.class)
    public static class MockSessions extends org.robolectric.shadows.ShadowMediaSessionManager{
        static String keyTarget;
        static boolean unavailable,temporaryDenial;
        @Implementation @Override protected java.util.List<MediaController> getActiveSessions(ComponentName component){
            if(temporaryDenial)throw new SecurityException("listener reconnecting");
            if(unavailable)throw new IllegalStateException("media service restarting");
            return super.getActiveSessions(component);
        }
        @Implementation protected String getMediaKeyEventSessionPackageName(){return keyTarget;}
    }
    android.media.browse.MediaBrowser.MediaItem folder(String id,String name){
        return new android.media.browse.MediaBrowser.MediaItem(new android.media.MediaDescription.Builder()
            .setMediaId(id).setTitle(name).build(),android.media.browse.MediaBrowser.MediaItem.FLAG_BROWSABLE);
    }
    @Test public void oldNameMatchesOnlyOneExactLibraryPlaylist(){
        var prefix=folder("other","朝のおすすめ");var wanted=folder("p3","朝");
        assertSame(wanted,NamedPlaylist.unique(java.util.List.of(prefix,wanted),"朝"));
        assertNull(NamedPlaylist.unique(java.util.List.of(wanted,folder("p4","朝")),"朝"));
    }
    @Implements(MediaController.class)
    public static class MockController extends org.robolectric.shadows.ShadowMediaController {
        CharSequence queueTitle;
        java.util.List<MediaSession.QueueItem> queue;
        @Implementation protected CharSequence getQueueTitle(){return queueTitle;}
        @Implementation protected java.util.List<MediaSession.QueueItem> getQueue(){return queue;}
    }
    @Implements(MediaController.TransportControls.class)
    public static class MockTransport {
        static long queueSelection;
        @Implementation protected void skipToQueueItem(long id){observeVolume();queueSelection=id;}
        static int seeks; static Runnable onSeek; static String preparedId,preparedQuery; static Bundle searchExtras; static Runnable onMediaId,onPlay,onSearch; static int searches, pauses, plays, volumeAtDispatch; static String lastId;
        static void observeVolume(){
            volumeAtDispatch=RuntimeEnvironment.getApplication().getSystemService(AudioManager.class)
                .getStreamVolume(AudioManager.STREAM_MUSIC);
        }
        @Implementation protected void seekTo(long position){assertEquals(0,position);observeVolume();seeks++;if(onSeek!=null)onSeek.run();}
        @Implementation protected void prepareFromMediaId(String id,Bundle extras){observeVolume();preparedId=id;}
        @Implementation protected void prepareFromSearch(String query,Bundle extras){observeVolume();preparedQuery=query;}
        @Implementation protected void playFromSearch(String text,Bundle extras){observeVolume();searches++;searchExtras=extras;if(onSearch!=null)onSearch.run();}
        @Implementation protected void playFromMediaId(String id,Bundle extras){observeVolume();lastId=id;if(onMediaId!=null)onMediaId.run();}
        @Implementation protected void play(){plays++;if(onPlay!=null)onPlay.run();}
        @Implementation protected void pause(){pauses++;}
    }
    Editor openFromWidget(Alarm a){
        Intent intent=Shadows.shadowOf(Timetable.editor(c,a.id)).getSavedIntent();
        assertEquals(Editor.class.getName(),intent.getComponent().getClassName());
        return Robolectric.buildActivity(Editor.class,intent).setup().get();
    }
    android.widget.Button editorButton(Page e,String text){
        java.util.ArrayList<android.view.View> matches=new java.util.ArrayList<>();
        e.getWindow().getDecorView().findViewsWithText(matches,text,android.view.View.FIND_VIEWS_WITH_TEXT);
        for(android.view.View view:matches)if(view instanceof android.widget.Button &&
            text.contentEquals(((android.widget.Button)view).getText()))return (android.widget.Button)view;
        throw new AssertionError(text);
    }
    @Test public void widgetOpensDirectWheelsAndSaveReschedulesItsAlarm(){
        Alarm a=pinned();a.days=31;Timetable.store(c,a);
        Editor e=openFromWidget(a);
        assertEquals(e.body.indexOfChild(e.enabled)+1,e.body.indexOfChild(e.vibration));
        assertEquals(7,e.hours.getValue());assertEquals(30,e.minutes.getValue());
        assertEquals(23,e.hours.getMaxValue());assertEquals(59,e.minutes.getMaxValue());
        int inputId=e.getResources().getIdentifier("numberpicker_input","id","android");
        assertEquals("07",((android.widget.EditText)e.hours.findViewById(inputId)).getText().toString());
        assertTrue(e.hours.isShown() && e.minutes.isShown());
        e.hours.setValue(0);e.minutes.setValue(1);
        android.widget.Button save=editorButton(e,"保存");
        for(android.view.ViewParent parent=save.getParent();parent!=null;parent=parent.getParent())
            assertFalse(parent instanceof android.widget.ScrollView);
        save.performClick();Alarm saved=Timetable.load(c,a.id);
        assertEquals("00:01",saved.time());assertEquals(31,saved.days);assertEquals(a.choice.listId,saved.choice.listId);
        assertEquals(saved.due,c.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
    }
    @Test public void widgetSupportsNumericEntryAndCancelKeepsOldSchedule(){
        Alarm a=pinned();Editor e=openFromWidget(a);
        e.hours.setValue(23);
        int fieldId=e.getResources().getIdentifier("numberpicker_input","id","android");
        android.widget.EditText field=e.minutes.findViewById(fieldId);
        assertNotNull(field);assertTrue(field.requestFocus());
        field.setText("59");editorButton(e,"保存").performClick();
        Alarm saved=Timetable.load(c,a.id);assertEquals("23:59",saved.time());
        Editor again=openFromWidget(saved);again.hours.setValue(9);again.minutes.setValue(0);
        editorButton(again,"キャンセル").performClick();
        assertEquals("23:59",Timetable.load(c,a.id).time());assertEquals(saved.due,Timetable.load(c,a.id).due);
    }
    @Test public void wheelEditsSurviveActivityRecreationBeforeSave(){
        Alarm a=pinned();Intent intent=Shadows.shadowOf(Timetable.editor(c,a.id)).getSavedIntent();
        var screen=Robolectric.buildActivity(Editor.class,intent).setup();
        screen.get().hours.setValue(11);screen.get().minutes.setValue(1);
        screen.recreate();
        assertEquals(11,screen.get().hours.getValue());assertEquals(1,screen.get().minutes.getValue());
        editorButton(screen.get(),"保存").performClick();
        assertEquals("11:01",Timetable.load(c,a.id).time());
    }
    @Test public void vibrationDraftIsPerAlarmAndLegacyAlarmsDefaultOn() throws Exception {
        Alarm a=alarm("");Alarm other=alarm("");
        org.json.JSONObject old=new org.json.JSONObject(a.encode());
        old.remove("vibrate");
        Timetable.prefs(c).edit().putString("alarm."+a.id,old.toString()).commit();
        var intent=Shadows.shadowOf(Timetable.editor(c,a.id)).getSavedIntent();
        var editor=Robolectric.buildActivity(Editor.class,intent).setup();
        assertTrue(editor.get().vibration.isChecked());
        editor.get().vibration.performClick();
        editor.recreate();
        assertFalse(editor.get().vibration.isChecked());
        assertTrue(Timetable.load(c,a.id).vibrate);
        editorButton(editor.get(),"保存").performClick();
        assertFalse(Timetable.load(c,a.id).vibrate);
        Editor reopened=openFromWidget(a);
        assertFalse(reopened.vibration.isChecked());
        reopened.vibration.performClick();editorButton(reopened,"キャンセル").performClick();
        assertFalse(Timetable.load(c,a.id).vibrate);
        assertTrue(Timetable.load(c,other.id).vibrate);
        assertTrue(Countdown.read(c).vibrate);
    }

    @Test public void silentAlarmStillSoundsAndHandsVibrationToNextAlarm() {
        Alarm silent=alarm("");silent.vibrate=false;Timetable.store(c,silent);
        Alarm normal=alarm("");
        var motor=Shadows.shadowOf(c.getSystemService(VibratorManager.class).getDefaultVibrator());
        screenOff();start(silent);
        assertFalse(motor.isVibrating());assertTrue(s.sound.tone.isPlaying());
        assertNotNull(s.notification(true).fullScreenIntent);
        start(normal);assertFalse(motor.isVibrating());
        s.finishAlarm(true);
        assertFalse(Timetable.load(c,silent.id).vibrate);assertEquals(1,Timetable.load(c,silent.id).snoozeNumber);
        assertEquals(normal.id,s.current.id);assertTrue(motor.isVibrating());
        s.finishAlarm(false);assertFalse(motor.isVibrating());
    }

    @Test public void timerSwitchSharesSettingsAndRetainsTheTypedDuration() {
        var list=Robolectric.buildActivity(MainActivity.class).setup();
        list.get().countdown.seconds.setValue(52);
        android.widget.Switch toggle=(android.widget.Switch)editorButton(list.get(),"バイブレーション");
        assertTrue(toggle.isChecked());toggle.performClick();advance(50);
        assertEquals(52,list.get().countdown.seconds.getValue());assertFalse(Countdown.read(c).vibrate);
        editorButton(list.get(),"開始").performClick();
        long deadline=Countdown.read(c).deadline;
        list.pause().stop();
        var settings=Robolectric.buildActivity(TimerSettingsActivity.class,TimerSettingsActivity.open(c)).setup();
        toggle=(android.widget.Switch)editorButton(settings.get(),"バイブレーション");
        assertFalse(toggle.isChecked());toggle.performClick();advance(100);
        settings.recreate();
        assertTrue(((android.widget.Switch)editorButton(settings.get(),"バイブレーション")).isChecked());
        assertEquals(deadline,Countdown.read(c).deadline);
        settings.pause().stop().destroy();
        list.restart().start().resume();
        assertTrue(((android.widget.Switch)editorButton(list.get(),"バイブレーション")).isChecked());
        list.pause().stop().destroy();
    }

    @Test public void quietTimerKeepsPopupStopAndToneWithAnExistingVibratingChannel() {
        screenOff();Alarm normal=alarm("");
        Alarm previous=new Alarm(Countdown.ID);previous.ringing=now;
        TimerNotifications.finished(c,previous);
        Countdown t=Countdown.read(c);t.start(c,1000);
        Countdown.setVibration(c,false);
        t.pause(c);assertFalse(Countdown.read(c).vibrate);
        t.start(c,0);advance(1000);
        s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(t.alarmIntent(c),0,1);advance(80);
        var motor=Shadows.shadowOf(c.getSystemService(VibratorManager.class).getDefaultVibrator());
        assertFalse(motor.isVibrating());assertTrue(s.sound.tone.isPlaying());
        Notification n=timerNotice(TimerNotifications.FINISHED_ID);
        var manager=c.getSystemService(NotificationManager.class);
        NotificationChannel quiet=manager.getNotificationChannel(n.getChannelId());
        assertFalse(quiet.shouldVibrate());assertEquals(NotificationManager.IMPORTANCE_HIGH,quiet.getImportance());
        assertTrue(manager.getNotificationChannel(TimerNotifications.FINISHED_CHANNEL).shouldVibrate());
        assertNotNull(n.fullScreenIntent);assertEquals("停止",n.actions[0].title);
        Countdown.setVibration(c,true);advance(20);assertTrue(motor.isVibrating());
        Countdown.setVibration(c,false);advance(20);assertFalse(motor.isVibrating());
        s.onStartCommand(Shadows.shadowOf(n.contentIntent).getSavedIntent(),0,2);
        assertEquals(Countdown.IDLE,Countdown.read(c).phase);assertFalse(Countdown.read(c).vibrate);
        assertTrue(Timetable.load(c,normal.id).vibrate);
    }

    @Test public void upgradeDropsOldWakeReportAndKeepsWakeAssistancePreference() {
        Timetable.prefs(c).edit().putString("lastScreenWake","old").putBoolean(RingService.WAKE_PANEL,true).commit();
        new Reconcile().onReceive(c,new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
        assertFalse(Timetable.prefs(c).contains("lastScreenWake"));
        assertTrue(Timetable.prefs(c).getBoolean(RingService.WAKE_PANEL,false));
    }

    void screenOff(){
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(false);
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsDeviceIdleMode(true);
        Shadows.shadowOf(c.getSystemService(KeyguardManager.class)).setKeyguardLocked(true);
    }

    @Test public void screenOffPlayingMetadataWithoutMediaOutputActuallyRingsLocally(){
        screenOff();
        AudioManager audio=c.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_ALARM,2,0);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,4,0);
        MediaController player=apple(PlaybackState.STATE_PAUSED);start(pinned());
        meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);
        Shadows.shadowOf(audio).setIsMusicActive(false);
        advance(10500);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);
        assertNotNull(s.sound.tone);assertTrue(s.sound.tone.isPlaying());
        assertEquals(AudioAttributes.USAGE_ALARM,Shadows.shadowOf(s.sound.tone).getAudioAttributes().getUsage());
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_ALARM),audio.getStreamVolume(AudioManager.STREAM_ALARM));
        s.finishAlarm(false);assertEquals(2,audio.getStreamVolume(AudioManager.STREAM_ALARM));
        assertEquals(4,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }

    @Test public void screenOffSilentSessionRecoversTheSelectedSongWithoutOpeningApple(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        var audio=Shadows.shadowOf(c.getSystemService(AudioManager.class));
        start(pinned());meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);
        audio.setIsMusicActive(false);
        MockTransport.onMediaId=()->{
            if("track1".equals(MockTransport.lastId)){
                assertEquals(0,MockTransport.volumeAtDispatch);audio.setIsMusicActive(true);
            }
        };
        advance(11000);
        assertTrue(c.getSystemService(AudioManager.class).isMusicActive());
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);assertNull(s.sound.tone);
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());
    }

    @Test public void widgetUsesItsOwnNextOccurrenceIncludingSnoozeAndHidesOffOrMissing(){
        AppWidgetManager manager=AppWidgetManager.getInstance(c);
        var host=Shadows.shadowOf(manager);
        int w=host.createWidget(AlarmWidget.class,R.layout.widget_empty);
        Alarm a=alarm("");a.due=now+86400000+120000;Timetable.install(c,a);
        Alarm other=alarm("");other.due=now+60000;Timetable.install(c,other);
        Timetable.prefs(c).edit().putString(AlarmWidget.key(w),a.id).commit();
        AlarmWidget.update(c,manager,w);
        android.widget.Chronometer counter=host.getViewFor(w).findViewById(R.id.hiro_alarm_remaining);
        assertNotNull(counter);assertEquals(android.view.View.VISIBLE,counter.getVisibility());
        assertEquals("あと 24時間2分",counter.getText().toString());
        a.enabled=false;Timetable.save(c,a);
        counter=host.getViewFor(w).findViewById(R.id.hiro_alarm_remaining);
        assertEquals(android.view.View.GONE,counter.getVisibility());
        a.enabled=true;a.due=System.currentTimeMillis();Timetable.install(c,a);
        assertTrue(Timetable.fire(c,a.id,a.due,System.currentTimeMillis()));
        counter=host.getViewFor(w).findViewById(R.id.hiro_alarm_remaining);
        assertEquals(android.view.View.GONE,counter.getVisibility());
        assertTrue(Timetable.finish(c,a.id,a.due,true,System.currentTimeMillis()));
        counter=host.getViewFor(w).findViewById(R.id.hiro_alarm_remaining);
        assertEquals(android.view.View.VISIBLE,counter.getVisibility());
        assertEquals("あと 5分",counter.getText().toString());
        Timetable.delete(c,Timetable.load(c,a.id));assertNull(host.getViewFor(w).findViewById(R.id.hiro_alarm_remaining));
    }
    @Test public void widgetIconsFollowEachSavedAlarmEvenWhenItsAlarmIsOff(){
        AppWidgetManager manager=AppWidgetManager.getInstance(c);
        var host=Shadows.shadowOf(manager);
        int[] widgets=host.createWidgets(AlarmWidget.class,R.layout.widget_empty,2);
        Alarm first=alarm(""), second=alarm("");
        Timetable.prefs(c).edit().putString(AlarmWidget.key(widgets[0]),first.id)
            .putString(AlarmWidget.key(widgets[1]),second.id).commit();
        Editor e=openFromWidget(first);
        e.vibration.performClick();editorButton(e,"保存").performClick();
        assertWidgetIcon(host.getViewFor(widgets[0]),R.drawable.widget_vibration_off);
        assertWidgetIcon(host.getViewFor(widgets[1]),R.drawable.widget_vibration_on);
        // The widget switch controls the alarm. Its vibration preference is independent.
        new AlarmWidget().onReceive(c,new Intent(AlarmWidget.TOGGLE).putExtra("id",first.id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,widgets[0]));
        assertFalse(Timetable.load(c,first.id).enabled);
        assertWidgetIcon(host.getViewFor(widgets[0]),R.drawable.widget_vibration_off);
        Editor reopened=openFromWidget(first);reopened.vibration.performClick();
        reopened.enabled.performClick();
        editorButton(reopened,"保存").performClick();
        assertFalse(Timetable.load(c,first.id).enabled);
        assertWidgetIcon(host.getViewFor(widgets[0]),R.drawable.widget_vibration_on);
    }

    private static void assertWidgetIcon(android.view.View widget,int drawable){
        android.widget.ImageView icon=widget.findViewById(R.id.hiro_vibration_icon);
        assertEquals(drawable,Shadows.shadowOf(icon.getDrawable()).getCreatedFromResId());
    }

    @Test public void widgetCountsInWholeMinutesAndStopsOldHostSecondTicks(){
        Activity host=Robolectric.buildActivity(Activity.class).setup().windowFocusChanged(true).get();
        android.widget.FrameLayout parent=new android.widget.FrameLayout(host);host.setContentView(parent);
        android.widget.RemoteViews old=new android.widget.RemoteViews(c.getPackageName(),R.layout.widget_vibration_card);
        old.setChronometerCountDown(R.id.hiro_alarm_remaining,true);
        old.setChronometer(R.id.hiro_alarm_remaining,SystemClock.elapsedRealtime()+125000,"あと %s",true);
        old.setViewVisibility(R.id.hiro_alarm_remaining,android.view.View.VISIBLE);
        android.view.View view=old.apply(c,parent);parent.addView(view);
        parent.dispatchWindowVisibilityChanged(android.view.View.VISIBLE);
        android.widget.Chronometer label=view.findViewById(R.id.hiro_alarm_remaining);
        long now=System.currentTimeMillis();
        AlarmCard.display(c,7,30,true,now+125000,null,null).reapply(c,view);
        assertEquals("あと 3分",label.getText().toString());advance(2200);
        assertEquals("あと 3分",label.getText().toString());
        android.widget.RemoteViews partial=new android.widget.RemoteViews(c.getPackageName(),R.layout.widget_vibration_card);
        AlarmCard.setRemaining(c,partial,2,"07:30");partial.reapply(c,view);
        assertEquals("あと 2分",label.getText().toString());
        assertEquals("07:30、あと 2分、アラームを編集",view.getContentDescription());
        assertEquals(1,AlarmCard.minutesLeft(true,now+1,now));
        assertEquals(1,AlarmCard.minutesLeft(true,now+60000,now));
        assertEquals(2,AlarmCard.minutesLeft(true,now+60001,now));
        for(long expired:new long[]{0,now-1000}){
            AlarmCard.display(c,7,30,true,expired,null,null).reapply(c,view);
            assertEquals(android.view.View.GONE,label.getVisibility());
        }
    }

    @Test public void widgetsShareOneNonWakeupMinuteAlarmSeparateFromTheRingingAlarms(){
        Alarm a=Alarm.fresh(),b=Alarm.fresh();a.due=now+155000;b.due=now+195000;
        Timetable.install(c,a);Timetable.install(c,b);
        AppWidgetManager manager=AppWidgetManager.getInstance(c);
        int[] ids=Shadows.shadowOf(manager).createWidgets(AlarmWidget.class,R.layout.widget_empty,2);
        Timetable.prefs(c).edit().putString(AlarmWidget.key(ids[0]),a.id).putString(AlarmWidget.key(ids[1]),b.id).commit();
        AlarmWidget.refresh(c);
        var alarms=Shadows.shadowOf(c.getSystemService(AlarmManager.class));
        var ticks=alarms.getScheduledAlarms().stream().filter(op->op.getType()==AlarmManager.RTC).collect(java.util.stream.Collectors.toList());
        assertEquals(1,ticks.size());assertEquals(now+15000,ticks.get(0).getTriggerAtMs());
        assertFalse(ticks.get(0).isAllowWhileIdle());assertEquals(3,alarms.getScheduledAlarms().size());
        b.enabled=false;Timetable.save(c,b);
        var tick=alarms.getScheduledAlarms().stream().filter(op->op.getType()==AlarmManager.RTC).findFirst().get();
        assertEquals(now+35000,tick.getTriggerAtMs());
        new AlarmWidget().onDeleted(c,new int[]{ids[0]});
        assertFalse(alarms.getScheduledAlarms().stream().anyMatch(op->op.getType()==AlarmManager.RTC));
        assertEquals(a.due,c.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
    }

    @Test public void screenOffHealthySongIsKeptAndLaterLossOfAudioFallsBack(){
        screenOff();var audio=Shadows.shadowOf(c.getSystemService(AudioManager.class));
        MediaController player=apple(PlaybackState.STATE_PAUSED);start(pinned());
        meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);audio.setIsMusicActive(true);
        advance(10000);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        assertEquals("list-exact",MockTransport.lastId);assertNull(s.sound.tone);
        audio.setIsMusicActive(false);advance(5000);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);assertTrue(s.sound.tone.isPlaying());
    }

    @Test public void screenOffSnoozeWhileWaitingCancelsTheLocalBackup(){
        screenOff();apple(PlaybackState.STATE_PAUSED);start(pinned());advance(4000);
        WakeAudio old=s.sound;s.finishAlarm(true);advance(10000);
        assertEquals(WakeAudio.Result.ENDED,old.state);assertNull(old.tone);assertNull(s.current);
    }

    @Test public void launcherHasAlarmNameAndAnAdaptiveBlackBackground(){
        assertEquals("アラーム",c.getApplicationInfo().loadLabel(c.getPackageManager()).toString());
        var icon=(android.graphics.drawable.AdaptiveIconDrawable)c.getDrawable(R.drawable.clock_icon);
        assertEquals(android.graphics.Color.BLACK,((android.graphics.drawable.ColorDrawable)icon.getBackground()).getColor());
        assertNotNull(icon.getForeground());
    }

    @Test public void countdownListSupportsPresetsNumericInputPauseResumeAndReset(){
        var screen=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity list=screen.get();
        for(int value:new int[]{10,15,30}){
            editorButton(list,value+"分").performClick();assertEquals(value,list.countdown.minutes.getValue());
        }
        list.countdown.minutes.setValue(2);
        android.widget.EditText seconds=list.countdown.seconds.findViewById(
            c.getResources().getIdentifier("numberpicker_input","id","android"));
        seconds.requestFocus();seconds.setText("32");
        screen.recreate();list=screen.get();assertEquals(32,list.countdown.seconds.getValue());
        editorButton(list,"開始").performClick();
        Countdown timer=Countdown.read(c);assertEquals(152000,timer.duration);
        advance(1250);editorButton(list,"一時停止").performClick();
        long left=Countdown.read(c).remaining;assertTrue(left>=150000 && left<=150750);
        advance(3000);screen.recreate();list=screen.get();assertEquals(left,Countdown.read(c).left());
        editorButton(list,"再開").performClick();assertEquals(Countdown.RUNNING,Countdown.read(c).phase);
        editorButton(list,"リセット").performClick();
        assertEquals(2,list.countdown.minutes.getValue());assertEquals(32,list.countdown.seconds.getValue());
        assertTrue(Shadows.shadowOf(c.getSystemService(AlarmManager.class)).getScheduledAlarms().isEmpty());
        screen.pause().stop().destroy();
    }

    @Test public void countdownFiresThroughTheSystemAlarmWithTheListClosed(){
        var screen=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity list=screen.get();list.countdown.seconds.setValue(3);editorButton(list,"開始").performClick();
        screen.pause().stop().destroy();
        screenOff();
        var op=Shadows.shadowOf(c.getSystemService(AlarmManager.class)).peekNextScheduledAlarm();
        assertEquals(AlarmManager.RTC_WAKEUP,op.getType());assertEquals(0,op.getWindowLengthMs());
        AlarmManager.AlarmClockInfo scheduled=c.getSystemService(AlarmManager.class).getNextAlarmClock();
        assertNotNull(scheduled);assertEquals(op.getTriggerAtMs(),scheduled.getTriggerTime());
        assertTrue(Math.abs(Countdown.read(c).wallDeadline-op.getTriggerAtMs())<100);
        Intent details=Shadows.shadowOf(scheduled.getShowIntent()).getSavedIntent();
        assertEquals(TimerSettingsActivity.class.getName(),details.getComponent().getClassName());
        Intent fire=Shadows.shadowOf(op.operation).getSavedIntent();assertEquals(RingService.class.getName(),fire.getComponent().getClassName());
        advance(3000);
        s=Robolectric.buildService(RingService.class).create().get();s.onStartCommand(fire,0,1);
        assertEquals(Countdown.ID,s.current.id);assertEquals(WakeAudio.Result.TONE,s.sound.state);assertNotNull(s.sound.tone);
        advance(50);assertTrue(s.sound.tone.isPlaying());
        Notification n=s.notification(true);assertEquals("カウントダウン終了",n.extras.getString(Notification.EXTRA_TITLE));
        assertEquals(1,n.actions.length);assertEquals("停止",n.actions[0].title);
        var ring=openRing();assertEquals("停止",editorButton(ring.get(),"停止").getText().toString());
        WakeAudio audio=s.sound;
        s.onStartCommand(Shadows.shadowOf(n.actions[0].actionIntent).getSavedIntent(),0,2);
        assertEquals(WakeAudio.Result.ENDED,audio.state);assertNull(s.current);
        assertEquals(Countdown.IDLE,Countdown.read(c).phase);
        ring.pause().stop().destroy();
    }

    private Notification timerNotice(int id){
        return Shadows.shadowOf(c.getSystemService(NotificationManager.class)).getNotification(id);
    }
    @Test public void lockedAppleCanFinishBufferingPastEightSeconds(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        start(pinned());setState(player,PlaybackState.STATE_BUFFERING);advance(11500);
        assertEquals(WakeAudio.Result.WAITING,s.sound.state);assertNull(s.sound.tone);
        meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);
        Shadows.shadowOf(c.getSystemService(AudioManager.class)).setIsMusicActive(true);advance(2400);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
    }
    @Test public void activeAppleSessionGetsFirstSelectionEvenWhenABrowseSessionIsAlsoPaused(){
        MediaController active=apple(PlaybackState.STATE_PAUSED);
        MediaController browse=apple(PlaybackState.STATE_PAUSED);
        var manager=Shadows.shadowOf(c.getSystemService(MediaSessionManager.class));
        manager.clearControllers();manager.addController(active);
        fire(pinned());s.sound.sessions.browserPlayer=browse;
        MockTransport.onMediaId=()->{
            if(s.sound.controller==active){meta(active,"track1","朝の曲","A");setState(active,PlaybackState.STATE_PLAYING);}
        };
        advance(3200);assertSame(active,s.sound.owned);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
    }
    @Test public void playerThatNeedsPlayAfterReselectionAtAudibleLevelCanStart(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);meta(player,"track1","朝の曲","A");
        AudioManager audio=c.getSystemService(AudioManager.class);audio.setStreamVolume(AudioManager.STREAM_MUSIC,0,0);
        MockTransport.onPlay=()->{if(audio.getStreamVolume(AudioManager.STREAM_MUSIC)>0)setState(player,PlaybackState.STATE_PLAYING);};
        start(pinned());advance(5800);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
    }
    @Test public void unlockedTimerPopsUpWithDirectStopAndLeavesCurrentScreenInPlace(){
        var screen=Robolectric.buildActivity(MainActivity.class).setup();screen.windowFocusChanged(true);
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        Shadows.shadowOf(c.getSystemService(KeyguardManager.class)).setKeyguardLocked(false);
        Countdown timer=Countdown.read(c);timer.start(c,2000);advance(2000);
        s=Robolectric.buildService(RingService.class).create().get();s.onStartCommand(timer.alarmIntent(c),0,1);
        assertNull(timerNotice(TimerNotifications.OVERLAY_ID));
        Notification done=timerNotice(TimerNotifications.FINISHED_ID);
        assertEquals(TimerNotifications.FINISHED_CHANNEL,done.getChannelId());
        NotificationChannel channel=c.getSystemService(NotificationManager.class).getNotificationChannel(done.getChannelId());
        assertEquals(NotificationManager.IMPORTANCE_HIGH,channel.getImportance());assertTrue(channel.shouldVibrate());
        assertEquals(Notification.CATEGORY_ALARM,done.category);assertNull(done.fullScreenIntent);
        assertNull(Shadows.shadowOf(screen.get()).getNextStartedActivity());
        assertEquals("停止",done.actions[0].title);assertEquals(done.contentIntent,done.actions[0].actionIntent);
        WakeAudio audio=s.sound;
        s.onStartCommand(Shadows.shadowOf(done.actions[0].actionIntent).getSavedIntent(),0,2);
        assertNull(s.current);assertEquals(WakeAudio.Result.ENDED,audio.state);
        assertNull(timerNotice(TimerNotifications.FINISHED_ID));
        screen.pause().stop().destroy();
    }

    @Test public void stoppingPendingTimerFromItsPopupKeepsTheEarlierAlarmRinging(){
        Alarm regular=alarm("");Countdown timer=Countdown.read(c);timer.start(c,2000);
        start(regular);advance(2000);s.onStartCommand(timer.alarmIntent(c),0,2);
        Notification done=timerNotice(TimerNotifications.FINISHED_ID);assertNotNull(done);
        WakeAudio original=s.sound;
        s.onStartCommand(Shadows.shadowOf(done.contentIntent).getSavedIntent(),0,3);
        assertNull(timerNotice(TimerNotifications.FINISHED_ID));assertSame(original,s.sound);
        assertEquals(regular.id,s.current.id);assertEquals(Countdown.IDLE,Countdown.read(c).phase);
        assertNotNull(timerNotice(RingService.NOTICE));
    }

    @Test public void staleTimerDeliveryAndDismissCannotAffectTheNextCountdown(){
        Countdown timer=Countdown.read(c);assertTrue(timer.start(c,3000));long first=timer.generation;
        advance(750);timer.pause(c);long left=timer.remaining;advance(6000);assertEquals(left,timer.left());
        assertFalse(Timetable.fire(c,Countdown.ID,first,System.currentTimeMillis()));
        assertTrue(timer.start(c,0));assertTrue(timer.generation>first);assertEquals(left,timer.left());
        assertFalse(Timetable.fire(c,Countdown.ID,first,System.currentTimeMillis()));
        assertFalse(Timetable.fire(c,Countdown.ID,timer.generation,System.currentTimeMillis()));
        advance((int)left);assertTrue(Timetable.fire(c,Countdown.ID,timer.generation,System.currentTimeMillis()));
        long stamp=Countdown.read(c).ringing;
        assertFalse(Timetable.fire(c,Countdown.ID,timer.generation,System.currentTimeMillis()));
        assertTrue(Timetable.finish(c,Countdown.ID,stamp,false,System.currentTimeMillis()));
        timer=Countdown.read(c);assertTrue(timer.start(c,1000));advance(1000);
        assertTrue(Timetable.fire(c,Countdown.ID,timer.generation,System.currentTimeMillis()));
        assertFalse(Timetable.finish(c,Countdown.ID,stamp,false,System.currentTimeMillis()));
    }

    @Test public void countdownAndRepeatingAlarmThatExpireTogetherBothRing(){
        Alarm regular=alarm("");regular.days=127;Timetable.store(c,regular);
        Countdown timer=Countdown.read(c);timer.start(c,1000);advance(1000);
        fire(regular);
        s.onStartCommand(timer.alarmIntent(c),0,2);
        assertEquals(regular.id,s.current.id);assertEquals(1,Timetable.all(c).size());
        s.finishAlarm(false);assertEquals(Countdown.ID,s.current.id);
        assertTrue(Timetable.load(c,regular.id).due>System.currentTimeMillis());
        s.finishAlarm(false);assertNull(s.current);assertEquals(Countdown.IDLE,Countdown.read(c).phase);
    }

    @Test public void elapsedCountdownRearmsAfterClockChangeUpdateAndReboot(){
        android.provider.Settings.Global.putInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,7);
        Countdown timer=Countdown.read(c);timer.start(c,90000);long deadline=timer.deadline;
        advance(12500);
        for(String action:new String[]{Intent.ACTION_TIME_CHANGED,Intent.ACTION_TIMEZONE_CHANGED,Intent.ACTION_MY_PACKAGE_REPLACED}){
            timer=Countdown.read(c);timer.reconcile(c,action);assertEquals(deadline,timer.deadline);
        }
        android.provider.Settings.Global.putInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,8);
        timer=Countdown.read(c);long expiry=System.currentTimeMillis()+42000;timer.wallDeadline=expiry;
        long beforeReboot=System.currentTimeMillis();
        timer.reconcile(c,Intent.ACTION_LOCKED_BOOT_COMPLETED);
        long afterReboot=System.currentTimeMillis();
        Countdown restored=Countdown.read(c);
        assertTrue(restored.left()>=expiry-afterReboot && restored.left()<=expiry-beforeReboot);
        assertEquals(expiry,restored.wallDeadline);
        restored.reconcile(c,Intent.ACTION_BOOT_COMPLETED);
        assertEquals(timer.deadline,Countdown.read(c).deadline);
        assertEquals(1,Shadows.shadowOf(c.getSystemService(AlarmManager.class)).getScheduledAlarms().size());
    }

    @Test public void timerBoundsZeroAndResetBeforeExpiry(){
        Countdown timer=Countdown.read(c);assertFalse(timer.start(c,0));assertFalse(timer.start(c,Countdown.MAX_DURATION+1000));
        assertTrue(timer.start(c,Countdown.MAX_DURATION));assertEquals("99:59:59",Countdown.format(timer.left()));
        long old=timer.generation;timer.reset(c);assertEquals(Countdown.IDLE,Countdown.read(c).phase);
        assertFalse(Timetable.fire(c,Countdown.ID,old,System.currentTimeMillis()));
        assertEquals("00:00:01",Countdown.format(1));assertEquals("00:00:00",Countdown.format(0));
    }
    @Test public void editorAndListOpen(){
        MainActivity list=Robolectric.buildActivity(MainActivity.class).setup().get();assertNotNull(list.body);
        Editor editor=Robolectric.buildActivity(Editor.class).setup().get();assertNotNull(editor.playlist);
        assertTrue(editor.enabled.isChecked());
    }
    private void allowAlarmScreen(){
        Timetable.prefs(c).edit().putBoolean(RingService.OVER_APPS,true).commit();
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        Shadows.shadowOf(c.getSystemService(KeyguardManager.class)).setKeyguardLocked(false);
    }
    private void appleLauncher(){
        Intent main=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(AppleMusicRequest.PLAYER);
        ResolveInfo info=new ResolveInfo();info.activityInfo=new ActivityInfo();
        info.activityInfo.name="test.AppleHome";info.activityInfo.packageName=AppleMusicRequest.PLAYER;
        info.activityInfo.applicationInfo=new ApplicationInfo();info.activityInfo.applicationInfo.packageName=AppleMusicRequest.PLAYER;
        info.activityInfo.enabled=true;info.activityInfo.exported=true;
        Shadows.shadowOf(c.getPackageManager()).addResolveInfoForIntent(main,info);
        assertNotNull(c.getPackageManager().getLaunchIntentForPackage(AppleMusicRequest.PLAYER));
    }
    @Test public void awakeMusicAlarmUsesPopupAndConnectsWithoutOpeningEitherApp(){
        allowAlarmScreen();MediaController player=apple(PlaybackState.STATE_PAUSED);
        var sessions=Shadows.shadowOf(c.getSystemService(MediaSessionManager.class));sessions.clearControllers();
        start(pinned());advance(3500);
        assertNull(s.notification(true).fullScreenIntent);assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        MockTransport.onMediaId=()->{meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);};
        sessions.addController(player);advance(2800);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);assertNull(s.sound.tone);
        assertFalse(s.sound.searchActivityStarted);assertNull(Shadows.shadowOf(s).getNextStartedActivity());
    }
    @Test public void oldOverlayPreferenceCannotLaunchAnAwakeAlarm(){
        allowAlarmScreen();org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false);
        start(pinned());assertNull(Shadows.shadowOf(s).getNextStartedActivity());s.finishAlarm(false);
        allowAlarmScreen();Timetable.prefs(c).edit().putBoolean(RingService.OVER_APPS,false).commit();
        start(pinned());assertNull(Shadows.shadowOf(s).getNextStartedActivity());
    }
    @Test public void lockScreenStillUsesSystemFullScreenNotification(){
        allowAlarmScreen();screenOff();start(pinned());
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());assertNotNull(s.notification(true).fullScreenIntent);
    }
    @Test public void coldMusicCanUseAnExportedPlaybackServiceWithoutAnyActivity(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        var sessions=Shadows.shadowOf(c.getSystemService(MediaSessionManager.class));sessions.clearControllers();
        ResolveInfo info=new ResolveInfo();info.serviceInfo=new ServiceInfo();
        info.serviceInfo.applicationInfo=new ApplicationInfo();info.serviceInfo.applicationInfo.packageName=AppleMusicRequest.PLAYER;
        info.serviceInfo.name="test.ButtonService";info.serviceInfo.packageName=AppleMusicRequest.PLAYER;
        info.serviceInfo.enabled=true;info.serviceInfo.exported=true;
        org.robolectric.util.ReflectionHelpers.setField(info.serviceInfo,"mForegroundServiceType",ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        Shadows.shadowOf(c.getPackageManager()).addResolveInfoForIntent(new Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(AppleMusicRequest.PLAYER),info);
        start(pinned());advance(4100);
        Intent command=Shadows.shadowOf(s).getNextStartedService();assertNotNull(command);
        assertEquals(Intent.ACTION_MEDIA_BUTTON,command.getAction());assertEquals("test.ButtonService",command.getComponent().getClassName());
        assertEquals(android.view.KeyEvent.KEYCODE_MEDIA_PLAY,command.getParcelableExtra(Intent.EXTRA_KEY_EVENT,android.view.KeyEvent.class).getKeyCode());
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        MockTransport.onMediaId=()->{meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);};
        sessions.addController(player);advance(2800);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
    }
    @Implements(MediaController.class)
    public static class NotificationPlayer extends MockController{
        static String owner;
        @Implementation protected String getPackageName(){return owner;}
    }
    private android.service.notification.StatusBarNotification mediaNotice(String pkg,MediaSession.Token token){
        Notification n=new Notification();n.extras.putParcelable(Notification.EXTRA_MEDIA_SESSION,token);
        return new android.service.notification.StatusBarNotification(pkg,pkg,5,null,500,0,n,android.os.Process.myUserHandle(),null,now);
    }
    @Test @Config(shadows=NotificationPlayer.class)
    public void onlyAppleOwnedMediaNotificationCanSupplyDormantSession(){
        var listener=Robolectric.buildService(PlaybackAccess.class).create().get();listener.onListenerConnected();
        MediaController original=apple(PlaybackState.STATE_PAUSED);
        Shadows.shadowOf(c.getSystemService(MediaSessionManager.class)).clearControllers();
        var notice=mediaNotice(AppleMusicRequest.PLAYER,original.getSessionToken());
        NotificationPlayer.owner="another.player";listener.onNotificationPosted(notice);assertNull(lastPostedApple());
        NotificationPlayer.owner=AppleMusicRequest.PLAYER;
        listener.onNotificationPosted(mediaNotice("another.player",original.getSessionToken()));assertNull(lastPostedApple());
        listener.onNotificationPosted(notice);
        MediaController player=lastPostedApple();assertNotNull(player);
        setState(player,PlaybackState.STATE_PAUSED);
        MockTransport.onMediaId=()->{meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);};
        start(pinned());advance(2600);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        assertSame(player,s.sound.owned);assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        listener.onNotificationRemoved(notice);assertNull(lastPostedApple());
        listener.onNotificationPosted(notice);listener.onListenerDisconnected();assertNull(lastPostedApple());listener.onDestroy();
    }
    @Test public void previousMusicConnectionHistoryIsRemovedAndNoLongerRecorded(){
        apple(PlaybackState.STATE_PAUSED);Shadows.shadowOf(c.getSystemService(MediaSessionManager.class)).clearControllers();
        startFromAod(pinned());advance(13000);assertEquals(WakeAudio.Result.TONE,s.sound.state);
        var ring=openRing();
        assertEquals(android.view.View.VISIBLE,editorButton(ring.get(),"登録曲を再生").getVisibility());
        s.finishAlarm(false);ring.pause().stop().destroy();
        assertFalse(Timetable.prefs(c).contains("lastMusicFailure"));
        var list=Robolectric.buildActivity(MainActivity.class).setup();
        Timetable.prefs(c).edit().putString("lastMusicFailure","旧版の履歴").commit();
        new Reconcile().onReceive(c,new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
        assertFalse(Timetable.prefs(c).contains("lastMusicFailure"));
        var matches=new java.util.ArrayList<android.view.View>();
        list.get().body.findViewsWithText(matches,"前回のApple Music接続結果",android.view.View.FIND_VIEWS_WITH_TEXT);
        assertTrue(matches.isEmpty());
        list.pause().stop().destroy();
    }
    @Test public void screenOffNotificationActionOpensControlsAndRequestsMusicBeforeTimeout(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        var sessions=Shadows.shadowOf(c.getSystemService(MediaSessionManager.class));sessions.clearControllers();
        startFromAod(pinned());WakeAudio waiting=s.sound;assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        Notification n=s.notification(false);Notification.Action play=n.actions[n.actions.length-1];
        assertEquals("登録曲を再生",play.title);
        var page=Robolectric.buildActivity(RingActivity.class,Shadows.shadowOf(play.actionIntent).getSavedIntent()).setup();
        page.windowFocusChanged(true);assertSame(waiting,s.sound);assertTrue(waiting.searchActivityStarted);
        meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);
        sessions.addController(player);advance(2800);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        page.pause().stop().destroy();
    }
    @Implements(NotificationManager.class)
    public static class AlarmNotificationManager extends org.robolectric.shadows.ShadowNotificationManager{
        static boolean fullscreen;
        @Implementation protected boolean canUseFullScreenIntent(){return fullscreen;}
    }
    private void grantAlarmPresentation(){
        allowAlarmScreen();screenOff();
        AlarmNotificationManager.fullscreen=true;
        var manager=Shadows.shadowOf(c.getSystemService(NotificationManager.class));
        manager.setNotificationsEnabled(true);
        c.getSystemService(NotificationManager.class).setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL);
    }
    @Test @Config(shadows=AlarmNotificationManager.class)
    public void sleepingPhoneGetsOneVisibleAlarmIfSystemDidNotWakeIt(){
        grantAlarmPresentation();MediaController player=apple(PlaybackState.STATE_PAUSED);start(pinned());
        WakeAudio sound=s.sound;Intent expected=Shadows.shadowOf(s.notification(true).fullScreenIntent).getSavedIntent();
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        advance(3700);Intent fallback=Shadows.shadowOf(s).getNextStartedActivity();
        assertNotNull(fallback);assertTrue(expected.filterEquals(fallback));assertSame(sound,s.sound);
        meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);
        Shadows.shadowOf(c.getSystemService(AudioManager.class)).setIsMusicActive(true);
        advance(3300);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());
    }
    @Test @Config(shadows=AlarmNotificationManager.class)
    public void noSecondLaunchAfterUserTurnsScreenBackOffOrStopsAlarm(){
        grantAlarmPresentation();start(pinned());
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));advance(100);
        screenOff();c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));advance(8000);
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());assertNull(timerNotice(RingService.RETRIED_NOTICE));
        s.finishAlarm(false);start(pinned());s.finishAlarm(true);advance(8000);
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());
    }
    @Test @Config(shadows=AlarmNotificationManager.class)
    public void blockedFullscreenOrDisabledNotificationCannotLaunchOverLockscreen(){
        grantAlarmPresentation();AlarmNotificationManager.fullscreen=false;
        start(pinned());advance(8000);assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        assertNull(timerNotice(RingService.RETRIED_NOTICE));
        s.finishAlarm(false);AlarmNotificationManager.fullscreen=true;
        Shadows.shadowOf(c.getSystemService(NotificationManager.class)).setNotificationsEnabled(false);
        start(pinned());advance(8000);assertNull(Shadows.shadowOf(s).getNextStartedActivity());
    }
    @Test public void fullscreenTokenIsImmutableAndScopedToOneRingingOccurrence(){
        screenOff();start(pinned());PendingIntent token=s.notification(true).fullScreenIntent;
        assertTrue(token.isImmutable());
        Bundle options=Shadows.shadowOf(token).getOptions();assertNotNull(options);
        assertEquals(Build.VERSION.SDK_INT>=36?3:ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
            ActivityOptions.fromBundle(options).getPendingIntentCreatorBackgroundActivityStartMode());
        var ring=openRing();
        assertTrue(Shadows.shadowOf(ring.get()).getShowWhenLocked());
        assertTrue(Shadows.shadowOf(ring.get()).getTurnScreenOn());
        assertTrue((ring.get().getWindow().getAttributes().flags & android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)!=0);
        // Sample both sides of the display timer while retaining its real Handler callback.
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofSeconds(29));
        advance(5);
        assertNotEquals(0,ring.get().getWindow().getAttributes().flags & android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        advance(1100);
        assertEquals(0,ring.get().getWindow().getAttributes().flags & android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ring.pause().stop().destroy();
    }
    @Test @Config(shadows=AlarmNotificationManager.class)
    public void dozingDisplayUsesOnlyTheSleepingScreenRoute(){
        grantAlarmPresentation();
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        Shadows.shadowOf(c.getSystemService(KeyguardManager.class)).setKeyguardLocked(false);
        android.view.Display display=c.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(android.view.Display.DEFAULT_DISPLAY);
        Shadows.shadowOf(display).setState(android.view.Display.STATE_DOZE);
        start(pinned());assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        advance(4000);assertNotNull(Shadows.shadowOf(s).getNextStartedActivity());
        advance(3000);assertNull(Shadows.shadowOf(s).getNextStartedActivity());
    }
    @Test @Config(shadows=AlarmNotificationManager.class)
    public void silentOrBlockedAlarmChannelLeavesLockScreenPresentationToSystem(){
        grantAlarmPresentation();NotificationManager manager=c.getSystemService(NotificationManager.class);
        manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE);
        start(pinned());advance(4000);
        assertNotNull(s.notification(true).fullScreenIntent);assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        s.finishAlarm(false);manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL);
        manager.createNotificationChannel(new NotificationChannel(RingService.CHANNEL,"アラーム",NotificationManager.IMPORTANCE_LOW));
        start(pinned());advance(4000);assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        s.finishAlarm(false);
        var page=Robolectric.buildActivity(MainActivity.class).setup();
        editorButton(page.get(),"アラームの通知カテゴリ設定").performClick();
        Intent settings=Shadows.shadowOf(page.get()).getNextStartedActivity();
        assertEquals(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS,settings.getAction());
        assertEquals(RingService.CHANNEL,settings.getStringExtra(android.provider.Settings.EXTRA_CHANNEL_ID));
        page.pause().stop().destroy();
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void wakingToHomeDoesNotAcknowledgeAlarmScreen(){
        grantAlarmPresentation();start(pinned());
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        Shadows.shadowOf(c.getSystemService(KeyguardManager.class)).setKeyguardLocked(false);
        c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));
        advance(4000);
        assertNotNull(timerNotice(RingService.RETRIED_NOTICE));
        Intent direct=Shadows.shadowOf(s).getNextStartedActivity();
        assertNotNull(direct);assertEquals(s.current.id,direct.getStringExtra("id"));
        advance(4000);assertNull(Shadows.shadowOf(s).getNextStartedActivity());
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void fullScreenNotificationRetriesWithoutOverlayAndRetainsWorkingControls(){
        grantAlarmPresentation();org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false);
        start(pinned());WakeAudio original=s.sound;
        Notification first=timerNotice(RingService.NOTICE);assertNotNull(first);
        s.refreshNotification();
        assertEquals(0,timerNotice(RingService.NOTICE).flags & Notification.FLAG_ONLY_ALERT_ONCE);
        advance(1900);
        Notification next=timerNotice(RingService.RETRIED_NOTICE);assertNotNull(next);
        assertNull(timerNotice(RingService.NOTICE));
        assertEquals(first.fullScreenIntent,next.fullScreenIntent);
        assertEquals(0,next.flags & Notification.FLAG_ONLY_ALERT_ONCE);
        assertSame(original,s.sound);
        s.refreshNotification();assertNull(timerNotice(RingService.NOTICE));
        assertNotNull(timerNotice(RingService.RETRIED_NOTICE));
        advance(6000);assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        assertTrue((timerNotice(RingService.RETRIED_NOTICE).flags & Notification.FLAG_ONLY_ALERT_ONCE)!=0);
        s.onStartCommand(Shadows.shadowOf(next.actions[1].actionIntent).getSavedIntent(),0,2);
        assertNull(s.current);assertNull(timerNotice(RingService.RETRIED_NOTICE));
        var list=Robolectric.buildActivity(MainActivity.class).setup();
        java.util.ArrayList<android.view.View> matches=new java.util.ArrayList<>();
        list.get().body.findViewsWithText(matches,"前回の画面点灯結果",android.view.View.FIND_VIEWS_WITH_TEXT);
        assertTrue(matches.isEmpty());
        assertFalse(Timetable.prefs(c).contains("lastScreenWake"));
        list.pause().stop().destroy();
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void actualFocusedControlsEndTheWakeCheckAndNextAlarmGetsFreshNotice(){
        grantAlarmPresentation();Alarm first=pinned();start(first);
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        var controls=openRing();advance(8000);
        assertNull(timerNotice(RingService.RETRIED_NOTICE));
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        controls.pause().stop().destroy();s.finishAlarm(false);
        screenOff();Alarm second=alarm("");start(second);advance(2000);
        Notification notice=timerNotice(RingService.RETRIED_NOTICE);assertNotNull(notice);
        assertEquals(second.id,Shadows.shadowOf(notice.fullScreenIntent).getSavedIntent().getStringExtra("id"));
        s.finishAlarm(true);advance(8000);
        assertNull(timerNotice(RingService.RETRIED_NOTICE));assertNull(Shadows.shadowOf(s).getNextStartedActivity());
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void alreadyLitLockScreenUsesOnlyPopupEvenInAlarmsOnlyMode(){
        grantAlarmPresentation();
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        c.getSystemService(NotificationManager.class).setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS);
        start(alarm(""));advance(8100);
        assertNull(timerNotice(RingService.RETRIED_NOTICE));assertNull(s.notification(true).fullScreenIntent);
        assertEquals("停止",s.notification(true).actions[0].title);
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void alreadyUnlockedPhoneSkipsWakeRetries(){
        allowAlarmScreen();
        start(alarm(""));advance(8100);
        assertNull(timerNotice(RingService.RETRIED_NOTICE));
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());
    }

    private android.view.View wakePanel(){
        for(android.view.View view:android.view.inspector.WindowInspector.getGlobalWindowViews()){
            android.view.ViewGroup.LayoutParams layout=view.getLayoutParams();
            if(layout instanceof android.view.WindowManager.LayoutParams &&
                ((android.view.WindowManager.LayoutParams)layout).type==android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
                return view;
        }
        return null;
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void sleepingAlarmAttachesActionableWakeWindowWithoutTakingOverUnlockedApps(){
        grantAlarmPresentation();Timetable.prefs(c).edit().putBoolean(RingService.OVER_APPS,false)
                .putBoolean(RingService.WAKE_PANEL,true).commit();
        Alarm a=pinned();start(a);WakeAudio playing=s.sound;advance(1900);
        android.view.View controls=wakePanel();assertNotNull(controls);assertSame(playing,s.sound);
        var params=(android.view.WindowManager.LayoutParams)controls.getLayoutParams();
        assertTrue((params.flags & android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)!=0);
        assertTrue((params.flags & android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)!=0);
        assertTrue((params.flags & android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)!=0);
        dragStop(controls,0,0,0,false);assertSame(playing,s.sound);
        dragStop(controls,0,0,-76,false);
        assertNull(wakePanel());assertNull(s.current);assertEquals(1,Timetable.load(c,a.id).snoozeNumber);
        advance(8100);assertNull(Shadows.shadowOf(s).getNextStartedActivity());assertNull(wakePanel());
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void focusedAlarmReplacesTemporaryPanelAndManualScreenOffEndsIt(){
        grantAlarmPresentation();start(alarm(""));advance(1900);assertNotNull(wakePanel());
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        var controls=openRing();assertNull(wakePanel());
        controls.pause().stop().destroy();s.finishAlarm(false);
        screenOff();start(alarm(""));advance(1900);assertNotNull(wakePanel());
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));advance(100);
        screenOff();c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));advance(100);
        assertNull(wakePanel());advance(8100);assertNull(Shadows.shadowOf(s).getNextStartedActivity());
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void wakePanelHonorsPermissionsAndDismissesWhenNeitherRouteLightsTheDisplay(){
        grantAlarmPresentation();AlarmNotificationManager.fullscreen=false;
        start(alarm(""));advance(2400);assertNull(wakePanel());s.finishAlarm(false);
        AlarmNotificationManager.fullscreen=true;
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false);
        start(alarm(""));advance(2400);assertNull(wakePanel());s.finishAlarm(false);
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
        start(alarm(""));advance(2400);assertNotNull(wakePanel());
        advance(6500);assertNull(wakePanel());assertNotNull(s.current);
    }

    @Test public void wakePanelPermissionCanBeEnabledSeparateFromForegroundMusic(){
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false);
        var list=Robolectric.buildActivity(MainActivity.class).setup();
        java.util.ArrayList<android.view.View> widgets=new java.util.ArrayList<>();
        list.get().body.findViewsWithText(widgets,"画面オフ時の点灯を補助",android.view.View.FIND_VIEWS_WITH_TEXT);
        android.widget.Switch toggle=(android.widget.Switch)widgets.stream()
                .filter(v->v instanceof android.widget.Switch).findFirst().get();
        toggle.setChecked(true);
        assertEquals(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Shadows.shadowOf(list.get()).getNextStartedActivity().getAction());
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
        assertTrue(RingService.useWakePanel(c));assertFalse(RingService.legacyWakeRetry(c));
        toggle.setChecked(false);assertFalse(RingService.useWakePanel(c));
        list.pause().stop().destroy();
    }

    @Test public void fullscreenIntentSelectsVersionAppropriateCreatorMode(){
        assertEquals(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,RingService.fullScreenStartMode(35));
        assertEquals(3,RingService.fullScreenStartMode(36));assertEquals(3,RingService.fullScreenStartMode(37));
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void screenOffHelperDefaultsToExistingGrantAndNeverOpensOnAnUnlockedHome(){
        grantAlarmPresentation();Timetable.prefs(c).edit().putBoolean(RingService.OVER_APPS,false).commit();
        assertTrue(RingService.useWakePanel(c));start(alarm(""));advance(1900);assertNotNull(wakePanel());
        android.view.View previous=wakePanel();
        java.util.ArrayList<android.view.View> buttons=new java.util.ArrayList<>();
        previous.findViewsWithText(buttons,"停止",android.view.View.FIND_VIEWS_WITH_TEXT);
        assertTrue(buttons.stream().anyMatch(v->v instanceof android.widget.Button && v.performClick()));
        assertNull(wakePanel());assertNull(s.current);
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        Shadows.shadowOf(c.getSystemService(KeyguardManager.class)).setKeyguardLocked(false);
        start(alarm(""));advance(8100);
        assertNull(wakePanel());assertNull(Shadows.shadowOf(s).getNextStartedActivity());
    }

    @Implements(AudioManager.class)
    public static class UnavailableVolumeService extends org.robolectric.shadows.ShadowAudioManager {
        @Implementation public boolean isVolumeFixed(){throw new IllegalStateException("volume route restarting");}
        @Implementation public boolean isMusicActive(){throw new IllegalStateException("playback status unavailable");}
    }
    @Test @Config(shadows=UnavailableVolumeService.class)
    public void volumeServiceFailureDoesNotPreventLocalSoundAndStop(){
        start(pinned());advance(26000);
        assertNotNull(s.current);assertEquals(WakeAudio.Result.TONE,s.sound.state);
        assertNotNull(s.sound.tone);assertTrue(s.sound.tone.isPlaying());
        s.finishAlarm(false);assertNull(s.current);
    }

    @Test public void unavailableDisplayProbeDoesNotLoseTheAlarmDelivery(){
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        Alarm a=alarm("");
        Context withoutDisplay=new ContextWrapper(c){
            @Override public Object getSystemService(String name){
                if(DISPLAY_SERVICE.equals(name))throw new IllegalStateException("display service restarting");
                return super.getSystemService(name);
            }
        };
        assertTrue(Timetable.fire(withoutDisplay,a.id,a.due,now));
        s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(new Intent(Reconcile.RESUME_RINGING),0,1);
        advance(50); // Deliver the asynchronous MediaPlayer preparation callback.
        assertTrue(s.sound.tone.isPlaying());
        assertNotNull(s.notification(false).actions);
    }

    @Test public void previewFallsBackToThePinnedSongWhenMediaAccessDisappears(){
        apple(PlaybackState.STATE_PAUSED); Alarm a=pinned();Editor editor=openFromWidget(a);
        MockSessions.unavailable=true;
        try{
            editorButton(editor,"Apple Musicで試聴").performClick();
            Intent open=Shadows.shadowOf(editor).getNextStartedActivity();
            assertNotNull(open);assertEquals(AppleMusicRequest.PLAYER,open.getPackage());
            assertEquals(AppleMusicRequest.song(a.choice.tracks.get(0)).getStringExtra("query"),open.getStringExtra("query"));
        }finally{MockSessions.unavailable=false;}
    }

    @Test public void coldStartAtTheSpeakerHandoffDoesNotDiscardTheFinishedTimer(){
        long wall=System.currentTimeMillis();
        long queuedAt=wall-Timetable.MAX_RING-2000L;
        Alarm owner=alarm("");start(owner);
        // The process stops just after the first ring's 15-minute window ends.
        // Reconstruct its wall-clock timeline, as on a reboot without an elapsed clock.
        s.current.soundSince=queuedAt-1000;
        s.current.soundDeadline=0;s.current.soundBoot=-1;
        Timetable.store(c,s.current);
        Countdown timer=Countdown.read(c);assertTrue(timer.start(c,1000));
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofSeconds(1));
        assertTrue(timer.fire(c,timer.generation,queuedAt));
        assertEquals(Alarm.WAITING_FOR_SPEAKER,Countdown.read(c).soundSince);
        s.onDestroy();s=null;
        new Reconcile().onReceive(c,new Intent(Intent.ACTION_BOOT_COMPLETED));
        Countdown restored=Countdown.read(c);
        assertEquals("the timer has not yet had its turn on the speaker",Countdown.RINGING,restored.phase);
        s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(new Intent(Reconcile.RESUME_RINGING),0,1);advance(50);
        assertNotNull(s.current);assertEquals(Countdown.ID,s.current.id);assertTrue(s.sound.tone.isPlaying());
        s.finishAlarm(false);assertEquals(Countdown.IDLE,Countdown.read(c).phase);
    }

    @Test public void stickyServiceRestartDoesNotPlayADayOldOrphanedTimer(){
        var storage=c.createDeviceProtectedStorageContext().getSharedPreferences("countdown",0);
        long yesterday=System.currentTimeMillis()-86400000L;
        storage.edit().putInt("phase",Countdown.RINGING).putLong("duration",60000).putLong("ringing",8)
            .putLong("generation",8).putLong("wallDeadline",yesterday).putLong("soundSince",Alarm.WAITING_FOR_SPEAKER)
            .putLong("waitUntil",yesterday+2*Timetable.MAX_RING).putInt("boot",-1).commit();
        s=Robolectric.buildService(RingService.class).create().get();s.onStartCommand(null,0,1);
        assertNull(s.current);assertEquals(Countdown.IDLE,Countdown.read(c).phase);
    }

    @Test public void incomingSnoozeAtColdServiceStartDoesNotExpireBehindAnotherAlarm(){
        Alarm earlier=alarm("");earlier.due-=6000;Timetable.store(c,earlier);
        assertTrue(Timetable.fire(c,earlier.id,earlier.due,now));
        Alarm next=alarm("");next.snoozeNumber=3;Timetable.store(c,next);
        fire(next);assertEquals(earlier.id,s.current.id);
        assertEquals(Alarm.WAITING_FOR_SPEAKER,Timetable.load(c,next.id).soundSince);
        // The first alarm uses the speaker for longer than one snooze's three-minute window.
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(180500));
        s.finishAlarm(false);advance(100);
        assertNotNull("the queued snooze must still get an audible window",s.current);
        assertEquals(next.id,s.current.id);assertEquals(3,s.current.snoozeNumber);assertTrue(s.sound.tone.isPlaying());
        s.finishAlarm(false);assertEquals(4,Timetable.load(c,next.id).snoozeNumber);
    }

    @Test public void expiredQueuedClockCannotBeWrittenBackWhileAnUnrelatedTimerStarts(){
        long yesterday=now-86400000;
        Alarm stale=Alarm.fresh();stale.ringing=yesterday;stale.firedWall=yesterday;
        stale.soundSince=Alarm.WAITING_FOR_SPEAKER;stale.waitUntil=yesterday+1800000;Timetable.store(c,stale);
        // Only another waiter remains, so it cannot validate the abandoned queue as an active speaker.
        var prefs=c.createDeviceProtectedStorageContext().getSharedPreferences("countdown",0);
        prefs.edit().putInt("phase",Countdown.RINGING).putLong("duration",5000).putLong("generation",3)
            .putLong("ringing",3).putLong("wallDeadline",now).putLong("soundSince",Alarm.WAITING_FOR_SPEAKER).commit();
        s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(new Intent(Reconcile.RESUME_RINGING),0,1);advance(100);
        assertEquals(Countdown.ID,s.current.id);
        assertEquals(0,Timetable.load(c,stale.id).ringing);
        s.finishAlarm(false);
        assertNull("a completed old alarm was resurrected",s.current);
    }

    @Test @Config(shadows=RejectingAlarmManager.class)
    public void systemCanRetryAnInterruptedSnoozeWithTheAppClosed(){
        Alarm a=alarm("");start(a);
        c.getSystemService(AlarmManager.class).cancel(Timetable.operation(c,a));
        RejectingAlarmManager.refuse=true;
        try{s.finishAlarm(false);}finally{RejectingAlarmManager.refuse=false;}
        s.onDestroy();s=null;
        var mgr=c.getSystemService(AlarmManager.class);
        var alarms=Shadows.shadowOf(mgr).getScheduledAlarms();
        assertEquals("a retry must survive the app process",1,alarms.size());
        var retry=alarms.get(0);assertTrue(retry.operation.isBroadcast());
        Intent broadcast=Shadows.shadowOf(retry.operation).getSavedIntent();mgr.cancel(retry.operation);
        new Reconcile().onReceive(c,broadcast);
        long expected=Timetable.load(c,a.id).due;
        assertEquals(1,Timetable.load(c,a.id).snoozeNumber);assertEquals(expected,mgr.getNextAlarmClock().getTriggerTime());
        assertEquals(1,Shadows.shadowOf(mgr).getScheduledAlarms().size());
    }

    @Test public void delayedFinalSnoozeCanSoundBeforeAppleConnectionTimesOut(){
        apple(PlaybackState.STATE_PAUSED);
        Alarm alarm=pinned();Timetable.cancel(c,alarm);
        alarm.snoozeNumber=Alarm.SNOOZE_LIMIT;alarm.due=System.currentTimeMillis()-177000;Timetable.install(c,alarm);
        start(alarm);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);
        assertTrue(s.sound.tone.isPlaying());
        advance(4000);assertNull(s.current);assertFalse(Timetable.load(c,alarm.id).enabled);
    }

    @Test public void listSwitchFromBeforeARescheduleCannotDisableTheNewReservation(){
        Alarm before=alarm("");
        var screen=Robolectric.buildActivity(MainActivity.class).setup();
        var views=new java.util.ArrayList<android.view.View>();
        screen.get().body.findViewsWithText(views,before.time()+"のアラーム",android.view.View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        assertEquals(1,views.size());
        Alarm edited=Timetable.load(c,before.id);edited.hour=(edited.hour+1)%24;
        assertTrue(Timetable.save(c,edited));views.get(0).performClick();
        Alarm current=Timetable.load(c,before.id);assertTrue(current.enabled);
        assertEquals(edited.due,current.due);
        assertEquals(edited.due,c.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
        screen.pause().stop().destroy();
    }

    @Test public void aTimerThatStartsTheServiceCannotJumpAheadOfARestorableWaiter(){
        Alarm first=Alarm.fresh();
        first.ringing=now-5000;first.firedWall=first.ringing;first.soundSince=Alarm.WAITING_FOR_SPEAKER;
        first.waitUntil=now+10000;first.soundBoot=-1;Timetable.store(c,first);
        Countdown timer=Countdown.read(c);assertTrue(timer.start(c,1000));advance(1000);
        s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(timer.alarmIntent(c),0,1);advance(50);
        assertEquals(first.id,s.current.id);assertTrue(s.sound.tone.isPlaying());
        assertEquals(Alarm.WAITING_FOR_SPEAKER,Countdown.read(c).soundSince);
        s.finishAlarm(false);advance(50);
        assertEquals(Countdown.ID,s.current.id);assertTrue(s.sound.tone.isPlaying());
        s.finishAlarm(false);assertEquals(Countdown.IDLE,Countdown.read(c).phase);
    }

    @Test public void anUnrelatedNewRingCannotReviveAnExpiredWaitingTimer(){
        Alarm owner=alarm("");start(owner);
        var prefs=c.createDeviceProtectedStorageContext().getSharedPreferences("countdown",0);
        prefs.edit().putInt("phase",Countdown.RINGING).putLong("duration",5000).putLong("generation",7)
            .putLong("ringing",7).putLong("wallDeadline",now-86400000).putLong("soundSince",Alarm.WAITING_FOR_SPEAKER)
            .putLong("waitUntil",now-86000000).putInt("boot",-1).commit();
        Alarm stale=Countdown.read(c).ringingAlarm();
        assertFalse(Timetable.canResumeSound(c,stale,now));
        s.onDestroy();s=null;
        s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(new Intent(Reconcile.RESUME_RINGING),0,1);advance(50);
        assertEquals(owner.id,s.current.id);assertEquals(Countdown.IDLE,Countdown.read(c).phase);
        s.finishAlarm(false);assertNull(s.current);
    }

    @Test public void resumedAlarmUsesRemainingTimeForMusicAndStillAllowsHealthyPlayback(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        MockTransport.onMediaId=()->{meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);};
        Alarm a=pinned();Timetable.cancel(c,a);a.snoozeNumber=4;
        a.ringing=now-169000;a.firedWall=a.ringing;a.due=0;a.soundSince=a.ringing;
        Timetable.store(c,a);
        s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(new Intent(Reconcile.RESUME_RINGING),0,1);advance(7000);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);assertSame(player,s.sound.owned);
        s.finishAlarm(false);advance(100);assertNull(s.current);
    }

    @Test public void unansweredMusicOnRecoveryFallsBackWhileThereIsStillTimeForTheTone(){
        apple(PlaybackState.STATE_PAUSED);
        Alarm a=pinned();Timetable.cancel(c,a);a.snoozeNumber=4;
        a.ringing=now-169000;a.firedWall=a.ringing;a.due=0;a.soundSince=a.ringing;
        Timetable.store(c,a);
        s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(new Intent(Reconcile.RESUME_RINGING),0,1);advance(7000);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);assertTrue(s.sound.tone.isPlaying());
        s.finishAlarm(false);
    }

    @Test public void delayedFirstClockHasTimeToRingAndKeepsItsDeadlineAfterRestart(){
        long arrived=System.currentTimeMillis();
        Alarm a=alarm("");Timetable.cancel(c,a);a.due=arrived-Timetable.MAX_RING+1000;
        Timetable.store(c,a);start(a);advance(2200);
        assertNotNull("late first delivery timed out before it could wake anyone",s.current);
        assertEquals(a.due,s.current.firedAt());
        assertTrue(s.sound.tone.isPlaying());
        long end=s.current.soundDeadline;
        assertTrue(end-SystemClock.elapsedRealtime()>Timetable.MAX_RING-5000);
        s.onDestroy();s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(new Intent(Reconcile.RESUME_RINGING),0,2);advance(200);
        assertEquals(end,s.current.soundDeadline);assertTrue(s.sound.tone.isPlaying());
        s.finishAlarm(false);assertEquals(1,Timetable.load(c,a.id).snoozeNumber);
    }

    @Test public void delayedCountdownHasTimeToRingAndKeepsItsOriginalExpiry(){
        Countdown timer=Countdown.read(c);assertTrue(timer.start(c,1000));
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(Timetable.MAX_RING));
        long scheduled=System.currentTimeMillis()-(SystemClock.elapsedRealtime()-timer.deadline);
        s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(timer.alarmIntent(c),0,1);advance(2300);
        assertNotNull("countdown fell silent almost immediately on its first delivery",s.current);
        assertTrue(Math.abs(scheduled-s.current.firedAt())<=5);assertTrue(s.sound.tone.isPlaying());
        s.finishAlarm(false);assertEquals(Countdown.IDLE,Countdown.read(c).phase);
        s.onStartCommand(timer.alarmIntent(c),0,2);assertNull(s.current);
    }

    @Implements(AudioManager.class)
    public static class RecoveringAlarmVolume extends org.robolectric.shadows.ShadowAudioManager {
        static boolean temporarilyUnavailable;
        @Implementation public boolean isVolumeFixed(){
            if(temporarilyUnavailable)throw new IllegalStateException("route changing");
            return false;
        }
    }

    @Test @Config(shadows=RecoveringAlarmVolume.class)
    public void silentAlarmStreamRecoversAfterTemporaryVolumeFailure(){
        AudioManager audio=c.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_ALARM,0,0);
        RecoveringAlarmVolume.temporarilyUnavailable=true;
        try{start(alarm(""));}finally{RecoveringAlarmVolume.temporarilyUnavailable=false;}
        assertTrue(s.sound.tone.isPlaying());assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_ALARM));
        advance(3400);
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_ALARM),audio.getStreamVolume(AudioManager.STREAM_ALARM));
        assertFalse(audio.isStreamMute(AudioManager.STREAM_ALARM));assertTrue(s.sound.tone.isPlaying());
        s.finishAlarm(false);advance(3200);assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_ALARM));
    }

    @Test public void interruptionNearEndOfSnoozeFallsBackBeforeTheRingExpires(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        MockTransport.onMediaId=()->{meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);};
        Alarm a=pinned();Timetable.cancel(c,a);a.snoozeNumber=4;a.ringing=now-168000;
        a.firedWall=a.ringing;a.due=0;a.soundSince=a.ringing;Timetable.store(c,a);
        s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(new Intent(Reconcile.RESUME_RINGING),0,1);advance(6500);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        setState(player,PlaybackState.STATE_BUFFERING);advance(2200);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);assertTrue(s.sound.tone.isPlaying());
        advance(4000);assertNull(s.current);assertEquals(5,Timetable.load(c,a.id).snoozeNumber);
    }

    @Test public void selectingAgainAfterAppleSwitchedSongsStillLeavesTimeForLocalTone(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        MockTransport.onMediaId=()->{meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);};
        Alarm a=pinned();Timetable.cancel(c,a);a.snoozeNumber=4;a.ringing=now-164000;
        a.firedWall=a.ringing;a.due=0;a.soundSince=a.ringing;Timetable.store(c,a);
        s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(new Intent(Reconcile.RESUME_RINGING),0,1);advance(5200);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        MockTransport.onMediaId=null;meta(player,"another","別の曲","B");
        advance(3000);assertEquals(WakeAudio.Result.WAITING,s.sound.state);
        advance(4000);assertEquals(WakeAudio.Result.TONE,s.sound.state);assertTrue(s.sound.tone.isPlaying());
        s.finishAlarm(false);assertEquals(5,Timetable.load(c,a.id).snoozeNumber);
    }

    @Implements(AlarmManager.class)
    public static class RefusedWidgetTicks extends org.robolectric.shadows.ShadowAlarmManager {
        static boolean refuseInexact;
        @Implementation @Override protected void setExact(int type,long when,PendingIntent op){
            if(type==AlarmManager.RTC)throw new SecurityException("exact widget updates unavailable");
            super.setExact(type,when,op);
        }
        @Implementation @Override protected void set(int type,long when,PendingIntent op){
            if(type==AlarmManager.RTC && refuseInexact)throw new IllegalStateException("alarm service unavailable");
            super.set(type,when,op);
        }
    }

    @Test @Config(shadows=RefusedWidgetTicks.class)
    public void deniedWidgetRefreshCannotInterruptTheAlarmReservation(){
        Alarm alarm=Alarm.fresh();alarm.due=now+125000;Timetable.install(c,alarm);
        AppWidgetManager manager=AppWidgetManager.getInstance(c);
        int id=Shadows.shadowOf(manager).createWidgets(AlarmWidget.class,R.layout.widget_empty,1)[0];
        Timetable.prefs(c).edit().putString(AlarmWidget.key(id),alarm.id).commit();
        Intent tick=new Intent(c,AlarmWidget.class).setAction(AlarmWidget.MINUTE);
        AlarmManager bookings=c.getSystemService(AlarmManager.class);
        new AlarmWidget().onReceive(c,tick);
        var tasks=Shadows.shadowOf(bookings).getScheduledAlarms();
        var next=tasks.stream().filter(t->t.getType()==AlarmManager.RTC).findFirst().get();
        assertEquals(now+5000,next.getTriggerAtMs());assertFalse(next.isAllowWhileIdle());
        bookings.cancel(next.operation);
        RefusedWidgetTicks.refuseInexact=true;
        try{new AlarmWidget().onReceive(c,tick);}finally{RefusedWidgetTicks.refuseInexact=false;}
        assertEquals(alarm.due,bookings.getNextAlarmClock().getTriggerTime());
        new AlarmWidget().onReceive(c,tick);
        assertEquals(2,Shadows.shadowOf(bookings).getScheduledAlarms().size());
    }

    @Test public void restoredTimerEditorCannotApplyAnOldDraftToAReplacementRun(){
        checkRestoredTimerDraft(true);
    }

    @Test public void restoredTimerEditorKeepsTheDraftForTheSameRun(){
        checkRestoredTimerDraft(false);
    }

    private void checkRestoredTimerDraft(boolean replace){
        Countdown timer=Countdown.read(c);assertTrue(timer.start(c,60000));
        var first=Robolectric.buildActivity(TimerSettingsActivity.class).setup();
        editorButton(first.get(),"10分").performClick();
        Bundle state=new Bundle();first.pause().saveInstanceState(state).stop().destroy();
        if(replace)assertTrue(Countdown.read(c).restart(c,23000));
        var restored=Robolectric.buildActivity(TimerSettingsActivity.class).create(state).start().resume().visible();
        editorButton(restored.get(),"この時間で再スタート").performClick();
        assertEquals(replace?23000:600000,Countdown.read(c).duration);
        restored.pause().stop().destroy();
    }

    void selectedSong(MediaController p){
        meta(p,"track1","朝の曲","A");setState(p,PlaybackState.STATE_PLAYING);
    }

    void assertSongAudible(MediaController expected){
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);assertSame(expected,s.sound.owned);
        assertNull(s.sound.tone);
        AudioManager audio=c.getSystemService(AudioManager.class);
        assertTrue(audio.isMusicActive());assertFalse(audio.isStreamMute(AudioManager.STREAM_MUSIC));
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }

    @Test public void stalePlaylistIdCanRecoverThroughItsSavedTrackId(){
        screenOff();MediaController p=apple(PlaybackState.STATE_PAUSED);
        meta(p,"old","一時停止中の別曲","B");
        Shadows.shadowOf(p).setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY_FROM_MEDIA_ID)
            .setState(PlaybackState.STATE_PAUSED,0,0).build());
        MockTransport.onMediaId=()->{if("track1".equals(MockTransport.lastId))selectedSong(p);};
        start(pinned());assertEquals("list-exact",MockTransport.lastId);
        advance(11000);assertSongAudible(p);
        assertEquals(0,MockTransport.volumeAtDispatch);s.finishAlarm(false);
    }

    private void checkSearchAfterAnInterruptedStart(boolean otherAudio){
        MediaController p=apple(PlaybackState.STATE_PAUSED);
        Alarm a=alarm("朝");a.choice=new MusicChoice("朝","",java.util.List.of(myList().tracks.get(0)));Timetable.store(c,a);
        meta(p,"other","古い曲","B");MockTransport.onSearch=()->selectedSong(p);
        start(a);setState(p,PlaybackState.STATE_BUFFERING);advance(1700);
        setState(p,PlaybackState.STATE_PAUSED);
        if(otherAudio)Shadows.shadowOf(c.getSystemService(AudioManager.class)).setIsMusicActive(true);
        advance(7800);assertSongAudible(p);
        assertEquals(1,MockTransport.searches);assertEquals(0,MockTransport.volumeAtDispatch);s.finishAlarm(false);
    }
    @Test public void pausedAfterBufferingRetriesTheSavedSongByTitle(){checkSearchAfterAnInterruptedStart(false);}
    @Test public void unrelatedAudioCannotPreventSelectedSongRetry(){checkSearchAfterAnInterruptedStart(true);}

    @Test public void thirdAppleSessionStillReceivesTheAlarmSelection(){
        var manager=Shadows.shadowOf(c.getSystemService(MediaSessionManager.class));
        apple(PlaybackState.STATE_PAUSED);start(pinned());advance(450);
        manager.clearControllers();apple(PlaybackState.STATE_PAUSED);advance(700);
        manager.clearControllers();MediaController last=apple(PlaybackState.STATE_PAUSED);
        MockTransport.onMediaId=()->selectedSong(last);
        advance(4800);assertSongAudible(last);s.finishAlarm(false);
    }

    @Test public void legacyPlaylistFollowsReplacementAppleSession(){
        var manager=Shadows.shadowOf(c.getSystemService(MediaSessionManager.class));
        apple(PlaybackState.STATE_PAUSED);start(alarm("朝"));advance(400);
        manager.clearControllers();MediaController last=apple(PlaybackState.STATE_PAUSED);
        MockTransport.onSearch=()->{assertEquals("朝",MockTransport.searchExtras.getString(android.provider.MediaStore.EXTRA_MEDIA_PLAYLIST));
            setState(last,PlaybackState.STATE_PLAYING);};
        advance(5200);assertSongAudible(last);s.finishAlarm(false);
    }

    @Test public void replacementSessionAfterMusicStartedCanRestartTheRegisteredSong(){
        MediaController first=apple(PlaybackState.STATE_PAUSED);
        MockTransport.onMediaId=()->selectedSong(first);
        start(pinned());advance(3500);assertSongAudible(first);
        Shadows.shadowOf(c.getSystemService(MediaSessionManager.class)).clearControllers();
        setState(first,PlaybackState.STATE_STOPPED);
        MediaController next=apple(PlaybackState.STATE_PAUSED);meta(next,"old","前の曲","B");
        MockTransport.onMediaId=()->{assertEquals(0,MockTransport.volumeAtDispatch);selectedSong(next);};
        advance(5500);assertSongAudible(next);s.finishAlarm(false);
    }

    @Test public void unresponsiveActivePlayerCanYieldToWorkingBrowserPlayer(){
        MediaController stale=apple(PlaybackState.STATE_PAUSED);
        MediaController browser=apple(PlaybackState.STATE_PAUSED);
        var manager=Shadows.shadowOf(c.getSystemService(MediaSessionManager.class));
        manager.clearControllers();manager.addController(stale);
        fire(pinned());s.sound.sessions.browserPlayer=browser;
        MockTransport.onMediaId=()->{if(s.sound.controller==browser)selectedSong(browser);};
        advance(11500);assertSongAudible(browser);s.finishAlarm(false);
    }

    @Test public void displayTitleAndCanonicalJapaneseMetadataConfirmSavedRecording(){
        screenOff();
        MediaController p=apple(PlaybackState.STATE_PAUSED);
        String title="アンダー・ザ・シー (日本語バージョン)", artist="上條恒彦";
        Alarm a=alarm(title);a.choice=new MusicChoice(title,"",java.util.List.of(new MusicChoice.Track("saved-id",title,artist)));
        Timetable.store(c,a);
        MockTransport.onMediaId=()->{
            Shadows.shadowOf(p).setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_MEDIA_ID,"playback-id")
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE,java.text.Normalizer.normalize(title,java.text.Normalizer.Form.NFD))
                .putString(MediaMetadata.METADATA_KEY_ARTIST,artist).build());
            setState(p,PlaybackState.STATE_PLAYING);
        };
        start(a);advance(4500);assertSongAudible(p);s.finishAlarm(false);
    }

    @Test public void displayTitleCannotOverrideConflictingSongOrArtist(){
        MediaController p=apple(PlaybackState.STATE_PAUSED);MusicChoice songs=myList();
        for(String[] row:new String[][]{{"ライヴ版","A"},{"朝の曲","別の歌手"}}){
            Shadows.shadowOf(p).setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_MEDIA_ID,"track1")
                .putString(MediaMetadata.METADATA_KEY_TITLE,row[0]).putString(MediaMetadata.METADATA_KEY_ARTIST,row[1])
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE,"朝の曲").build());
            assertEquals(MusicChoice.DIFFERENT,songs.index(p));
        }
    }

    private MediaController castPlayer(){
        MediaController player=apple(PlaybackState.STATE_PLAYING);
        Shadows.shadowOf(player).setPlaybackInfo(org.robolectric.shadows.PlaybackInfoBuilder.newBuilder()
            .setVolumeType(MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE)
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()).build());
        return player;
    }

    @Test public void pausedLocalPlayerReceivesAlarmEvenWithAnActiveCastingSession(){
        MediaController cast=castPlayer();meta(cast,"foreign","別の曲","B");
        MediaController local=apple(PlaybackState.STATE_PAUSED);screenOff();
        MockTransport.onMediaId=()->{assertSame(local,s.sound.controller);selectedSong(local);};
        start(pinned());advance(5200);assertSongAudible(local);
        int before=MockTransport.pauses;s.finishAlarm(false);assertEquals(before+1,MockTransport.pauses);
    }

    @Test public void castingWithoutAPhonePlayerKeepsCastUntouchedAndRingsLocally(){
        MediaController cast=castPlayer();meta(cast,"foreign","別の曲","B");
        screenOff();start(pinned());advance(8500);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);assertTrue(s.sound.tone.isPlaying());
        assertNull(MockTransport.lastId);assertEquals(0,MockTransport.searches);assertEquals(0,MockTransport.plays);
        s.finishAlarm(false);advance(500);assertEquals(0,MockTransport.pauses);
    }

    @Test public void secondPlayerCanStartFromZeroEvenAfterTheFirstOneUsedItsAudibleRetry(){
        AudioManager audio=c.getSystemService(AudioManager.class);audio.setStreamVolume(AudioManager.STREAM_MUSIC,0,0);
        MediaController first=apple(PlaybackState.STATE_PAUSED);meta(first,"track1","朝の曲","A");
        start(pinned());advance(3700);assertTrue(s.sound.intro.audibleStart);
        Shadows.shadowOf(c.getSystemService(MediaSessionManager.class)).clearControllers();
        MediaController next=apple(PlaybackState.STATE_PAUSED);meta(next,"track1","朝の曲","A");
        MockTransport.onPlay=()->{if(audio.getStreamVolume(AudioManager.STREAM_MUSIC)>0)selectedSong(next);};
        advance(6500);assertSongAudible(next);s.finishAlarm(false);
        assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }

    @Test public void clockAndSnoozeCanPlayTheSavedRecordingAcross72AppleStartConditions(){
        installedAppleWithoutAnActivity();
        String[] routes={"playlist","search","track"};
        int checked=0;
        for(boolean sleeping:new boolean[]{false,true})for(int occurrence:new int[]{0,4})
            for(int initialVolume:new int[]{0,5})for(int session:new int[]{PlaybackState.STATE_NONE,PlaybackState.STATE_PAUSED,PlaybackState.STATE_PLAYING})
                for(String route:routes){
                    String scenario="screenOff="+sleeping+" snooze="+occurrence+" volume="+initialVolume+" session="+session+" route="+route;
                    try{checkMusicAlarmStart(sleeping,occurrence,initialVolume,session,route);}
                    catch(AssertionError failure){throw new AssertionError(scenario,failure);}
                    checked++;
                }
        assertEquals(72,checked);
    }

    private void checkMusicAlarmStart(boolean sleeping,int occurrence,int initialVolume,int session,String route){
        if(sleeping)screenOff();else{
            Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
            Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsDeviceIdleMode(false);
            Shadows.shadowOf(c.getSystemService(KeyguardManager.class)).setKeyguardLocked(false);
        }
        var manager=Shadows.shadowOf(c.getSystemService(MediaSessionManager.class));manager.clearControllers();
        Shadows.shadowOf(c.getSystemService(NotificationManager.class)).setNotificationListenerAccessGranted(new ComponentName(c,PlaybackAccess.class),true);
        AudioManager audio=c.getSystemService(AudioManager.class);audiblePlayers.clear();Shadows.shadowOf(audio).setIsMusicActive(false);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,initialVolume,0);
        MediaController[] player=new MediaController[1];
        if(session!=PlaybackState.STATE_NONE){
            player[0]=apple(session);meta(player[0],"previous","前の曲","別の歌手");
        }
        Runnable begin=()->{assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
            meta(player[0],"track1","朝の曲","A");seekable(player[0],PlaybackState.STATE_PLAYING,1300);};
        MockTransport.onMediaId=()->{
            if(route.equals("playlist") && "list-exact".equals(MockTransport.lastId) ||
                    route.equals("track") && "track1".equals(MockTransport.lastId))begin.run();
        };
        MockTransport.onSearch=()->{if(route.equals("search")){
            assertEquals("朝の曲",MockTransport.searchExtras.getString(android.provider.MediaStore.EXTRA_MEDIA_TITLE));
            assertEquals("A",MockTransport.searchExtras.getString(android.provider.MediaStore.EXTRA_MEDIA_ARTIST));begin.run();
        }};
        MockTransport.onSeek=()->{assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
            seekable(player[0],PlaybackState.STATE_PLAYING,0);};
        int seeks=MockTransport.seeks;
        Alarm a=Alarm.fresh();a.due=System.currentTimeMillis();java.time.LocalTime local=java.time.LocalTime.now();
        a.hour=local.getHour();a.minute=local.getMinute();a.snoozeNumber=occurrence;a.playlist="朝";a.choice=myList();Timetable.install(c,a);
        start(a);
        if(session==PlaybackState.STATE_NONE){
            advance(1400);player[0]=apple(PlaybackState.STATE_PAUSED);meta(player[0],"previous","前の曲","別の歌手");
        }
        advance(11000);assertSongAudible(player[0]);assertEquals(seeks+1,MockTransport.seeks);
        int pauses=MockTransport.pauses;s.finishAlarm(false);assertNull(s.current);
        assertEquals(pauses+1,MockTransport.pauses);assertEquals(initialVolume,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        Alarm saved=Timetable.load(c,a.id);assertEquals(occurrence+1,saved.snoozeNumber);
        assertTrue(Timetable.delete(c,saved));s.onDestroy();s=null;
    }

    @Test public void temporarilyDeniedSessionAccessCanRecoverDuringTheSameAlarm(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        MockSessions.temporaryDenial=true;
        try{start(pinned());advance(2100);assertNull(s.sound.controller);}
        finally{MockSessions.temporaryDenial=false;}
        MockTransport.onMediaId=()->selectedSong(player);
        advance(5000);assertSongAudible(player);s.finishAlarm(false);
    }

    @Test public void accessGrantedDuringConnectionCanStillStartTheRegisteredSong(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        var notifications=Shadows.shadowOf(c.getSystemService(NotificationManager.class));
        ComponentName listener=new ComponentName(c,PlaybackAccess.class);
        notifications.setNotificationListenerAccessGranted(listener,false);
        start(pinned());advance(2100);assertNull(MockTransport.lastId);assertEquals(0,MockTransport.plays);
        notifications.setNotificationListenerAccessGranted(listener,true);
        MockTransport.onMediaId=()->selectedSong(player);
        advance(5000);assertSongAudible(player);s.finishAlarm(false);
    }

    @Test public void replacementPlayerSeeksToTheBeginningIfFirstPlayerDisappearedDuringRewind(){
        MediaController first=apple(PlaybackState.STATE_PAUSED);
        MockTransport.onMediaId=()->{meta(first,"track1","朝の曲","A");seekable(first,PlaybackState.STATE_PLAYING,44000);};
        start(pinned());advance(1800);assertEquals(1,MockTransport.seeks);
        assertEquals(WakeAudio.Result.WAITING,s.sound.state);
        Shadows.shadowOf(c.getSystemService(MediaSessionManager.class)).clearControllers();
        MediaController next=apple(PlaybackState.STATE_PAUSED);
        MockTransport.onMediaId=()->{meta(next,"track1","朝の曲","A");seekable(next,PlaybackState.STATE_PLAYING,44000);};
        MockTransport.onSeek=()->{assertEquals(0,MockTransport.volumeAtDispatch);seekable(next,PlaybackState.STATE_PLAYING,0);};
        advance(4800);assertSongAudible(next);assertEquals(2,MockTransport.seeks);
        assertEquals(0,next.getPlaybackState().getPosition());s.finishAlarm(false);
    }

    @Implements(android.media.browse.MediaBrowser.class)
    public static class DelayedLibrary {
        static MediaController player;
        android.media.browse.MediaBrowser.ConnectionCallback connection;
        boolean connected;
        @Implementation protected void __constructor__(Context context,ComponentName service,
                android.media.browse.MediaBrowser.ConnectionCallback callback,Bundle hints){connection=callback;}
        @Implementation protected void connect(){new Handler(Looper.getMainLooper()).postDelayed(()->{
            connected=true;connection.onConnected();},2700);}
        @Implementation protected void disconnect(){connected=false;}
        @Implementation protected boolean isConnected(){return connected;}
        @Implementation protected String getRoot(){return "root";}
        @Implementation protected MediaSession.Token getSessionToken(){return player.getSessionToken();}
        @Implementation protected void unsubscribe(String parent){}
        @Implementation protected void subscribe(String parent,android.media.browse.MediaBrowser.SubscriptionCallback callback){
            boolean song=parent.equals("registered");
            String id=parent.equals("root")?"lists":song?"track1":"registered";
            String title=parent.equals("root")?"プレイリスト":song?"朝の曲":"朝";
            MediaDescription d=new MediaDescription.Builder().setMediaId(id).setTitle(title).setSubtitle(song?"A":"").build();
            var item=new android.media.browse.MediaBrowser.MediaItem(d,song?2:1);
            new Handler(Looper.getMainLooper()).postDelayed(()->callback.onChildrenLoaded(parent,java.util.List.of(item)),550);
        }
    }

    private void openDelayedAppleLibrary(){
        DelayedLibrary.player=apple(PlaybackState.STATE_PAUSED);
        ResolveInfo result=new ResolveInfo();result.serviceInfo=new ServiceInfo();
        result.serviceInfo.applicationInfo=new ApplicationInfo();
        result.serviceInfo.applicationInfo.packageName=AppleMusicRequest.PLAYER;
        result.serviceInfo.packageName=AppleMusicRequest.PLAYER;result.serviceInfo.name="MusicLibrary";result.serviceInfo.exported=true;
        Shadows.shadowOf(c.getPackageManager()).addResolveInfoForIntent(
            new Intent(android.service.media.MediaBrowserService.SERVICE_INTERFACE).setPackage(AppleMusicRequest.PLAYER),result);
    }

    @Test @Config(shadows=DelayedLibrary.class)
    public void lateLibraryCanResolveLegacyPlaylistAfterNameSearchWasIgnored(){
        openDelayedAppleLibrary();MediaController player=DelayedLibrary.player;
        MockTransport.onMediaId=()->{assertEquals("track1",MockTransport.lastId);selectedSong(player);};
        start(alarm("朝"));advance(8000);
        assertTrue(MockTransport.searches>0);assertSongAudible(player);s.finishAlarm(false);
    }

    @Test @Config(shadows=DelayedLibrary.class)
    public void stoppingDuringLateLibraryLookupCannotStartAppleAfterDismissal(){
        openDelayedAppleLibrary();start(alarm("朝"));advance(3600);
        int searches=MockTransport.searches;s.finishAlarm(false);advance(4500);
        assertNull(s.current);assertNull(MockTransport.lastId);assertEquals(searches,MockTransport.searches);
    }

    @Test public void selectedSongRingsOnAllTenScheduledSnoozesIncludingUnansweredRings(){
        android.provider.Settings.Global.putInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,3);
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        AudioManager audio=c.getSystemService(AudioManager.class);audio.setStreamVolume(AudioManager.STREAM_MUSIC,2,0);
        Alarm a=pinned();a.days=0;Timetable.store(c,a);
        MockTransport.onMediaId=()->{assertEquals(0,MockTransport.volumeAtDispatch);selectedSong(player);};
        AlarmManager bookings=c.getSystemService(AlarmManager.class);
        s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(consumeAlarmBooking(bookings,a),0,1);
        advance(200);
        for(int n=0;n<=Alarm.SNOOZE_LIMIT;n++){
            advance(4200);
            Alarm stored=Timetable.load(c,a.id);
            assertNotNull("round "+n+" due="+stored.due+" elapsed deadline="+stored.snoozeDeadline+
                " wall="+System.currentTimeMillis()+" elapsed="+SystemClock.elapsedRealtime(),s.current);
            assertEquals(n,s.current.snoozeNumber);assertSongAudible(player);
            int pauses=MockTransport.pauses;long ringStart=s.current.soundDeadline-s.current.ringDuration();
            boolean unanswered=n>0 && n%2==0;
            if(unanswered){
                long left=s.current.soundDeadline-SystemClock.elapsedRealtime();
                org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(left));
            }
            long elapsedBefore=SystemClock.elapsedRealtime();
            long wallBefore=System.currentTimeMillis();
            if(unanswered){
                advance(5);
            }else{
                Intent stop=Shadows.shadowOf(s.action(Timetable.STOP)).getSavedIntent();
                s.onStartCommand(stop,0,1);
            }
            long wallAfter=System.currentTimeMillis();
            long elapsedAfter=SystemClock.elapsedRealtime();
            assertNull(s.current);assertEquals(pauses+1,MockTransport.pauses);
            assertEquals(2,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
            setState(player,PlaybackState.STATE_PAUSED);meta(player,"foreign","前に聴いていた曲","B");
            Alarm next=Timetable.load(c,a.id);
            if(n==Alarm.SNOOZE_LIMIT){
                assertFalse(next.enabled);assertEquals(0,next.due);assertNull(bookings.getNextAlarmClock());break;
            }
            assertEquals(n+1,next.snoozeNumber);
            // Robolectric advances elapsed time independently of the JVM wall clock.
            // Check both the five-minute RTC booking and its saved elapsed deadline.
            long interval=Alarm.SNOOZE_INTERVAL;
            long earliestDue=wallBefore+interval+(unanswered?ringStart-elapsedAfter:0);
            long latestDue=wallAfter+interval+(unanswered?ringStart-elapsedBefore:0);
            assertTrue("RTC booking for snooze "+(n+1),next.due>=earliestDue && next.due<=latestDue);
            assertEquals(next.due,bookings.getNextAlarmClock().getTriggerTime());
            assertTrue("elapsed deadline for snooze "+(n+1),
                next.snoozeDeadline>=elapsedBefore+(next.due-wallAfter) &&
                next.snoozeDeadline<=elapsedAfter+(next.due-wallBefore));
            org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(next.snoozeDeadline-SystemClock.elapsedRealtime()));
            // The test advances elapsed time while the JVM wall clock stays live. Rebase the RTC registration.
            assertTrue(Timetable.reconcileAlarm(c,next,Intent.ACTION_TIME_CHANGED,System.currentTimeMillis()));
            Intent op=consumeAlarmBooking(bookings,Timetable.load(c,a.id));
            if(n==3 || n==7){
                s.onDestroy();s=Robolectric.buildService(RingService.class).create().get();
            }
            s.onStartCommand(op,0,2);
        }
    }


    @Test public void delayedRegisteredSongIsStoppedWhenQueuedTimerNowHasTheSpeaker(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        Alarm alarm=pinned();start(alarm);
        assertTrue(s.sound.requestSent);
        Countdown timer=Countdown.read(c);assertTrue(timer.start(c,1000));advance(1000);
        s.onStartCommand(timer.alarmIntent(c),0,2);
        s.onStartCommand(Shadows.shadowOf(s.action(Timetable.STOP)).getSavedIntent(),0,3);
        assertEquals(Countdown.ID,s.current.id);
        int pauses=MockTransport.pauses;
        selectedSong(player);advance(800);
        assertTrue("late Apple playback must be paused",MockTransport.pauses>pauses);
        assertEquals(Countdown.ID,s.current.id);
        assertTrue(s.sound.tone.isPlaying());
        assertEquals(1,Timetable.load(c,alarm.id).snoozeNumber);
    }

    @Test public void stoppingPendingSelectionLeavesUnrelatedNewApplePlaybackAlone(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        start(pinned());assertTrue(s.sound.requestSent);
        s.finishAlarm(false);
        int pauses=MockTransport.pauses;
        meta(player,"manual","別の曲","B");setState(player,PlaybackState.STATE_PLAYING);
        advance(1000);assertEquals(pauses,MockTransport.pauses);
        selectedSong(player);advance(1000);
        assertTrue("a later response to the original selection still gets cancelled",MockTransport.pauses>pauses);
    }

    @Test public void newerAppleRequestOwnsItsPlaybackAfterAnOlderAlarmStops(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        start(pinned());s.finishAlarm(false);
        int pauses=MockTransport.pauses;
        MockTransport.onMediaId=()->selectedSong(player);
        start(pinned());advance(3500);
        assertSongAudible(player);assertEquals(pauses,MockTransport.pauses);
    }

    private Intent consumeAlarmBooking(AlarmManager manager,Alarm alarm){
        // Manual delivery in Robolectric must also consume Android's one-shot booking.
        for(var booking:Shadows.shadowOf(manager).getScheduledAlarms()){
            Intent intent=Shadows.shadowOf(booking.operation).getSavedIntent();
            if(Timetable.FIRE.equals(intent.getAction()) && alarm.id.equals(intent.getStringExtra("id")) &&
                    alarm.due==intent.getLongExtra("stamp",0)){
                assertEquals(alarm.due,booking.getTriggerAtMs());
                manager.cancel(booking.operation);
                return intent;
            }
        }
        throw new AssertionError("Missing Android alarm booking for "+alarm.id+" at "+alarm.due);
    }

    @Test public void persistentPlaybackErrorStillProducesAudiblePhoneAlarmAndStop(){
        screenOff();MediaController player=apple(PlaybackState.STATE_ERROR);
        meta(player,"foreign","再生できない曲","B");start(pinned());advance(16000);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);assertTrue(s.sound.tone.isPlaying());
        assertTrue(c.getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_ALARM)>0);
        s.finishAlarm(false);advance(400);assertNull(s.current);
    }


    @Test @Config(shadows=AlarmNotificationManager.class)
    public void unlockingBeforeTheFirstWakeRetryKeepsTheUserAtHome(){
        grantAlarmPresentation();start(alarm(""));
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        Shadows.shadowOf(c.getSystemService(KeyguardManager.class)).setKeyguardLocked(false);
        c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));
        c.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));advance(5000);
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        assertNull(timerNotice(RingService.RETRIED_NOTICE));
        assertTrue(s.sound.tone.isPlaying());assertNotNull(timerNotice(RingService.NOTICE));
    }

    @Test public void staleFullScreenDeliveryLeavesCurrentStopControlWorking(){
        screenOff();Alarm old=alarm("");start(old);
        Intent stale=Shadows.shadowOf(s.notification(true).fullScreenIntent).getSavedIntent();
        s.finishAlarm(false);screenOff();Alarm next=alarm("");start(next);var screen=openRing();
        screen.newIntent(stale);
        assertFalse(screen.get().isFinishing());assertTrue(screen.get().shows(next.id,s.current.ringing));
        dragStop(ringFace(screen.get()),0,0,-76,false);
        Intent stop=Shadows.shadowOf(screen.get()).getNextStartedService();
        assertEquals(next.id,stop.getStringExtra("id"));
        s.onStartCommand(stop,0,5);assertNull(s.current);
        screen.pause().stop().destroy();
    }

    @Test public void restoredStopScreenRestartsMissingRingingService(){
        screenOff();Alarm a=alarm("");start(a);
        Intent show=Shadows.shadowOf(s.notification(true).fullScreenIntent).getSavedIntent();
        long occurrence=s.current.ringing;long deadline=s.current.soundDeadline;
        s.onDestroy();s=null;
        var screen=Robolectric.buildActivity(RingActivity.class,show).setup();
        screen.windowFocusChanged(true);
        Intent resume=Shadows.shadowOf(screen.get()).getNextStartedService();assertNotNull(resume);
        s=Robolectric.buildService(RingService.class).create().get();s.onStartCommand(resume,0,1);
        advance(150);assertTrue(s.sound.tone.isPlaying());
        assertTrue(RingService.active(a.id,occurrence));assertEquals(deadline,s.current.soundDeadline);
        screen.pause().stop().destroy();
    }

    @Test public void tappingAppleRetryAfterProcessDeathRestoresPlaybackForThisOccurrence(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        var sessions=Shadows.shadowOf(c.getSystemService(MediaSessionManager.class));sessions.clearControllers();
        startFromAod(pinned());
        Notification notice=s.notification(false);
        Intent retry=Shadows.shadowOf(notice.actions[notice.actions.length-1].actionIntent).getSavedIntent();
        long token=s.current.ringing;String id=s.current.id;
        s.onDestroy();s=null;
        var page=Robolectric.buildActivity(RingActivity.class,retry).setup();page.windowFocusChanged(true);
        s=Robolectric.buildService(RingService.class).create().get();
        Intent serviceAction;boolean retried=false;
        while((serviceAction=Shadows.shadowOf(page.get()).getNextStartedService())!=null){
            retried|=RingService.RETRY_MUSIC.equals(serviceAction.getAction());
            s.onStartCommand(serviceAction,0,1);
        }
        assertTrue(retried);assertTrue(RingService.active(id,token));
        assertTrue(s.sound.searchActivityStarted);
        meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);
        sessions.addController(player);advance(3000);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        page.pause().stop().destroy();
    }

    @Test public void previouslyPlayingForeignPositionCannotOpenTheVolumeGate(){
        MediaController player=apple(PlaybackState.STATE_PLAYING);
        meta(player,"foreign","前の曲","B");
        Shadows.shadowOf(player).setPlaybackState(new PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING,67000,1,SystemClock.elapsedRealtime()).build());
        MockTransport.onMediaId=()->meta(player,"track1","朝の曲","A");
        start(pinned());advance(3800);
        AudioManager audio=c.getSystemService(AudioManager.class);
        assertEquals("metadata changed while the previous recording's audio position remained",0,
            audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        setState(player,PlaybackState.STATE_PLAYING);
        advance(2700);assertSongAudible(player);
    }

    @Test public void stopAfterPhonePlayerSwitchesToCastLeavesRemotePlaybackAlone(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        MockTransport.onMediaId=()->selectedSong(player);
        start(pinned());advance(3500);assertSongAudible(player);
        Shadows.shadowOf(player).setPlaybackInfo(org.robolectric.shadows.PlaybackInfoBuilder.newBuilder()
            .setVolumeType(MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE)
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()).build());
        int pauses=MockTransport.pauses;
        s.finishAlarm(false);
        assertEquals("the previous alarm token now controls the cast device",pauses,MockTransport.pauses);
        assertNull(s.current);
    }

    @Test public void bufferingAppleSessionCanYieldToAWorkingPhonePlayer(){
        verifyStalledAppleSessionHandoff(PlaybackState.STATE_BUFFERING);
    }

    @Test public void previouslyPlayingAppleSessionCanYieldToAWorkingPhonePlayer(){
        verifyStalledAppleSessionHandoff(PlaybackState.STATE_PLAYING);
    }

    private void verifyStalledAppleSessionHandoff(int staleState){
        MediaController primary=apple(staleState);
        meta(primary,"previous","以前の再生","B");
        MediaController alternate=apple(PlaybackState.STATE_PAUSED);
        meta(alternate,"old","停止中の曲","C");
        var manager=Shadows.shadowOf(c.getSystemService(MediaSessionManager.class));
        manager.clearControllers();manager.addController(primary);
        fire(pinned());s.sound.sessions.browserPlayer=alternate;
        MockTransport.onMediaId=()->{
            if(s.sound.controller==alternate)meta(alternate,"track1","朝の曲","A");
        };
        MockTransport.onPlay=()->{
            if(s.sound.controller==alternate)selectedSong(alternate);
        };
        advance(16000);assertSongAudible(alternate);
        s.finishAlarm(false);assertNull(s.current);
    }
    @Test public void coldWakeCannotPauseACastDeviceThatAppearsJustBeforeStop(){
        dormantAppleWithReceiver();
        start(pinned());advance(1800);
        assertEquals(2,appleButtons().size());
        castPlayer();s.finishAlarm(false);
        assertEquals("only the original phone wake should have been sent",2,appleButtons().size());
        assertEquals(0,MockTransport.pauses);
    }

    @Test public void registeringCurrentTrackWaitsForAppleQueueAndMetadataToAgree(){
        MediaController player=apple(PlaybackState.STATE_PLAYING);
        meta(player,"previous","直前の曲","歌手");
        MockController shadow=org.robolectric.shadow.api.Shadow.extract(player);
        shadow.queue=java.util.List.of(queueItem("next","今の曲",3));
        playingQueueItem(player,3);
        Editor editor=Robolectric.buildActivity(Editor.class).setup().get();
        editor.selected(myList());
        editorButton(editor,"再生中の曲を登録").performClick();
        assertEquals("list-exact",editor.choice.listId);
        meta(player,"next","今の曲","歌手");
        editorButton(editor,"再生中の曲を登録").performClick();
        assertEquals("next",editor.choice.tracks.get(0).id);
    }

    @Test public void oldPlaylistNamesAcceptEquivalentJapaneseUnicodeButRejectAmbiguousDuplicates(){
        var decomposed=folder("wanted","カ\u3099ラス");
        assertSame(decomposed,NamedPlaylist.unique(java.util.List.of(decomposed),"ガラス"));
        assertNull(NamedPlaylist.unique(java.util.List.of(decomposed,folder("other","ガラス")),"ガラス"));
    }

    @Implements(android.media.browse.MediaBrowser.class)
    public static class PickerLibrary {
        static int attempts;
        static boolean firstHangs;
        android.media.browse.MediaBrowser.ConnectionCallback callback;
        int attempt;
        boolean connected;
        @Implementation protected void __constructor__(Context context,ComponentName service,
                android.media.browse.MediaBrowser.ConnectionCallback callback,Bundle hints){this.callback=callback;}
        @Implementation protected void connect(){
            attempt=++attempts;
            if(attempt==1 && firstHangs)return;
            new Handler(Looper.getMainLooper()).post(()->{
                if(attempt==1)callback.onConnectionFailed();else{connected=true;callback.onConnected();}
            });
        }
        @Implementation protected void disconnect(){connected=false;}
        @Implementation protected boolean isConnected(){return connected;}
        @Implementation protected String getRoot(){return "root";}
        @Implementation protected void unsubscribe(String id){}
        @Implementation protected void subscribe(String id,android.media.browse.MediaBrowser.SubscriptionCallback cb){
            int playable=android.media.browse.MediaBrowser.MediaItem.FLAG_PLAYABLE;
            MediaDescription desc=new MediaDescription.Builder().setTitle("使いたい曲").setMediaId("track").build();
            cb.onChildrenLoaded(id,java.util.List.of(new android.media.browse.MediaBrowser.MediaItem(desc,playable)));
        }
    }

    private void checkAlternatePickerLibrary(boolean timeout){
        PickerLibrary.attempts=0;PickerLibrary.firstHangs=timeout;
        for(String name:new String[]{"Browse1","Browse2"}){
            ResolveInfo entry=new ResolveInfo();entry.serviceInfo=new ServiceInfo();
            entry.serviceInfo.applicationInfo=new ApplicationInfo();
            entry.serviceInfo.applicationInfo.packageName=AppleMusicRequest.PLAYER;
            entry.serviceInfo.packageName=AppleMusicRequest.PLAYER;entry.serviceInfo.name=name;entry.serviceInfo.exported=true;
            Shadows.shadowOf(c.getPackageManager()).addResolveInfoForIntent(
                new Intent(android.service.media.MediaBrowserService.SERVICE_INTERFACE).setPackage(AppleMusicRequest.PLAYER),entry);
        }
        var screen=Robolectric.buildActivity(Editor.class).setup();Editor editor=screen.get();
        editorButton(editor,"Apple Musicのリストから選ぶ").performClick();
        advance(timeout?7100:300);
        assertEquals(2,PickerLibrary.attempts);
        var list=editor.picker.dialog.getListView();assertNotNull(list);
        assertEquals("使いたい曲",list.getAdapter().getItem(0));
        list.performItemClick(null,0,0);assertEquals("track",editor.choice.tracks.get(0).id);
        screen.pause().stop().destroy();
    }

    @Test @Config(shadows=PickerLibrary.class)
    public void applePickerRecoversWhenFirstListedServiceRejectsConnection(){checkAlternatePickerLibrary(false);}

    @Test @Config(shadows=PickerLibrary.class)
    public void applePickerRecoversWhenFirstListedServiceNeverResponds(){checkAlternatePickerLibrary(true);}
    @Test public void replacingAppleQueueCannotReuseVerifiedPositionForAnUnregisteredRecording(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);start(pinned());
        MockController shadow=org.robolectric.shadow.api.Shadow.extract(player);
        shadow.queue=java.util.List.of(recording("track1","A",1));
        meta(player,"track1","朝の曲","A");playingQueueItem(player,1);advance(2600);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        AudioManager audio=c.getSystemService(AudioManager.class);
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        shadow.queue=java.util.List.of(recording("cover","B",1));
        for(MediaController.Callback callback:shadow.getCallbacks())callback.onQueueChanged(shadow.queue);
        advance(850);
        assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        shadow.queue=java.util.List.of(recording("track1","A",1));
        for(MediaController.Callback callback:shadow.getCallbacks())callback.onQueueChanged(shadow.queue);
        advance(3400);
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        s.finishAlarm(false);assertTrue(shadow.getCallbacks().isEmpty());
    }

    @Implements(android.media.browse.MediaBrowser.class)
    public static class EmptyRootLibrary extends PickerLibrary {
        static boolean unusableItem,allEmpty;
        @Implementation @Override protected void connect(){
            attempt=++attempts;
            new Handler(Looper.getMainLooper()).post(()->{connected=true;callback.onConnected();});
        }
        @Implementation @Override protected void subscribe(String id,android.media.browse.MediaBrowser.SubscriptionCallback cb){
            var items=new java.util.ArrayList<android.media.browse.MediaBrowser.MediaItem>();
            if((attempt==1 || allEmpty) && unusableItem){
                items.add(entry("untitled"," ",2));
            }else if(attempt>1 && !allEmpty && "root".equals(id)){
                items.add(entry("folder","空のフォルダ",1));
                items.add(entry("song","登録する曲",2));
            }
            cb.onChildrenLoaded(id,items);
        }
        private android.media.browse.MediaBrowser.MediaItem entry(String id,String title,int flags){
            return new android.media.browse.MediaBrowser.MediaItem(
                new MediaDescription.Builder().setMediaId(id).setTitle(title).build(),flags);
        }
    }

    @Test @Config(shadows=EmptyRootLibrary.class)
    public void emptyOrUnusableBrowseRootTriesNextSourceButEmptyFolderKeepsBackNavigation(){
        for(String service:new String[]{"LibraryA","LibraryB"}){
            ResolveInfo entry=new ResolveInfo();entry.serviceInfo=new ServiceInfo();
            entry.serviceInfo.applicationInfo=new ApplicationInfo();entry.serviceInfo.applicationInfo.packageName=AppleMusicRequest.PLAYER;
            entry.serviceInfo.packageName=AppleMusicRequest.PLAYER;entry.serviceInfo.name=service;entry.serviceInfo.exported=true;
            Shadows.shadowOf(c.getPackageManager()).addResolveInfoForIntent(
                new Intent(android.service.media.MediaBrowserService.SERVICE_INTERFACE).setPackage(AppleMusicRequest.PLAYER),entry);
        }
        for(boolean unusable:new boolean[]{false,true}){
            PickerLibrary.attempts=0;EmptyRootLibrary.allEmpty=false;EmptyRootLibrary.unusableItem=unusable;
            var screen=Robolectric.buildActivity(Editor.class).setup();Editor editor=screen.get();
            editorButton(editor,"Apple Musicのリストから選ぶ").performClick();advance(300);
            assertEquals(2,PickerLibrary.attempts);
            MusicPicker picker=editor.picker;
            picker.dialog.getListView().performItemClick(null,0,0);
            assertEquals("folder",picker.path.get(0).getMediaId());
            picker.dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
            assertTrue(picker.path.isEmpty());assertEquals(2,PickerLibrary.attempts);
            picker.dialog.getListView().performItemClick(null,1,1);
            assertEquals("song",editor.choice.tracks.get(0).id);
            screen.pause().stop().destroy();
        }
        PickerLibrary.attempts=0;EmptyRootLibrary.allEmpty=true;
        MediaController player=apple(PlaybackState.STATE_PLAYING);
        ((MockController)org.robolectric.shadow.api.Shadow.extract(player)).queue=
                java.util.List.of(queueItem("queued","キューの曲",1));
        var screen=Robolectric.buildActivity(Editor.class).setup();Editor editor=screen.get();
        editorButton(editor,"Apple Musicのリストから選ぶ").performClick();advance(300);
        assertEquals(2,PickerLibrary.attempts);
        editor.picker.dialog.getListView().performItemClick(null,0,0);
        editor.picker.dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertEquals("queued",editor.choice.tracks.get(0).id);
        screen.pause().stop().destroy();
    }


    private MediaController lastPostedApple(){
        java.util.List<MediaController> players=PlaybackAccess.players();
        return players.isEmpty()?null:players.get(players.size()-1);
    }

    @Test @Config(shadows=NotificationPlayer.class)
    public void castNotificationCannotHideLocalPlayerWhenAndroidOmitsActiveSessions(){
        var lifecycle=Robolectric.buildService(PlaybackAccess.class).create();
        var listener=lifecycle.get();listener.onListenerConnected();
        NotificationPlayer.owner=AppleMusicRequest.PLAYER;
        try{
            var first=apple(PlaybackState.STATE_PAUSED);var second=apple(PlaybackState.STATE_PAUSED);
            var manager=Shadows.shadowOf(c.getSystemService(MediaSessionManager.class));
            manager.clearControllers();
            var phoneNotice=mediaNotice(AppleMusicRequest.PLAYER,first.getSessionToken());
            var n=new Notification();n.extras.putParcelable(Notification.EXTRA_MEDIA_SESSION,second.getSessionToken());
            var castNotice=new android.service.notification.StatusBarNotification(AppleMusicRequest.PLAYER,
                AppleMusicRequest.PLAYER,9,"cast",500,0,n,android.os.Process.myUserHandle(),null,now);
            listener.onNotificationPosted(phoneNotice);
            MediaController phone=lastPostedApple();setState(phone,PlaybackState.STATE_PAUSED);
            listener.onNotificationPosted(castNotice);
            MediaController cast=lastPostedApple();assertNotEquals(phone.getSessionToken(),cast.getSessionToken());
            Shadows.shadowOf(cast).setPlaybackInfo(org.robolectric.shadows.PlaybackInfoBuilder.newBuilder()
                .setVolumeType(MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE)
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()).build());
            meta(cast,"elsewhere","外部の曲","B");setState(cast,PlaybackState.STATE_PLAYING);
            screenOff();MockTransport.onMediaId=()->{assertSame(phone,s.sound.controller);selectedSong(phone);};
            start(pinned());advance(6500);assertSongAudible(phone);
            assertSame(phone,s.sound.owned);int pauses=MockTransport.pauses;
            s.finishAlarm(false);assertEquals(pauses+1,MockTransport.pauses);
            listener.onNotificationRemoved(phoneNotice);
            assertSame(cast,lastPostedApple());
        }finally{listener.onListenerDisconnected();lifecycle.destroy();}
    }

    @Test public void registeringTheCurrentPhoneTrackPrefersItOverAnAlsoPlayingCast(){
        MediaController cast=castPlayer();meta(cast,"remote","別室の曲","B");
        MediaController phone=apple(PlaybackState.STATE_PLAYING);meta(phone,"local","端末の曲","A");
        var editor=Robolectric.buildActivity(Editor.class).setup();var screen=editor.get();
        editorButton(screen,"再生中の曲を登録").performClick();assertNotNull(screen.choice);
        assertEquals("local",screen.choice.tracks.get(0).id);
        Shadows.shadowOf(c.getSystemService(MediaSessionManager.class)).clearControllers();
        Shadows.shadowOf(c.getSystemService(MediaSessionManager.class)).addController(cast);
        editorButton(screen,"再生中の曲を登録").performClick();assertEquals("remote",screen.choice.tracks.get(0).id);
        editor.pause().stop().destroy();
    }

    @Implements(android.media.browse.MediaBrowser.class)
    public static class MultipleAlarmLibraries extends DelayedLibrary {
        static int connections;
        static boolean noReply;
        boolean first;
        @Implementation @Override protected void connect(){
            first=++connections==1;
            new Handler(Looper.getMainLooper()).post(()->{connected=true;connection.onConnected();});
        }
        @Implementation @Override protected void subscribe(String parent,android.media.browse.MediaBrowser.SubscriptionCallback cb){
            if(!first){super.subscribe(parent,cb);return;}
            if(!noReply)new Handler(Looper.getMainLooper()).post(()->cb.onChildrenLoaded(parent,java.util.List.of()));
        }
    }
    private void secondLibraryAlarm(boolean noReply){
        MultipleAlarmLibraries.connections=0;MultipleAlarmLibraries.noReply=noReply;openDelayedAppleLibrary();
        ResolveInfo entry=new ResolveInfo();entry.serviceInfo=new ServiceInfo();
        entry.serviceInfo.applicationInfo=new ApplicationInfo();entry.serviceInfo.applicationInfo.packageName=AppleMusicRequest.PLAYER;
        entry.serviceInfo.packageName=AppleMusicRequest.PLAYER;entry.serviceInfo.name="SecondLibrary";entry.serviceInfo.exported=true;
        Shadows.shadowOf(c.getPackageManager()).addResolveInfoForIntent(
            new Intent(android.service.media.MediaBrowserService.SERVICE_INTERFACE).setPackage(AppleMusicRequest.PLAYER),entry);
        var phone=DelayedLibrary.player;MockTransport.onMediaId=()->{assertEquals("track1",MockTransport.lastId);selectedSong(phone);};
        screenOff();start(alarm("朝"));advance(9800);
        assertEquals(2,MultipleAlarmLibraries.connections);assertSongAudible(phone);
        assertEquals("track1",s.sound.choice.tracks.get(0).id);s.finishAlarm(false);
    }
    @Test @Config(shadows=MultipleAlarmLibraries.class)
    public void namedAlarmCanReadSecondLibraryAfterTheFirstReturnsNoPlaylist(){secondLibraryAlarm(false);}
    @Test @Config(shadows=MultipleAlarmLibraries.class)
    public void namedAlarmCanReadSecondLibraryWhileFirstBrowseNeverReturns(){secondLibraryAlarm(true);}

    @Test public void locallyRingingAlarmRecoversWhenTheAlarmStreamFallsToZero(){
        AudioManager audio=c.getSystemService(AudioManager.class);
        int alarm=AudioManager.STREAM_ALARM;
        audio.setStreamVolume(alarm,2,0);
        start(alarm(""));advance(2500);
        assertTrue(s.sound.tone.isPlaying());assertEquals(audio.getStreamMaxVolume(alarm),audio.getStreamVolume(alarm));
        audio.setStreamVolume(alarm,0,0);advance(3500);
        assertEquals(audio.getStreamMaxVolume(alarm),audio.getStreamVolume(alarm));
        assertTrue(s.sound.tone.isPlaying());s.finishAlarm(false);
        assertEquals(2,audio.getStreamVolume(alarm));
    }

    @Test public void fallbackRingtoneRecoversWhenAnOutputRouteMutesTheAlarmStream(){
        AudioManager audio=c.getSystemService(AudioManager.class);
        int alarm=AudioManager.STREAM_ALARM;
        audio.setStreamVolume(alarm,2,0);
        start(pinned());advance(24000);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);assertTrue(s.sound.tone.isPlaying());
        audio.adjustStreamVolume(alarm,AudioManager.ADJUST_MUTE,0);advance(3500);
        assertFalse(audio.isStreamMute(alarm));assertEquals(audio.getStreamMaxVolume(alarm),audio.getStreamVolume(alarm));
        s.finishAlarm(false);assertEquals(2,audio.getStreamVolume(alarm));
    }

    @Implements(AudioManager.class)
    public static class DroppingVolumeWrite extends org.robolectric.shadows.ShadowAudioManager{
        static int streamToDrop=-1,levelToDrop=-1;
        @Implementation public void setStreamVolume(int stream,int level,int flags){
            if(stream==streamToDrop && level==levelToDrop)return;
            super.setStreamVolume(stream,level,flags);
        }
    }

    @Test @Config(shadows=DroppingVolumeWrite.class)
    public void stoppingMusicRetriesAnUnacknowledgedVolumeRestore(){
        AudioManager audio=c.getSystemService(AudioManager.class);
        int music=AudioManager.STREAM_MUSIC;
        audio.setStreamVolume(music,4,0);
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        MockTransport.onMediaId=()->selectedSong(player);
        start(pinned());advance(4000);assertSongAudible(player);
        DroppingVolumeWrite.streamToDrop=music;DroppingVolumeWrite.levelToDrop=4;
        try{s.finishAlarm(false);assertEquals(audio.getStreamMaxVolume(music),audio.getStreamVolume(music));}
        finally{DroppingVolumeWrite.streamToDrop=-1;}
        advance(3200);
        assertEquals("original level after the audio route accepts changes",4,audio.getStreamVolume(music));
    }

    @Test @Config(shadows=DroppingVolumeWrite.class)
    public void volumeRestoreRetryCannotQuietTheNextRingingAlarm(){
        AudioManager audio=c.getSystemService(AudioManager.class);
        int alarm=AudioManager.STREAM_ALARM;audio.setStreamVolume(alarm,2,0);
        start(alarm(""));advance(1500);
        DroppingVolumeWrite.streamToDrop=alarm;DroppingVolumeWrite.levelToDrop=2;
        try{s.finishAlarm(false);}finally{DroppingVolumeWrite.streamToDrop=-1;}
        start(alarm(""));advance(3500);
        assertEquals(audio.getStreamMaxVolume(alarm),audio.getStreamVolume(alarm));
        s.finishAlarm(false);advance(3200);assertEquals(2,audio.getStreamVolume(alarm));
    }

    @Test public void typedPlaylistDraftCannotInheritSongPinnedInAnotherEditorDuringRotation(){
        Alarm original=alarm("元の名前");
        Intent intent=Shadows.shadowOf(Timetable.editor(c,original.id)).getSavedIntent();
        var first=Robolectric.buildActivity(Editor.class,intent).setup();
        first.get().playlist.setText("手入力の夜のリスト");
        Editor second=openFromWidget(original);
        second.selected(myList());editorButton(second,"保存").performClick();
        first.recreate();
        assertEquals("手入力の夜のリスト",first.get().playlist.getText().toString());
        assertNull(first.get().choice);
        editorButton(first.get(),"保存").performClick();
        Alarm saved=Timetable.load(c,original.id);
        assertEquals("手入力の夜のリスト",saved.playlist);assertNull(saved.choice);
        first.pause().stop().destroy();
    }

    @Test public void oldMismatchedPlaylistNameDoesNotSelectTheUnrelatedSavedTrackId(){
        Alarm a=pinned();a.playlist="手入力で指定したリスト";Timetable.store(c,a);
        Alarm restored=Timetable.load(c,a.id);
        assertEquals("手入力で指定したリスト",restored.playlist);
        assertNull(restored.choice);
        apple(PlaybackState.STATE_PAUSED);
        Editor editor=openFromWidget(a);assertNull(editor.choice);
        editorButton(editor,"Apple Musicで試聴").performClick();
        Intent search=Shadows.shadowOf(editor).getNextStartedActivity();
        assertEquals(restored.playlist,search.getStringExtra(android.provider.MediaStore.EXTRA_MEDIA_PLAYLIST));
    }

    @Test public void concurrentEditsToDifferentWeekdaysSurviveSaveAndRotation(){
        for(boolean rotate:new boolean[]{false,true}){
            Alarm initial=Alarm.fresh();initial.days=1|8;initial.enabled=true;assertTrue(Timetable.save(c,initial));
            Intent intent=Shadows.shadowOf(Timetable.editor(c,initial.id)).getSavedIntent();
            var first=Robolectric.buildActivity(Editor.class,intent).setup();
            first.get().checks[0].performClick();first.get().checks[1].performClick();
            Editor second=openFromWidget(initial);
            second.checks[3].performClick();second.checks[5].performClick();
            editorButton(second,"保存").performClick();
            if(rotate){
                first.recreate();
                assertEquals(2|32,first.get().mask());
            }
            editorButton(first.get(),"保存").performClick();
            Alarm merged=Timetable.load(c,initial.id);
            assertEquals("rotate="+rotate,2|32,merged.days);
            assertEquals(merged.next(Instant.now(),ZoneId.systemDefault()),merged.due);
            first.pause().stop().destroy();
            assertTrue(Timetable.delete(c,merged));
        }
    }
    @Test public void previewOfASavedPlaylistPlaysItsRegisteredRecordingEvenAfterTheLiveListChanged(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        Alarm a=pinned();Editor editor=openFromWidget(a);
        MockTransport.onMediaId=()->{
            if("track1".equals(MockTransport.lastId))meta(player,"track1","朝の曲","A");
            else meta(player,"new-apple-song","後から追加された別の曲","B");
            setState(player,PlaybackState.STATE_PLAYING);
        };
        editorButton(editor,"Apple Musicで試聴").performClick();
        assertTrue("preview must play a registered recording",a.choice.index(player)>=0);
        assertEquals("track1",MockTransport.lastId);
    }

    @Test public void numericHourAndMinuteDraftsSurviveFocusedInputAndRotation(){
        Alarm a=pinned();Intent intent=Shadows.shadowOf(Timetable.editor(c,a.id)).getSavedIntent();
        var screen=Robolectric.buildActivity(Editor.class,intent).setup();
        int fieldId=c.getResources().getIdentifier("numberpicker_input","id","android");
        var hour=(android.widget.EditText)screen.get().hours.findViewById(fieldId);
        var minute=(android.widget.EditText)screen.get().minutes.findViewById(fieldId);
        assertTrue(hour.requestFocus());hour.setText("13");
        assertTrue(minute.requestFocus());minute.setText("58");
        screen.recreate();editorButton(screen.get(),"保存").performClick();
        assertEquals("13:58",Timetable.load(c,a.id).time());
        screen.pause().stop().destroy();
    }
    @Test public void staleEditorSaveAfterAnotherScreenDeletesAlarmKeepsItDeleted(){
        Alarm a=alarm("朝");Editor active=openFromWidget(a);active.checks[6].performClick();
        assertTrue(Timetable.delete(c,a));editorButton(active,"保存").performClick();
        assertNull(Timetable.load(c,a.id));assertTrue(active.isFinishing());
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void queuePromotionAfterUnlockKeepsStopInTheNotification(){
        grantAlarmPresentation();Alarm first=alarm("");start(first);
        Alarm second=alarm("");second.due=first.due+1;Timetable.store(c,second);start(second);
        Countdown timer=Countdown.read(c);assertTrue(timer.start(c,1000));advance(1000);
        s.onStartCommand(timer.alarmIntent(c),0,3);
        assertEquals(first.id,s.current.id);assertTrue(Timetable.load(c,second.id).wakeScreen);
        assertEquals(Alarm.WAITING_FOR_SPEAKER,Countdown.read(c).soundSince);
        Intent oldStop=Shadows.shadowOf(s.action(Timetable.STOP)).getSavedIntent();
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        Shadows.shadowOf(c.getSystemService(KeyguardManager.class)).setKeyguardLocked(false);
        c.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));advance(100);
        s.onStartCommand(oldStop,0,4);assertEquals(second.id,s.current.id);
        advance(4100);
        assertNull("queued clock cannot take focus from an unlocked phone",Shadows.shadowOf(s).getNextStartedActivity());
        Notification popup=s.notification(true);assertNull(popup.fullScreenIntent);
        s.onStartCommand(oldStop,0,5);assertEquals(second.id,s.current.id);
        Intent stop=Shadows.shadowOf(popup.actions[0].actionIntent).getSavedIntent();
        assertEquals(Timetable.STOP,stop.getAction());s.onStartCommand(stop,0,6);
        assertEquals(Countdown.ID,s.current.id);advance(150);assertTrue(s.sound.tone.isPlaying());
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void restartedSleepingAlarmDoesNotLaunchOverAnAlreadyUnlockedPhone(){
        grantAlarmPresentation();Alarm a=alarm("");start(a);long token=s.current.ringing;
        s.onDestroy();s=null;
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        Shadows.shadowOf(c.getSystemService(KeyguardManager.class)).setKeyguardLocked(false);
        s=Robolectric.buildService(RingService.class).create().get();s.onStartCommand(null,0,1);
        advance(4300);
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());assertTrue(s.sound.tone.isPlaying());
        assertTrue(RingService.active(a.id,token));assertNull(s.notification(false).fullScreenIntent);
    }

    @Test public void newDeliveryAfterSpeakerDeadlineKeepsTheLateSnoozesRemainingTime(){
        Alarm first=alarm("");start(first);
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(
            s.current.soundDeadline-SystemClock.elapsedRealtime()+10));
        Alarm late=alarm("");late.snoozeNumber=2;
        late.due=System.currentTimeMillis()-Alarm.SNOOZE_RING+2200;Timetable.store(c,late);
        // A service command can arrive before the main loop delivers its pending timeout callback.
        fire(late);
        assertEquals("expired speaker still blocks a new delivery",late.id,s.current.id);
        assertEquals(1,Timetable.load(c,first.id).snoozeNumber);
        assertTrue("an idle speaker must not grant a fresh three-minute window",
            s.current.soundDeadline-SystemClock.elapsedRealtime()<=2205);
        advance(150);assertTrue(s.sound.tone.isPlaying());
        advance(2600);assertNull(s.current);assertEquals(3,Timetable.load(c,late.id).snoozeNumber);
    }

    @Test public void disabledSpeakerDoesNotTurnALateSnoozeIntoAThreeMinuteWaiter(){
        Alarm first=alarm("");start(first);
        Alarm off=Timetable.load(c,first.id);off.enabled=false;assertTrue(Timetable.save(c,off));
        Alarm late=alarm("");late.snoozeNumber=Alarm.SNOOZE_LIMIT;
        late.due=System.currentTimeMillis()-Alarm.SNOOZE_RING+2300;Timetable.store(c,late);
        fire(late);assertEquals(late.id,s.current.id);
        assertTrue(s.current.soundDeadline-SystemClock.elapsedRealtime()<=2305);
        advance(150);assertTrue(s.sound.tone.isPlaying());
        advance(2800);assertNull(s.current);assertFalse(Timetable.load(c,late.id).enabled);
    }

    @Implements(MediaController.TransportControls.class)
    public static class PreviewDispatch extends MockTransport {
        @RealObject MediaController.TransportControls target;
        static final java.util.List<MediaController.TransportControls> recipients=new java.util.ArrayList<>();
        @Implementation @Override protected void playFromMediaId(String id,Bundle extras){
            recipients.add(target);super.playFromMediaId(id,extras);
        }
    }

    @Test @Config(shadows=PreviewDispatch.class)
    public void manualPreviewUsesTheHandsetControllerAndLeavesActiveCastAlone(){
        PreviewDispatch.recipients.clear();
        MediaController cast=castPlayer();
        MediaController phone=apple(PlaybackState.STATE_PAUSED);
        var manager=Shadows.shadowOf(c.getSystemService(MediaSessionManager.class));
        manager.clearControllers();manager.addController(cast);manager.addController(phone);
        Editor editor=openFromWidget(pinned());
        editorButton(editor,"Apple Musicで試聴").performClick();
        assertEquals(java.util.List.of(phone.getTransportControls()),PreviewDispatch.recipients);
        assertEquals("track1",MockTransport.lastId);
        manager.clearControllers();manager.addController(cast);PreviewDispatch.recipients.clear();
        editorButton(editor,"Apple Musicで試聴").performClick();
        assertTrue("cast should have received no preview",PreviewDispatch.recipients.isEmpty());
        Intent fallback=Shadows.shadowOf(editor).getNextStartedActivity();
        assertEquals(AppleMusicRequest.PLAYER,fallback.getPackage());
        assertEquals("朝の曲",fallback.getStringExtra(android.provider.MediaStore.EXTRA_MEDIA_TITLE));
    }

    @Test @Config(shadows={NotificationPlayer.class,PreviewDispatch.class})
    public void manualPreviewUsesHandsetMediaNotificationWhenActiveSessionsAreUnavailable(){
        PreviewDispatch.recipients.clear();NotificationPlayer.owner=AppleMusicRequest.PLAYER;
        var service=Robolectric.buildService(PlaybackAccess.class).create();
        var listener=service.get();listener.onListenerConnected();
        try{
            MediaController original=apple(PlaybackState.STATE_PAUSED);
            Shadows.shadowOf(c.getSystemService(MediaSessionManager.class)).clearControllers();
            listener.onNotificationPosted(mediaNotice(AppleMusicRequest.PLAYER,original.getSessionToken()));
            MediaController phone=PlaybackAccess.players().get(0);
            Editor editor=openFromWidget(pinned());
            MockSessions.unavailable=true;
            editorButton(editor,"Apple Musicで試聴").performClick();
            assertEquals(java.util.List.of(phone.getTransportControls()),PreviewDispatch.recipients);
            assertEquals("track1",MockTransport.lastId);assertNull(Shadows.shadowOf(editor).getNextStartedActivity());
        }finally{MockSessions.unavailable=false;listener.onListenerDisconnected();service.destroy();}
    }

    @Implements(MediaController.TransportControls.class)
    public static class RecordingPauseTarget extends MockTransport{
        @RealObject MediaController.TransportControls controls;
        static MediaController.TransportControls lastPaused;
        @Implementation @Override protected void pause(){super.pause();lastPaused=controls;}
    }

    @Test @Config(shadows=RecordingPauseTarget.class)
    public void stopPendingSelectionIgnoresNewUnrequestedApplePlayer(){
        MediaController requested=apple(PlaybackState.STATE_PAUSED);
        start(pinned());assertTrue(s.sound.requestSent);assertNull(s.sound.owned);
        MediaController manual=apple(PlaybackState.STATE_PLAYING);
        meta(manual,"manual","手動で選んだ別の曲","B");
        RecordingPauseTarget.lastPaused=null;
        s.finishAlarm(false);
        assertSame("stop should cancel the pending selection on its original player",
            requested.getTransportControls(),RecordingPauseTarget.lastPaused);
        advance(2500);
        assertNotSame(manual.getTransportControls(),RecordingPauseTarget.lastPaused);
    }

    @Test @Config(shadows=RecordingPauseTarget.class)
    public void stopOwnedAlarmIgnoresManualMusicThatStartedBeforeTheNextPoll(){
        MediaController requested=apple(PlaybackState.STATE_PAUSED);
        MockTransport.onMediaId=()->selectedSong(requested);
        start(pinned());advance(4000);assertSongAudible(requested);
        setState(requested,PlaybackState.STATE_STOPPED);
        MediaController manual=apple(PlaybackState.STATE_PLAYING);
        meta(manual,"new","別のプレーヤーの曲","C");
        RecordingPauseTarget.lastPaused=null;
        s.finishAlarm(false);
        assertNotSame("manual Apple player must keep running",
            manual.getTransportControls(),RecordingPauseTarget.lastPaused);
    }

    @Test @Config(shadows=RecordingPauseTarget.class)
    public void localFallbackDoesNotPauseANewUnregisteredApplePlayer(){
        MediaController requested=apple(PlaybackState.STATE_PAUSED);
        start(pinned());assertTrue(s.sound.requestSent);s.sound.fallback("接続タイムアウト");
        MediaController manual=apple(PlaybackState.STATE_PLAYING);
        meta(manual,"manual","手動で再生中","B");
        RecordingPauseTarget.lastPaused=null;
        advance(900);assertTrue(s.sound.tone.isPlaying());
        assertNotSame(manual.getTransportControls(),RecordingPauseTarget.lastPaused);
        s.finishAlarm(false);
        assertNotSame(manual.getTransportControls(),RecordingPauseTarget.lastPaused);
    }

    @Test @Config(shadows=RecordingPauseTarget.class)
    public void stopFindsRegisteredHandoffEvenWhileAnUnrelatedApplePlayerIsAlsoPlaying(){
        MediaController requested=apple(PlaybackState.STATE_PAUSED);
        start(pinned());assertTrue(s.sound.requestSent);
        MediaController manual=apple(PlaybackState.STATE_PLAYING);meta(manual,"manual","別の曲","C");
        MediaController replacement=apple(PlaybackState.STATE_PLAYING);selectedSong(replacement);
        var manager=Shadows.shadowOf(c.getSystemService(MediaSessionManager.class));
        manager.clearControllers();manager.addController(manual);manager.addController(replacement);manager.addController(requested);
        RecordingPauseTarget.lastPaused=null;
        s.finishAlarm(false);
        assertSame(replacement.getTransportControls(),RecordingPauseTarget.lastPaused);
    }


    @Test public void playingFromZeroWithAnOldPositionTimestampCannotLeakThePreviousSong(){
        MediaController p=apple(PlaybackState.STATE_PLAYING);
        meta(p,"old","前の曲","B");
        advance(500);
        long oldAnchor=SystemClock.elapsedRealtime();
        Shadows.shadowOf(p).setPlaybackState(new PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING,0,1.25f,oldAnchor).build());
        advance(64000);
        MockTransport.onMediaId=()->meta(p,"track1","朝の曲","A");
        start(pinned());advance(3700);
        AudioManager audio=c.getSystemService(AudioManager.class);
        assertEquals("the old recording still owns this playback clock",0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        assertNotEquals(WakeAudio.Result.MUSIC,s.sound.state);
        // Apple can publish a current position without changing to the requested recording.
        long pos=(SystemClock.elapsedRealtime()-oldAnchor)*5/4;
        Shadows.shadowOf(p).setPlaybackState(new PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING,pos,1.25f,SystemClock.elapsedRealtime()).build());
        advance(1100);assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        setState(p,PlaybackState.STATE_PLAYING);advance(2800);
        assertSongAudible(p);
    }

    private void threeAppleAlarmsAtTheSameMinute(int first,int second,int third){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        screenOff();AudioManager audio=c.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,3,0);
        Alarm[] alarms=new Alarm[3];Intent[] ops=new Intent[3];
        java.util.Map<String,Integer> byAlarm=new java.util.HashMap<>();
        var local=ZonedDateTime.now().plusMinutes(2);
        AlarmManager manager=c.getSystemService(AlarmManager.class);
        for(int n=0;n<3;n++){
            Alarm a=Alarm.fresh();a.hour=local.getHour();a.minute=local.getMinute();a.days=0;
            a.playlist="リスト"+n;
            a.choice=new MusicChoice(a.playlist,"list-"+n,java.util.List.of(
                new MusicChoice.Track("song-"+n,"曲"+n,"歌手"+n)));
            assertTrue(Timetable.save(c,a));alarms[n]=Timetable.load(c,a.id);byAlarm.put(a.id,n);
            assertEquals(alarms[0].due,alarms[n].due);
        }
        for(int n=0;n<3;n++)ops[n]=consumeAlarmBooking(manager,alarms[n]);
        s=Robolectric.buildService(RingService.class).create().get();
        MockTransport.onMediaId=()->{
            String id=MockTransport.lastId;
            assertTrue(id.matches("(list|song)-[012]"));
            assertEquals(0,MockTransport.volumeAtDispatch);
            int n=id.charAt(id.length()-1)-'0';meta(player,"song-"+n,"曲"+n,"歌手"+n);
            setState(player,PlaybackState.STATE_PLAYING);
        };
        for(int i:new int[]{first,second,third}){
            Intent op=ops[i];long due=op.getLongExtra("stamp",0);
            // The Android reservation uses the next calendar minute. Supply that wall time at delivery.
            assertTrue(Timetable.fire(c,op.getStringExtra("id"),due,due));
            s.onStartCommand(new Intent(Reconcile.RESUME_RINGING),0,1);
        }
        assertEquals(alarms[first].id,s.current.id);
        java.util.Set<String> heard=new java.util.HashSet<>();
        Intent previous=null;
        for(int turn=0;turn<3;turn++){
            assertNotNull(s.current);String id=s.current.id;int n=byAlarm.get(id);
            assertTrue(heard.add(id));advance(3600);assertSongAudible(player);
            assertEquals("song-"+n,player.getMetadata().getString(MediaMetadata.METADATA_KEY_MEDIA_ID));
            if(previous!=null){
                int pauses=MockTransport.pauses;
                s.onStartCommand(previous,0,1);advance(900);
                assertEquals(id,s.current.id);assertEquals(pauses,MockTransport.pauses);assertSongAudible(player);
                // An earlier Apple request completes late, on the same handset player.
                int stale=byAlarm.get(previous.getStringExtra("id"));
                meta(player,"song-"+stale,"曲"+stale,"歌手"+stale);
                advance(800);assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
                advance(5300);assertSongAudible(player);
                assertEquals("song-"+n,player.getMetadata().getString(MediaMetadata.METADATA_KEY_MEDIA_ID));
            }
            previous=Shadows.shadowOf(s.action(turn%2==0?Timetable.STOP:Timetable.SNOOZE)).getSavedIntent();
            s.onStartCommand(previous,0,1);
            assertEquals(1,Timetable.load(c,id).snoozeNumber);
        }
        assertNull(s.current);assertEquals(3,heard.size());assertEquals(3,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        for(Alarm a:alarms)consumeAlarmBooking(manager,Timetable.load(c,a.id));
    }
    @Test public void threeRegisteredAppleAlarmsOrder012(){threeAppleAlarmsAtTheSameMinute(0,1,2);}
    @Test public void threeRegisteredAppleAlarmsOrder021(){threeAppleAlarmsAtTheSameMinute(0,2,1);}
    @Test public void threeRegisteredAppleAlarmsOrder102(){threeAppleAlarmsAtTheSameMinute(1,0,2);}
    @Test public void threeRegisteredAppleAlarmsOrder120(){threeAppleAlarmsAtTheSameMinute(1,2,0);}
    @Test public void threeRegisteredAppleAlarmsOrder201(){threeAppleAlarmsAtTheSameMinute(2,0,1);}
    @Test public void threeRegisteredAppleAlarmsOrder210(){threeAppleAlarmsAtTheSameMinute(2,1,0);}

    @Implements(android.media.browse.MediaBrowser.class)
    public static class AlternateAlarmPlayer extends DelayedLibrary {
        static int connections;
        static MediaController first,second;
        static android.media.browse.MediaBrowser.ConnectionCallback active;
        MediaController endpoint;
        @Implementation @Override protected void connect(){
            endpoint=connections++==0?first:second;
            active=connection;
            new Handler(Looper.getMainLooper()).post(()->{
                var manager=Shadows.shadowOf(RuntimeEnvironment.getApplication().getSystemService(MediaSessionManager.class));
                manager.clearControllers();manager.addController(endpoint);
                connected=true;connection.onConnected();
            });
        }
        @Implementation @Override protected MediaSession.Token getSessionToken(){return endpoint.getSessionToken();}
    }
    private void prepareAlternateAlarmPlayers(){
        screenOff();
        AlternateAlarmPlayer.connections=0;
        AlternateAlarmPlayer.first=apple(PlaybackState.STATE_PAUSED);
        AlternateAlarmPlayer.second=apple(PlaybackState.STATE_PAUSED);
        Shadows.shadowOf(c.getSystemService(MediaSessionManager.class)).clearControllers();
        for(String name:new String[]{"FirstAppleService","SecondAppleService"}){
            ResolveInfo entry=new ResolveInfo();entry.serviceInfo=new ServiceInfo();
            entry.serviceInfo.applicationInfo=new ApplicationInfo();entry.serviceInfo.applicationInfo.packageName=AppleMusicRequest.PLAYER;
            entry.serviceInfo.packageName=AppleMusicRequest.PLAYER;entry.serviceInfo.name=name;entry.serviceInfo.exported=true;
            Shadows.shadowOf(c.getPackageManager()).addResolveInfoForIntent(
                new Intent(android.service.media.MediaBrowserService.SERVICE_INTERFACE).setPackage(AppleMusicRequest.PLAYER),entry);
        }
        MockTransport.onMediaId=()->{
            if(s.sound.controller==AlternateAlarmPlayer.second)selectedSong(AlternateAlarmPlayer.second);
        };
    }
    @Test @Config(shadows=AlternateAlarmPlayer.class)
    public void registeredSongTriesAnotherAppleServiceWhenTheFirstIgnoresSelection(){
        prepareAlternateAlarmPlayers();
        start(pinned());advance(11400);
        assertEquals(2,AlternateAlarmPlayer.connections);assertSongAudible(AlternateAlarmPlayer.second);
        s.finishAlarm(false);
    }
    @Test @Config(shadows=AlternateAlarmPlayer.class)
    public void lostAppleBrowserCanReconnectWhileAnAlarmIsAlreadyPlaying(){
        prepareAlternateAlarmPlayers();
        MockTransport.onMediaId=()->selectedSong(s.sound.controller);
        start(pinned());advance(3600);
        assertSongAudible(AlternateAlarmPlayer.first);assertEquals(1,AlternateAlarmPlayer.connections);
        Shadows.shadowOf(c.getSystemService(MediaSessionManager.class)).clearControllers();
        setState(AlternateAlarmPlayer.first,PlaybackState.STATE_STOPPED);
        AlternateAlarmPlayer.active.onConnectionSuspended();
        advance(9500);
        assertEquals(2,AlternateAlarmPlayer.connections);assertSongAudible(AlternateAlarmPlayer.second);
        s.finishAlarm(false);
    }
    @Test @Config(shadows=MultipleAlarmLibraries.class)
    public void quickSecondAppleLibraryResolvesBeforeAnyUnverifiedNameSearch(){
        secondLibraryAlarm(false);
        assertEquals(0,MockTransport.searches);
    }
    @Implements(android.media.browse.MediaBrowser.class)
    public static class SlowSecondAlarmLibrary extends DelayedLibrary {
        static int connections;
        static ComponentName first;
        ComponentName service;
        boolean abandoned;
        @Implementation @Override protected void __constructor__(Context context,ComponentName component,
                android.media.browse.MediaBrowser.ConnectionCallback callback,Bundle hints){
            super.__constructor__(context,component,callback,hints);service=component;
        }
        @Implementation @Override protected void connect(){
            connections++;
            if(first==null)first=service;
            if(first.equals(service))return;
            new Handler(Looper.getMainLooper()).postDelayed(()->{
                if(abandoned)return;
                connected=true;
                Shadows.shadowOf(RuntimeEnvironment.getApplication().getSystemService(MediaSessionManager.class)).addController(player);
                connection.onConnected();
            },2700);
        }
        @Implementation @Override protected void disconnect(){abandoned=true;super.disconnect();}
    }
    @Test @Config(shadows=SlowSecondAlarmLibrary.class)
    public void delayedSecondAppleServiceGetsItsOwnConnectionWindow(){
        SlowSecondAlarmLibrary.first=null;SlowSecondAlarmLibrary.connections=0;
        prepareAlternateAlarmPlayers();DelayedLibrary.player=AlternateAlarmPlayer.second;
        var phone=DelayedLibrary.player;
        MockTransport.onMediaId=()->selectedSong(phone);
        start(alarm("朝"));advance(12500);
        assertEquals(2,SlowSecondAlarmLibrary.connections);assertSongAudible(phone);s.finishAlarm(false);
    }


    @Test public void interruptedQueuedAppleAlarmRestartsItsOwnSongAfterLosingLocalAudio(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        AudioManager audio=c.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,4,0);
        Alarm first=pinned(),second=alarm("夜");
        second.choice=new MusicChoice("夜","night-list",java.util.List.of(new MusicChoice.Track("night","夜の曲","C")));
        Timetable.store(c,second);
        MockTransport.onMediaId=()->selectedSong(player);
        start(first);advance(3100);assertSongAudible(player);
        fire(second);assertEquals(first.id,s.current.id);
        java.util.List<String> requested=new java.util.ArrayList<>();
        MockTransport.onMediaId=()->{
            assertEquals(0,MockTransport.volumeAtDispatch);
            requested.add(MockTransport.lastId);
            meta(player,"night","夜の曲","C");setState(player,PlaybackState.STATE_PLAYING);
        };
        s.finishAlarm(false);advance(3400);assertEquals(second.id,s.current.id);assertSongAudible(player);
        Shadows.shadowOf(audio).setIsMusicActive(false);
        advance(8200);
        assertEquals(java.util.List.of("night-list","night"),requested);
        assertSongAudible(player);s.finishAlarm(false);advance(3500);
        assertEquals(4,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        assertEquals(java.util.List.of("night-list","night"),requested);
    }

    @Test @Config(shadows=DroppingVolumeWrite.class)
    public void aDroppedFinalFadeStepRetriesUntilTheMusicRouteAcceptsMaximum(){
        AudioManager audio=c.getSystemService(AudioManager.class);
        int stream=AudioManager.STREAM_MUSIC,max=audio.getStreamMaxVolume(stream);
        audio.setStreamVolume(stream,3,0);MediaController player=apple(PlaybackState.STATE_PAUSED);
        MockTransport.onMediaId=()->selectedSong(player);
        DroppingVolumeWrite.streamToDrop=stream;DroppingVolumeWrite.levelToDrop=max;
        try{
            start(pinned());advance(2350);
            assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
            assertTrue(audio.getStreamVolume(stream)>0 && audio.getStreamVolume(stream)<max);
        }finally{DroppingVolumeWrite.streamToDrop=-1;}
        advance(3500);assertSongAudible(player);
        audio.setStreamVolume(stream,2,0);advance(3300);
        assertEquals("manual change after an acknowledged fade",2,audio.getStreamVolume(stream));
        s.finishAlarm(false);assertEquals(3,audio.getStreamVolume(stream));
    }

    @Test @Config(shadows=DroppingVolumeWrite.class)
    public void fallbackRetriesAnIgnoredMaximumLevelOnAnAlreadyAudibleAlarmStream(){
        AudioManager audio=c.getSystemService(AudioManager.class);
        int stream=AudioManager.STREAM_ALARM,max=audio.getStreamMaxVolume(stream);
        audio.setStreamVolume(stream,1,0);DroppingVolumeWrite.streamToDrop=stream;
        DroppingVolumeWrite.levelToDrop=max;
        try{
            start(alarm(""));advance(600);assertEquals(WakeAudio.Result.TONE,s.sound.state);
            assertEquals(1,audio.getStreamVolume(stream));
        }finally{DroppingVolumeWrite.streamToDrop=-1;}
        advance(3300);assertEquals(max,audio.getStreamVolume(stream));
        audio.setStreamVolume(stream,2,0);advance(3300);assertEquals(2,audio.getStreamVolume(stream));
        s.finishAlarm(false);assertEquals(1,audio.getStreamVolume(stream));
    }

    @Test public void boundedRetryOfInterruptedAppleOutputFallsBackWhileTheAlarmCanStillRing(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);AudioManager audio=c.getSystemService(AudioManager.class);
        MockTransport.onMediaId=()->selectedSong(player);
        start(pinned());advance(3500);assertSongAudible(player);
        int[] retries={0};
        MockTransport.onMediaId=()->{
            assertEquals("track1",MockTransport.lastId);assertEquals(0,MockTransport.volumeAtDispatch);
            retries[0]++;setState(player,PlaybackState.STATE_BUFFERING);
        };
        Shadows.shadowOf(audio).setIsMusicActive(false);
        advance(10500);assertEquals(1,retries[0]);assertEquals(WakeAudio.Result.TONE,s.sound.state);
        assertNotNull(s.sound.tone);assertTrue(s.sound.tone.isPlaying());s.finishAlarm(false);
    }

    @Test @Config(shadows=DroppingVolumeWrite.class)
    public void aPersistentMediaVolumeCeilingIsAcceptedAfterBoundedRetries(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        AudioManager audio=c.getSystemService(AudioManager.class);int stream=AudioManager.STREAM_MUSIC;
        MockTransport.onMediaId=()->selectedSong(player);
        int max=audio.getStreamMaxVolume(stream);DroppingVolumeWrite.streamToDrop=stream;DroppingVolumeWrite.levelToDrop=max;
        try{start(pinned());advance(11000);}finally{DroppingVolumeWrite.streamToDrop=-1;}
        int limited=audio.getStreamVolume(stream);
        assertTrue(limited>0 && limited<max);advance(3100);
        assertEquals(limited,audio.getStreamVolume(stream));assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        s.finishAlarm(false);
    }

    @Test public void delayedAppleRecoveryCannotStartOverTheLocalToneLateInTheOccurrence(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        MockTransport.onMediaId=()->selectedSong(player);
        start(pinned());advance(45500);assertSongAudible(player);
        MockTransport.onMediaId=()->setState(player,PlaybackState.STATE_BUFFERING);
        Shadows.shadowOf(c.getSystemService(AudioManager.class)).setIsMusicActive(false);
        advance(10500);assertEquals(WakeAudio.Result.TONE,s.sound.state);
        int pauses=MockTransport.pauses;
        selectedSong(player);advance(1600);
        assertTrue("pause the delayed targeted response while the local tone rings",MockTransport.pauses>pauses);
        assertTrue(s.sound.tone.isPlaying());s.finishAlarm(false);
    }

    @Test public void stoppingDuringRecoveryCancelsTheLateTargetedAppleResponse(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        MockTransport.onMediaId=()->selectedSong(player);
        start(pinned());advance(3500);assertSongAudible(player);
        MockTransport.onMediaId=()->setState(player,PlaybackState.STATE_BUFFERING);
        Shadows.shadowOf(c.getSystemService(AudioManager.class)).setIsMusicActive(false);
        advance(4000);assertEquals(WakeAudio.Result.WAITING,s.sound.state);
        s.finishAlarm(false);int pauses=MockTransport.pauses;
        selectedSong(player);advance(1400);assertTrue(MockTransport.pauses>pauses);assertNull(s.current);
    }

    @Test public void matchingAppleMediaIdsDistinguishDuplicateRecordingsInARegisteredPlaylist(){
        MediaController player=apple(PlaybackState.STATE_PLAYING);
        MusicChoice choice=new MusicChoice("ライブとスタジオ","",java.util.List.of(
                new MusicChoice.Track("studio","朝の曲","歌手"),new MusicChoice.Track("live","朝の曲","歌手")));
        meta(player,"live","朝の曲","歌手");
        assertEquals(1,choice.index(player));
        meta(player,"contextual","朝の曲","歌手");
        assertEquals("ambiguous version",MusicChoice.PENDING,choice.index(player));
        meta(player,"contextual","2曲目","B");
        assertEquals("a unique contextual match still works",1,myList().index(player));
        meta(player,"track1","2曲目","B");
        assertTrue("one song's ID and another song's labels are incomplete",myList().index(player)<0);
    }

    @Test public void queueRetrySelectsTheRequestedRecordingWhenAnIdenticallyNamedVersionComesFirst(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        MockController shadow=org.robolectric.shadow.api.Shadow.extract(player);
        MusicChoice live=new MusicChoice("ライブ","",java.util.List.of(new MusicChoice.Track("live","朝の曲","歌手")));
        shadow.queue=java.util.List.of(queueItem("studio","朝の曲",8),queueItem("live","朝の曲",23));
        assertEquals(23,live.queueId(player,0));
        shadow.queue=java.util.List.of(queueItem("contextA","朝の曲",8),queueItem("contextB","朝の曲",23));
        assertEquals(MediaSession.QueueItem.UNKNOWN_ID,live.queueId(player,0));
        shadow.queue=java.util.List.of(queueItem("contextA","朝の曲",8));
        assertEquals(8,live.queueId(player,0));
        MusicChoice both=new MusicChoice("ライブとスタジオ","",java.util.List.of(live.tracks.get(0),
                new MusicChoice.Track("studio","朝の曲","歌手")));
        shadow.queue=java.util.List.of(queueItem("studio","朝の曲",8));
        assertEquals("a known other recording is never a catalog alias",MediaSession.QueueItem.UNKNOWN_ID,both.queueId(player,0));
    }

    @Test public void twoAlarmsCanDistinguishIdenticallyTitledLibrarySongsByArtist(){
        var entries=new java.util.ArrayList<android.media.browse.MediaBrowser.MediaItem>();
        for(String artist:new String[]{"A","B"}){
            var desc=new MediaDescription.Builder().setTitle("朝の曲").setSubtitle(artist).setMediaId("id-"+artist).build();
            entries.add(new android.media.browse.MediaBrowser.MediaItem(desc,android.media.browse.MediaBrowser.MediaItem.FLAG_PLAYABLE));
        }
        Alarm first=alarm(""),second=alarm("");
        var firstScreen=Robolectric.buildActivity(Editor.class,new Intent(c,Editor.class).putExtra("id",first.id)).setup();
        var secondScreen=Robolectric.buildActivity(Editor.class,new Intent(c,Editor.class).putExtra("id",second.id)).setup();
        int chosen=0;
        for(Editor editor:java.util.List.of(firstScreen.get(),secondScreen.get())){
            var picker=new MusicPicker(editor);picker.show(entries);var rows=picker.dialog.getListView();
            assertEquals("朝の曲 · A",rows.getAdapter().getItem(0).toString());
            assertEquals("朝の曲 · B",rows.getAdapter().getItem(1).toString());
            rows.performItemClick(null,chosen,chosen);chosen++;
        }
        editorButton(secondScreen.get(),"保存").performClick();
        editorButton(firstScreen.get(),"保存").performClick();
        MusicChoice a=Timetable.load(c,first.id).choice,b=Timetable.load(c,second.id).choice;
        assertEquals("id-A",a.tracks.get(0).id);assertEquals("朝の曲 · A",a.label);
        assertEquals("id-B",b.tracks.get(0).id);assertEquals("朝の曲 · B",b.label);
        firstScreen.pause().stop().destroy();secondScreen.pause().stop().destroy();
    }

    @Test public void selectingFromAPausedHandsetQueueDoesNotRegisterAPausedTrackAsPlaying(){
        MediaController paused=apple(PlaybackState.STATE_PAUSED);
        meta(paused,"one","朝の曲","歌手");
        MockController shadow=org.robolectric.shadow.api.Shadow.extract(paused);
        shadow.queue=java.util.List.of(queueItem("one","朝の曲",3),queueItem("two","夜の曲",9));
        var screen=Robolectric.buildActivity(Editor.class).setup();Editor editor=screen.get();
        assertNull(MusicPicker.currentTrack(editor));
        editorButton(editor,"Apple Musicのリストから選ぶ").performClick();
        var rows=editor.picker.dialog.getListView();assertNotNull(rows);
        rows.performItemClick(null,1,1);
        editor.picker.dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertEquals("two",editor.choice.tracks.get(0).id);
        assertEquals(PlaybackState.STATE_PAUSED,paused.getPlaybackState().getState());
        screen.pause().stop().destroy();
    }


    @Test public void identicalStudioRecordingStaysMutedUntilTheRegisteredLiveQueueItemIsActive(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        Alarm live=alarm("ライブ");live.choice=new MusicChoice("ライブ","",java.util.List.of(
                new MusicChoice.Track("live","朝の曲","歌手")));Timetable.store(c,live);start(live);
        MockController shadow=org.robolectric.shadow.api.Shadow.extract(player);
        shadow.queue=java.util.List.of(queueItem("studio","朝の曲",8),queueItem("live","朝の曲",23));
        meta(player,"live","朝の曲","歌手");playingQueueItem(player,8);advance(2700);
        AudioManager audio=c.getSystemService(AudioManager.class);
        assertEquals("another queue row owns the exact live ID",0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        playingQueueItem(player,23);advance(2700);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        s.finishAlarm(false);
    }

    @Test public void contextualPlaybackIdUsesActiveQueueToSeparateTwoRegisteredVersions(){
        MediaController player=apple(PlaybackState.STATE_PLAYING);
        MusicChoice both=new MusicChoice("朝","",java.util.List.of(new MusicChoice.Track("studio","朝の曲","歌手"),
                new MusicChoice.Track("live","朝の曲","歌手")));
        MockController shadow=org.robolectric.shadow.api.Shadow.extract(player);
        shadow.queue=java.util.List.of(queueItem("studio","朝の曲",8),queueItem("live","朝の曲",23));
        meta(player,"contextual","朝の曲","歌手");playingQueueItem(player,23);
        assertEquals(1,both.startIndex(player,null));
        playingQueueItem(player,8);assertEquals(0,both.startIndex(player,null));
        MusicChoice live=new MusicChoice("ライブ","",java.util.List.of(both.tracks.get(1)));
        shadow.queue=java.util.List.of(queueItem("aliasA","朝の曲",8),queueItem("aliasB","朝の曲",23));
        assertEquals(MusicChoice.PENDING,live.startIndex(player,null));
        shadow.queue=java.util.List.of(queueItem("aliasA","朝の曲",8));
        assertEquals(0,live.startIndex(player,null));
    }

    @Test @Config(shadows={AlternateAlarmPlayer.class,NotificationPlayer.class})
    public void secondBrowserCanSupplyThePlayerWithoutNotificationAccess(){
        prepareAlternateAlarmPlayers();
        NotificationPlayer.owner=AppleMusicRequest.PLAYER;
        Shadows.shadowOf(c.getSystemService(NotificationManager.class)).setNotificationListenerAccessGranted(new ComponentName(c,PlaybackAccess.class),false);
        MockTransport.onMediaId=()->{if(AlternateAlarmPlayer.connections==2)selectedSong(s.sound.controller);};
        start(pinned());advance(11500);
        assertFalse(s.sound.sessions.access);assertEquals(2,AlternateAlarmPlayer.connections);
        assertSongAudible(s.sound.sessions.browserPlayer);s.finishAlarm(false);
    }
    @Test @Config(shadows=DelayedLibrary.class)
    public void oldAppleLibraryCallbackAfterTheNextAlarmStartsCannotTakeItOver(){
        openDelayedAppleLibrary();start(alarm("朝"));advance(3600);WakeAudio before=s.sound;
        Alarm next=pinned();
        assertTrue(Timetable.fire(c,next.id,next.due,next.due));s.sync();
        MockTransport.onMediaId=()->selectedSong(DelayedLibrary.player);
        s.finishAlarm(false);long stamp=s.current.ringing;
        advance(7600);assertNotSame(before,s.sound);
        assertEquals(next.id,s.current.id);assertEquals(stamp,s.current.ringing);
        assertSongAudible(DelayedLibrary.player);s.finishAlarm(false);
    }

    private java.util.List<Alarm> simultaneousClocks(int count){
        long due=now-100; if(due%60000==0)due--;
        var alarms=new java.util.ArrayList<Alarm>();
        for(int i=0;i<count;i++){
            Alarm a=new Alarm("queue-"+i);a.hour=7;a.minute=30;a.due=due;
            Timetable.install(c,a);alarms.add(a);fire(a);
        }
        return alarms;
    }

    @Test public void restoringTenSimultaneousClocksAfterThirtyOneMinutesPreservesLaterTurns(){
        android.provider.Settings.Global.putInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,4);
        var alarms=simultaneousClocks(10);assertEquals(alarms.get(0).id,s.current.id);
        Intent stale=Shadows.shadowOf(s.action(Timetable.STOP)).getSavedIntent();
        s.onDestroy();s=null;
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMinutes(31));
        s=Robolectric.buildService(RingService.class).create().get();s.onStartCommand(null,0,2);
        assertNotNull("third clock is still inside its own turn",s.current);
        assertEquals(alarms.get(2).id,s.current.id);
        for(int i=2;i<10;i++){
            assertEquals(alarms.get(i).id,s.current.id);advance(100);assertTrue(s.sound.tone.isPlaying());
            s.onStartCommand(stale,0,i+3);assertEquals(alarms.get(i).id,s.current.id);
            stale=Shadows.shadowOf(s.action(Timetable.STOP)).getSavedIntent();
            s.onStartCommand(stale,0,i+20);
        }
        assertNull(s.current);
    }

    @Test public void deletingMiddleClockShortensDeepQueueWithoutDroppingTheCountdown(){
        var alarms=simultaneousClocks(5);
        Countdown timer=Countdown.read(c);assertTrue(timer.start(c,1000));advance(1000);
        s.onStartCommand(timer.alarmIntent(c),0,3);Countdown queued=Countdown.read(c);
        long initial=queued.soundDeadline;
        assertTrue("timer accounts for all five clocks",initial-SystemClock.elapsedRealtime()>Duration.ofMinutes(80).toMillis());
        assertTrue(Timetable.delete(c,alarms.get(2)));s.sync();
        assertEquals(initial-Timetable.MAX_RING,Countdown.read(c).soundDeadline,1000d);
        s.onDestroy();s=null;
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMinutes(61));
        s=Robolectric.buildService(RingService.class).create().get();s.onStartCommand(null,0,5);
        assertNotNull(s.current);assertEquals(Countdown.ID,s.current.id);advance(100);assertTrue(s.sound.tone.isPlaying());
        s.finishAlarm(false);assertEquals(Countdown.IDLE,Countdown.read(c).phase);assertNull(s.current);
    }

    @Test public void aRebootKeepsOnlyTheUnexpiredPartOfEachClocksQueuedTurn(){
        android.provider.Settings.Global.putInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,4);
        var alarms=simultaneousClocks(6);s.onDestroy();s=null;
        // Simulate a boot just after the fourth turn has expired.
        for(Alarm a:alarms){
            Alarm record=Timetable.load(c,a.id);
            record.firedWall-=3_601_000;
            if(record.soundSince==Alarm.WAITING_FOR_SPEAKER)record.waitUntil-=3_601_000;
            else record.soundSince-=3_601_000;
            Timetable.store(c,record);
        }
        android.provider.Settings.Global.putInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,5);
        Timetable.reconcile(c,Intent.ACTION_LOCKED_BOOT_COMPLETED);
        s=Robolectric.buildService(RingService.class).create().get();s.onStartCommand(null,0,1);
        assertNotNull("fifth and sixth turns survive reboot",s.current);assertEquals(alarms.get(4).id,s.current.id);
        s.finishAlarm(false);assertEquals(alarms.get(5).id,s.current.id);
        s.finishAlarm(false);assertNull(s.current);
    }

    @Test public void updateDuringALegacyQueueRecoversOnlyItsRemainingClockAndTimerTurns() throws Exception{
        android.provider.Settings.Global.putInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,4);
        var alarms=simultaneousClocks(4);
        Countdown timer=Countdown.read(c);assertTrue(timer.start(c,1000));advance(1000);
        s.onStartCommand(timer.alarmIntent(c),0,3);
        Alarm old=Timetable.load(c,alarms.get(1).id);
        for(int i=1;i<alarms.size();i++){
            Alarm a=Timetable.load(c,alarms.get(i).id);
            org.json.JSONObject record=new org.json.JSONObject(a.encode());
            record.remove("waitWindow");
            record.put("waitUntil",old.waitUntil).put("soundDeadline",old.soundDeadline);
            Timetable.prefs(c).edit().putString("alarm."+a.id,record.toString()).commit();
        }
        c.createDeviceProtectedStorageContext().getSharedPreferences("countdown",Context.MODE_PRIVATE).edit().remove("waitWindow").putLong("waitUntil",old.waitUntil)
                .putLong("soundDeadline",old.soundDeadline).commit();
        s.onDestroy();s=null;
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMinutes(46));
        new Reconcile().onReceive(c,new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
        s=Robolectric.buildService(RingService.class).create().get();s.onStartCommand(null,0,4);
        assertNotNull(s.current);assertEquals(alarms.get(3).id,s.current.id);
        s.finishAlarm(false);assertNotNull(s.current);assertEquals(Countdown.ID,s.current.id);
        s.finishAlarm(false);assertNull(s.current);
    }

    @Test public void aNewClockThatRestartsTheServiceJoinsBehindTheSurvivingBacklog(){
        var alarms=simultaneousClocks(5);s.onDestroy();s=null;
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMinutes(31));
        long stamp=System.currentTimeMillis()-100; if(stamp%60000==0)stamp--;
        Alarm newcomer=new Alarm("late-clock");newcomer.due=stamp;
        Timetable.install(c,newcomer);
        s=Robolectric.buildService(RingService.class).create().get();fire(newcomer);
        for(int i=2;i<alarms.size();i++){
            assertEquals(alarms.get(i).id,s.current.id);s.finishAlarm(false);
        }
        assertNotNull(s.current);assertEquals(newcomer.id,s.current.id);s.finishAlarm(false);assertNull(s.current);
    }

    @Test public void partialQueueCannotOpenWhileItsOnlyRegisteredRecordingIsInADifferentRow(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        start(pinned());
        MockController shadow=org.robolectric.shadow.api.Shadow.extract(player);
        shadow.queue=java.util.List.of(recording("track1","A",7));
        meta(player,"track1","朝の曲","A");playingQueueItem(player,5);advance(2600);
        AudioManager audio=c.getSystemService(AudioManager.class);
        assertEquals("known target is row 7, while Apple reports active row 5",0,
                audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        playingQueueItem(player,7);advance(2600);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        s.finishAlarm(false);
    }


    @Test public void adjacentMinutesCanUseSeparateVersionsOfTheSameSongFromTheSameNamedList(){
        MediaController phone=apple(PlaybackState.STATE_PAUSED);
        MockController model=org.robolectric.shadow.api.Shadow.extract(phone);
        model.queue=java.util.List.of(queueItem("studio","朝の曲",8),queueItem("live","朝の曲",23));
        AlarmManager bookings=c.getSystemService(AlarmManager.class);
        String[] versions={"studio","live"};Alarm[] saved=new Alarm[2];
        var firstSlot=ZonedDateTime.now().plusMinutes(2);
        for(int n=0;n<2;n++){
            var slot=firstSlot.plusMinutes(n);Alarm a=Alarm.fresh();
            a.hour=slot.getHour();a.minute=slot.getMinute();a.days=0;a.playlist="朝";
            a.choice=new MusicChoice(a.playlist,"",java.util.List.of(new MusicChoice.Track(versions[n],"朝の曲","歌手")));
            assertTrue(Timetable.save(c,a));saved[n]=Timetable.load(c,a.id);
        }
        assertEquals(60000,saved[1].due-saved[0].due);
        s=Robolectric.buildService(RingService.class).create().get();
        MockTransport.onMediaId=()->{
            String requested=MockTransport.lastId;
            assertTrue("studio".equals(requested) || "live".equals(requested));
            assertEquals(0,MockTransport.volumeAtDispatch);
            meta(phone,requested,"朝の曲","歌手");playingQueueItem(phone,"studio".equals(requested)?8:23);
        };
        for(int n=0;n<2;n++){
            Intent delivery=consumeAlarmBooking(bookings,saved[n]);long stamp=delivery.getLongExtra("stamp",0);
            assertTrue(Timetable.fire(c,delivery.getStringExtra("id"),stamp,stamp));
            s.onStartCommand(new Intent(Reconcile.RESUME_RINGING),0,1);
            advance(n==0?3800:800);assertEquals(saved[0].id,s.current.id);assertSongAudible(phone);
            assertEquals("studio",phone.getMetadata().getString(MediaMetadata.METADATA_KEY_MEDIA_ID));
        }
        Intent earlier=Shadows.shadowOf(s.action(Timetable.SNOOZE)).getSavedIntent();
        s.onStartCommand(earlier,0,1);advance(3800);
        s.onStartCommand(earlier,0,1);advance(800);
        assertEquals(saved[1].id,s.current.id);assertSongAudible(phone);
        assertEquals("live",phone.getMetadata().getString(MediaMetadata.METADATA_KEY_MEDIA_ID));
        s.finishAlarm(false);
        for(Alarm a:saved)consumeAlarmBooking(bookings,Timetable.load(c,a.id));
    }


    @Implements(MediaController.TransportControls.class)
    public static class HandoffPause extends MockTransport {
        @RealObject MediaController.TransportControls controls;
        static MediaController.TransportControls first;
        static Runnable onFirstPause;
        static int firstPauses;
        @Implementation @Override protected void pause(){
            super.pause();
            if(controls==first){
                firstPauses++;
                if(onFirstPause!=null)onFirstPause.run();
            }
        }
    }

    @Test @Config(shadows=HandoffPause.class)
    public void advancingPreexistingWrongSongCannotBorrowTheReplacementPlayersVolume(){
        MediaController old=apple(PlaybackState.STATE_PLAYING);meta(old,"old","前の曲","B");
        seekable(old,PlaybackState.STATE_PLAYING,12000);
        HandoffPause.first=old.getTransportControls();HandoffPause.firstPauses=0;HandoffPause.onFirstPause=null;
        AudioManager audio=c.getSystemService(AudioManager.class);int stream=AudioManager.STREAM_MUSIC;
        audio.setStreamVolume(stream,2,0);
        start(pinned());MediaController replacement=apple(PlaybackState.STATE_PAUSED);selectedSong(replacement);
        advance(600);seekable(old,PlaybackState.STATE_PLAYING,12600);
        advance(1700);assertEquals("two distinct active renderers share this media stream",0,audio.getStreamVolume(stream));
        advance(6000);assertEquals(WakeAudio.Result.TONE,s.sound.state);assertTrue(s.sound.tone.isPlaying());
        assertEquals(0,HandoffPause.firstPauses);
        assertEquals(2,audio.getStreamVolume(stream));s.finishAlarm(false);
    }

    @Test @Config(shadows=HandoffPause.class)
    public void confirmedWrongRendererCanYieldToThePlayingRegisteredReplacement(){
        MediaController commanded=apple(PlaybackState.STATE_PAUSED);
        HandoffPause.first=commanded.getTransportControls();HandoffPause.firstPauses=0;
        HandoffPause.onFirstPause=()->setState(commanded,PlaybackState.STATE_PAUSED);
        MockTransport.onMediaId=()->{
            if(s.sound.controller==commanded){
                meta(commanded,"wrong","別の曲","B");setState(commanded,PlaybackState.STATE_PLAYING);
            }
        };
        start(pinned());MediaController replacement=apple(PlaybackState.STATE_PAUSED);selectedSong(replacement);
        advance(7000);assertSongAudible(replacement);
        assertEquals(1,HandoffPause.firstPauses);assertEquals(PlaybackState.STATE_PAUSED,AppleSessions.state(commanded));
        s.finishAlarm(false);
    }

    @Test @Config(shadows=HandoffPause.class)
    public void anIgnoredPauseOfTheWrongRendererCannotRaiseBothSongsOrPreventFallback(){
        MediaController commanded=apple(PlaybackState.STATE_PAUSED);
        HandoffPause.first=commanded.getTransportControls();HandoffPause.firstPauses=0;HandoffPause.onFirstPause=null;
        AudioManager audio=c.getSystemService(AudioManager.class);int stream=AudioManager.STREAM_MUSIC;
        audio.setStreamVolume(stream,2,0);
        MockTransport.onMediaId=()->{
            if(s.sound.controller==commanded){
                meta(commanded,"wrong","別の曲","B");setState(commanded,PlaybackState.STATE_PLAYING);
            }
        };
        start(pinned());MediaController replacement=apple(PlaybackState.STATE_PAUSED);selectedSong(replacement);
        for(int n=0;n<70 && s.sound.state!=WakeAudio.Result.TONE;n++){
            advance(100);
            if(s.sound.state!=WakeAudio.Result.TONE)assertEquals(0,audio.getStreamVolume(stream));
        }
        assertEquals(WakeAudio.Result.TONE,s.sound.state);assertEquals(1,HandoffPause.firstPauses);
        assertEquals(2,audio.getStreamVolume(stream));s.finishAlarm(false);
    }

    @Test @Config(shadows=HandoffPause.class)
    public void aManualForeignPlayerCanStopItselfAndTheVerifiedAlarmCanRecover(){
        MediaController registered=apple(PlaybackState.STATE_PAUSED);
        MockTransport.onMediaId=()->selectedSong(registered);start(pinned());advance(6500);assertSongAudible(registered);
        MediaController manual=apple(PlaybackState.STATE_PLAYING);meta(manual,"private","手動の音楽","C");
        HandoffPause.first=manual.getTransportControls();HandoffPause.firstPauses=0;HandoffPause.onFirstPause=null;
        AudioManager audio=c.getSystemService(AudioManager.class);int stream=AudioManager.STREAM_MUSIC;
        advance(1200);assertEquals(0,audio.getStreamVolume(stream));assertEquals(0,HandoffPause.firstPauses);
        setState(manual,PlaybackState.STATE_PAUSED);advance(3800);assertSongAudible(registered);
        s.finishAlarm(false);assertEquals(0,HandoffPause.firstPauses);
    }

    @Test @Config(shadows=HandoffPause.class)
    public void briefBufferingCannotGiveTheAlarmOwnershipOfPreexistingManualPlayback(){
        MediaController manual=apple(PlaybackState.STATE_PLAYING);meta(manual,"old","前の曲","B");
        HandoffPause.first=manual.getTransportControls();HandoffPause.firstPauses=0;HandoffPause.onFirstPause=null;
        start(pinned());MediaController replacement=apple(PlaybackState.STATE_PAUSED);selectedSong(replacement);
        setState(manual,PlaybackState.STATE_BUFFERING);advance(400);setState(manual,PlaybackState.STATE_PLAYING);
        advance(5800);assertEquals(WakeAudio.Result.TONE,s.sound.state);
        assertEquals(0,HandoffPause.firstPauses);s.finishAlarm(false);
    }


    @Test @Config(shadows=HandoffPause.class)
    public void acknowledgedFallbackPauseMustKeepThePreexistingCompetingPlayerAlone(){
        MediaController manual=apple(PlaybackState.STATE_PLAYING);meta(manual,"old","前の曲","B");
        HandoffPause.first=manual.getTransportControls();HandoffPause.firstPauses=0;HandoffPause.onFirstPause=null;
        start(pinned());MediaController replacement=apple(PlaybackState.STATE_PAUSED);selectedSong(replacement);
        setState(manual,PlaybackState.STATE_BUFFERING);advance(400);setState(manual,PlaybackState.STATE_PLAYING);
        for(int n=0;n<50 && s.sound.state!=WakeAudio.Result.TONE;n++)advance(100);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);assertEquals(0,HandoffPause.firstPauses);
        setState(replacement,PlaybackState.STATE_PAUSED);advance(1400);
        assertEquals("cooperative alarm renderer paused, leave the user's pre-existing player alone",0,HandoffPause.firstPauses);
        s.finishAlarm(false);assertEquals(0,HandoffPause.firstPauses);
    }


    private void recoverClockReservationAfterInterruptedDelivery(boolean redeliveredResume){
        Reconcile.onOpen(c);
        Alarm first=alarm("");start(first);
        Alarm next=alarm("");AlarmManager manager=c.getSystemService(AlarmManager.class);
        Intent interrupted=consumeAlarmBooking(manager,next);
        // The one-shot platform booking has left AlarmManager, but FIRE has not committed its occurrence.
        assertEquals(0,Timetable.load(c,next.id).ringing);
        s.onDestroy();s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(redeliveredResume?new Intent(Reconcile.RESUME_RINGING):null,0,2);
        assertEquals(first.id,s.current.id);
        Intent restored=consumeAlarmBooking(manager,next);
        assertEquals(interrupted.getData(),restored.getData());
        s.onStartCommand(restored,0,3);
        long occurrence=Timetable.load(c,next.id).ringing;assertTrue(occurrence>0);
        s.onStartCommand(interrupted,0,4);
        assertEquals(occurrence,Timetable.load(c,next.id).ringing);
        s.finishAlarm(false);advance(1300);
        assertEquals(next.id,s.current.id);assertEquals(WakeAudio.Result.TONE,s.sound.state);
        assertTrue(s.sound.tone.isPlaying());
    }
    @Test public void stickyRestartRearmsAnInterruptedClockDeliveryWhileItsPredecessorRings(){
        recoverClockReservationAfterInterruptedDelivery(false);
    }
    @Test public void coldResumeRearmsAnInterruptedClockDeliveryWhileItsPredecessorRings(){
        recoverClockReservationAfterInterruptedDelivery(true);
    }
    @Test public void stickyRestartRearmsAnExpiredTimerWhoseSystemDeliveryWasInterrupted(){
        Reconcile.onOpen(c);
        Alarm first=alarm("");start(first);
        Countdown timer=Countdown.read(c);assertTrue(timer.start(c,1000));
        AlarmManager manager=c.getSystemService(AlarmManager.class);
        PendingIntent original=PendingIntent.getForegroundService(c,0,timer.alarmIntent(c),Timetable.FLAGS);
        manager.cancel(original);
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(1500));
        s.onDestroy();s=Robolectric.buildService(RingService.class).create().get();s.onStartCommand(null,0,2);
        Intent recovered=null;
        for(var booking:Shadows.shadowOf(manager).getScheduledAlarms()){
            Intent i=Shadows.shadowOf(booking.operation).getSavedIntent();
            if(Countdown.ID.equals(i.getStringExtra("id")) && timer.generation==i.getLongExtra("stamp",0)){
                recovered=i;manager.cancel(booking.operation);break;
            }
        }
        assertNotNull("the still-running timer needs a replacement system delivery",recovered);
        s.onStartCommand(recovered,0,3);s.finishAlarm(false);advance(1300);
        assertEquals(Countdown.ID,s.current.id);assertEquals(WakeAudio.Result.TONE,s.sound.state);
        assertTrue(s.sound.tone.isPlaying());
    }


    private Intent reservedServiceAction(String action){
        for(var booking:Shadows.shadowOf(c.getSystemService(AlarmManager.class)).getScheduledAlarms()){
            Intent intent=Shadows.shadowOf(booking.operation).getSavedIntent();
            if(action.equals(intent.getAction()))return intent;
        }
        return null;
    }

    @Test public void deniedForegroundPromotionCanRecoverTheOriginalClockAfterProcessDeath(){
        Alarm a=alarm("");s=Robolectric.buildService(RingService.class).create().get();
        Shadows.shadowOf(s).setThrowInStartForeground(new ForegroundServiceStartNotAllowedException("background"));
        fire(a);
        long token=Timetable.load(c,a.id).ringing;
        assertTrue(token>0);assertFalse("no silent owner after denial",RingService.active(a.id,token));
        assertTrue(Shadows.shadowOf(s).isStoppedBySelf());
        Intent retry=reservedServiceAction("app.hiro.clocknext.RETRY_RESERVATIONS");
        assertNotNull("there must be a recovery wake-up outside the dying service",retry);
        s.onDestroy();s=null;
        new Reconcile().onReceive(c,retry);
        Intent resume=reservedServiceAction(Reconcile.RESUME_RINGING);assertNotNull(resume);
        s=Robolectric.buildService(RingService.class).create().get();s.onStartCommand(resume,0,2);
        advance(100);assertTrue(s.sound.tone.isPlaying());assertEquals(token,s.current.ringing);
        s.onStartCommand(Shadows.shadowOf(s.action(Timetable.STOP)).getSavedIntent(),0,3);assertNull(s.current);
    }

    @Test public void stoppingAQueuedTimerDuringForegroundDenialCannotResurrectItOnRetry(){
        start(alarm(""));
        Countdown timer=Countdown.read(c);assertTrue(timer.start(c,1000));advance(1000);
        s.onStartCommand(timer.alarmIntent(c),0,2);
        long token=Countdown.read(c).ringing;
        Intent stop=Timetable.identity(c,RingService.class,Timetable.STOP,Countdown.ID,token);
        Shadows.shadowOf(s).setThrowInStartForeground(new ForegroundServiceStartNotAllowedException("background"));
        s.finishAlarm(false);
        assertNull(s.current);assertFalse(RingService.speakerBusy());
        Intent retry=reservedServiceAction("app.hiro.clocknext.RETRY_RESERVATIONS");assertNotNull(retry);
        s.onDestroy();s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(stop,0,3);s.onDestroy();s=null;
        new Reconcile().onReceive(c,retry);assertNull(reservedServiceAction(Reconcile.RESUME_RINGING));
        assertEquals(Countdown.IDLE,Countdown.read(c).phase);
    }

    @Implements(NotificationManager.class)
    public static class RefusingAlarmChannel extends org.robolectric.shadows.ShadowNotificationManager{
        static boolean refuse;
        @Implementation @Override protected void createNotificationChannel(NotificationChannel channel){
            if(refuse && channel.getId().equals(RingService.CHANNEL))throw new IllegalStateException("notification service temporarily unavailable");
            super.createNotificationChannel(channel);
        }
    }
    @Test @Config(shadows=RefusingAlarmChannel.class)
    public void alarmChannelFailureDuringServiceCreationKeepsTheOccurrenceRecoverable(){
        Alarm a=alarm("");RefusingAlarmChannel.refuse=true;
        try{fire(a);}finally{RefusingAlarmChannel.refuse=false;}
        long token=Timetable.load(c,a.id).ringing;assertTrue(token>0);
        Intent retry=reservedServiceAction("app.hiro.clocknext.RETRY_RESERVATIONS");assertNotNull(retry);
        assertNull(s.current);s.onDestroy();s=null;
        new Reconcile().onReceive(c,retry);
        Intent resume=reservedServiceAction(Reconcile.RESUME_RINGING);assertNotNull(resume);
        s=Robolectric.buildService(RingService.class).create().get();s.onStartCommand(resume,0,2);
        advance(100);assertTrue(s.sound.tone.isPlaying());assertEquals(token,s.current.ringing);
    }



    @Test public void removedAppleCannotSilenceAPreviouslyPinnedAlarmAtStartup(){
        screenOff();
        AudioManager audio=c.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,5,0);
        start(pinned());advance(350);
        assertEquals("a removed player cannot become ready",WakeAudio.Result.TONE,s.sound.state);
        assertTrue(s.sound.tone!=null && s.sound.tone.isPlaying());
        assertEquals(5,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        assertTrue(appleButtons().isEmpty());
        s.finishAlarm(false);
    }

    private void installedAppleWithoutAnActivity(){
        PackageInfo info=new PackageInfo();info.packageName=AppleMusicRequest.PLAYER;
        info.applicationInfo=new ApplicationInfo();info.applicationInfo.packageName=info.packageName;
        info.applicationInfo.enabled=true;Shadows.shadowOf(c.getPackageManager()).installPackage(info);
    }

    @Test public void disabledAppleStartsTheLocalToneWithoutWaitingForAPlayer(){
        installedAppleWithoutAnActivity();
        c.getPackageManager().setApplicationEnabledSetting(AppleMusicRequest.PLAYER,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,PackageManager.DONT_KILL_APP);
        screenOff();start(pinned());advance(350);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);
        assertTrue(s.sound.tone!=null && s.sound.tone.isPlaying());
        s.finishAlarm(false);
    }

    @Test public void installedAppleCanPublishItsFirstLocalSessionAfterTheAlarmBegins(){
        installedAppleWithoutAnActivity();screenOff();start(pinned());
        assertEquals(WakeAudio.Result.WAITING,s.sound.state);
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        MockTransport.onMediaId=()->selectedSong(player);advance(7500);
        assertSongAudible(player);s.finishAlarm(false);
    }

    @Test public void separateHourAndMinuteEditsKeepBothChangesInTheActualReservation(){
        for(boolean rotate:new boolean[]{false,true}){
            Alarm original=Alarm.fresh();original.hour=7;original.minute=30;assertTrue(Timetable.save(c,original));
            Intent intent=Shadows.shadowOf(Timetable.editor(c,original.id)).getSavedIntent();
            var first=Robolectric.buildActivity(Editor.class,intent).setup();
            first.get().minutes.setValue(45);
            Editor second=openFromWidget(original);second.hours.setValue(9);editorButton(second,"保存").performClick();
            if(rotate){
                first.recreate();
                assertEquals("unchanged hour follows the previously saved alarm",9,first.get().hours.getValue());
            }
            editorButton(first.get(),"保存").performClick();
            Alarm saved=Timetable.load(c,original.id);assertEquals("09:45",saved.time());
            assertEquals(saved.next(Instant.now(),ZoneId.systemDefault()),saved.due);
            assertEquals(saved.due,c.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
            first.pause().stop().destroy();assertTrue(Timetable.delete(c,saved));
        }
    }

    private void reportActiveUsages(int... usages){
        java.util.List<AudioAttributes> configs=new java.util.ArrayList<>();
        for(int usage:usages)configs.add(new AudioAttributes.Builder().setUsage(usage).build());
        Shadows.shadowOf(c.getSystemService(AudioManager.class)).setActivePlaybackConfigurationsFor(configs);
    }

    @Test public void gameAudioAloneCannotRaiseMediaOrPreventFallbackForASilentAppleSession(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        AudioManager audio=c.getSystemService(AudioManager.class);int stream=AudioManager.STREAM_MUSIC;
        audio.setStreamVolume(stream,3,0);
        reportActiveUsages(AudioAttributes.USAGE_GAME);
        MockTransport.onMediaId=()->selectedSong(player);
        start(pinned());advance(3400);
        assertEquals("the game is the only audible player",0,audio.getStreamVolume(stream));
        advance(15000);assertEquals(WakeAudio.Result.TONE,s.sound.state);assertTrue(s.sound.tone.isPlaying());
        assertEquals(3,audio.getStreamVolume(stream));s.finishAlarm(false);
    }

    @Test public void anUnrelatedActiveGameCannotMaskLosingVerifiedAppleOutput(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        reportActiveUsages(AudioAttributes.USAGE_MEDIA,AudioAttributes.USAGE_GAME);
        MockTransport.onMediaId=()->selectedSong(player);
        start(pinned());advance(3500);assertSongAudible(player);
        reportActiveUsages(AudioAttributes.USAGE_GAME);
        advance(5200);assertEquals(WakeAudio.Result.TONE,s.sound.state);assertTrue(s.sound.tone.isPlaying());
        s.finishAlarm(false);
    }

    @Test public void compatibleMediaStartingAfterTheGameOnlyIntervalStillRecoversAppleMusic(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        reportActiveUsages(AudioAttributes.USAGE_GAME);
        MockTransport.onMediaId=()->selectedSong(player);
        start(pinned());advance(2600);
        assertEquals(0,c.getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_MUSIC));
        reportActiveUsages(AudioAttributes.USAGE_GAME,AudioAttributes.USAGE_MEDIA);
        advance(4000);assertSongAudible(player);s.finishAlarm(false);
    }

    @Implements(MediaController.class)
    public static class DetachedAppleController extends MockController{
        static boolean denyPackage;
        @Implementation protected String getPackageName(){
            if(denyPackage)throw new SecurityException("player no longer accessible");
            return AppleMusicRequest.PLAYER;
        }
    }

    @Test @Config(shadows=DetachedAppleController.class)
    public void inaccessibleSessionDuringAFailedAppleRequestCannotSuppressTheLocalAlarm(){
        DetachedAppleController.denyPackage=false;
        screenOff();apple(PlaybackState.STATE_PAUSED);start(pinned());assertTrue(s.sound.requestSent);
        try{
            DetachedAppleController.denyPackage=true;advance(33500);
            assertEquals(WakeAudio.Result.TONE,s.sound.state);assertTrue(s.sound.tone.isPlaying());
            s.finishAlarm(false);assertNull(s.current);advance(900);
        }finally{DetachedAppleController.denyPackage=false;}
    }


    private org.robolectric.shadows.util.DataSource bundledAlarmSource(){
        return org.robolectric.shadows.util.DataSource.toDataSource(c,android.net.Uri.parse(
            "android.resource://"+c.getPackageName()+"/"+R.raw.wake_tone));
    }

    private int generatedAlarmSignals(){return org.robolectric.shadows.ShadowToneGenerator.getPlayedTones().size();}

    @Test @Config(shadows=UnavailableSystemTone.class)
    public void slowBundledAlarmCanFinishPreparingWithoutLeavingTheClockSilent(){
        org.robolectric.shadows.ShadowMediaPlayer.addMediaInfo(bundledAlarmSource(),
            new org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(2000,2600));
        Alarm a=alarm("");a.vibrate=false;Timetable.store(c,a);start(a);
        MediaPlayer preparing=s.sound.tone;
        advance(1700);
        assertTrue("an alarm signal while the decoder is still preparing",generatedAlarmSignals()>0);
        advance(1200);assertSame(preparing,s.sound.tone);assertTrue(preparing.isPlaying());
        int signals=generatedAlarmSignals();advance(3600);assertEquals(signals,generatedAlarmSignals());
        s.finishAlarm(false);
    }

    @Test @Config(shadows=UnavailableSystemTone.class)
    public void unreadableBundledAndSystemAlarmsStillRingAndStopWithoutVibration(){
        org.robolectric.shadows.ShadowMediaPlayer.addException(bundledAlarmSource(),
            new java.io.IOException("bundled decoder unavailable"));
        Alarm a=alarm("");a.vibrate=false;Timetable.store(c,a);start(a);advance(3700);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);
        int signals=generatedAlarmSignals();
        assertTrue("multiple independent alarm-stream signals during the outage",signals>=3);
        s.finishAlarm(false);advance(6500);
        assertEquals(signals,generatedAlarmSignals());assertNull(s.current);
    }

    @Test @Config(shadows=UnavailableSystemTone.class)
    public void appleFallbackWithNoReadableToneStillSignalsAndCancelsOnStop(){
        screenOff();
        org.robolectric.shadows.ShadowMediaPlayer.addException(bundledAlarmSource(),
            new java.io.IOException("decoder service disconnected"));
        Alarm a=alarm("利用できないリスト");a.vibrate=false;Timetable.store(c,a);
        start(a);advance(3000);assertEquals(WakeAudio.Result.TONE,s.sound.state);
        int signals=generatedAlarmSignals();assertTrue(signals>=2);
        s.finishAlarm(false);advance(6000);assertEquals(signals,generatedAlarmSignals());
    }

    @Test @Config(shadows=UnavailableSystemTone.class)
    public void recoveringSnoozeSignalsBeforeItsLastSecondOfDecoderPreparation(){
        org.robolectric.shadows.ShadowMediaPlayer.addMediaInfo(bundledAlarmSource(),
            new org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(2000,5000));
        Alarm a=alarm("");Timetable.cancel(c,a);a.snoozeNumber=3;
        a.ringing=System.currentTimeMillis()-Alarm.SNOOZE_RING+1500;
        a.firedWall=a.ringing;a.soundSince=a.ringing;a.due=0;Timetable.store(c,a);
        s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(new Intent(Reconcile.RESUME_RINGING),0,1);advance(850);
        assertNotNull(s.current);assertTrue("signal before the persisted ring window expires",generatedAlarmSignals()>0);
        s.finishAlarm(false);int signals=generatedAlarmSignals();advance(6000);assertEquals(signals,generatedAlarmSignals());
    }

    @Test public void revokedAppleAccessOnALockedPhoneLeavesTheAudibleLocalAlarmAndRestoresMediaVolume(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        Shadows.shadowOf(c.getSystemService(NotificationManager.class)).setNotificationListenerAccessGranted(
                new ComponentName(c,PlaybackAccess.class),false);
        AudioManager audio=c.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,4,0);audio.setStreamVolume(AudioManager.STREAM_ALARM,0,0);
        screenOff();start(pinned());advance(13500);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);
        assertTrue(s.sound.tone!=null && s.sound.tone.isPlaying());assertTrue(s.sound.bundled);
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_ALARM),audio.getStreamVolume(AudioManager.STREAM_ALARM));
        assertEquals(4,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        assertEquals(PlaybackState.STATE_PAUSED,player.getPlaybackState().getState());
        s.finishAlarm(false);
    }

    @Test public void refusedForegroundHandoffDoesNotSpendAQueuedSnoozesAudibleWindow(){
        start(alarm(""));
        Alarm waiting=alarm("");waiting.snoozeNumber=2;Timetable.store(c,waiting);fire(waiting);
        long token=Timetable.load(c,waiting.id).ringing;
        Shadows.shadowOf(s).setThrowInStartForeground(new ForegroundServiceStartNotAllowedException("background"));
        s.finishAlarm(false);
        assertEquals(Alarm.WAITING_FOR_SPEAKER,Timetable.load(c,waiting.id).soundSince);
        Intent retry=reservedServiceAction("app.hiro.clocknext.RETRY_RESERVATIONS");assertNotNull(retry);
        s.onDestroy();s=null;
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMinutes(4));
        new Reconcile().onReceive(c,retry);
        Intent resume=reservedServiceAction(Reconcile.RESUME_RINGING);assertNotNull(resume);
        s=Robolectric.buildService(RingService.class).create().get();s.onStartCommand(resume,0,3);
        advance(100);
        assertEquals(waiting.id,s.current.id);assertEquals(token,s.current.ringing);assertTrue(s.sound.tone.isPlaying());
        assertTrue(s.current.soundAge(c,System.currentTimeMillis())<1000);
    }

    @Test public void firstSleepingClockNotificationIncludesItsMusicRetryBeforeAudioStarts(){
        Alarm a=pinned();startFromAod(a);
        Notification first=Shadows.shadowOf(s).getLastForegroundNotification();
        assertNotNull(first.fullScreenIntent);
        Intent retry=Shadows.shadowOf(first.actions[first.actions.length-1].actionIntent).getSavedIntent();
        assertEquals(RingService.RETRY_MUSIC,retry.getAction());assertEquals(a.id,retry.getStringExtra("id"));
        assertEquals(s.current.ringing,retry.getLongExtra("stamp",0));assertEquals(RingService.CHANNEL,first.getChannelId());
    }


    @Test public void exactClockDeliveryStillSoundsWhileIdleBeforeFirstUnlockWithNotificationsOff(){
        Reconcile.onOpen(c);screenOff();
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsDeviceIdleMode(true);
        Shadows.shadowOf(c.getSystemService(UserManager.class)).setUserUnlocked(false);
        Shadows.shadowOf(c.getSystemService(NotificationManager.class)).setNotificationsEnabled(false);
        AudioManager audio=c.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_ALARM,0,0);
        Alarm a=pinned();a.vibrate=false;Timetable.store(c,a);
        AlarmManager manager=c.getSystemService(AlarmManager.class);
        Intent delivery=consumeAlarmBooking(manager,a);
        s=Robolectric.buildService(RingService.class).create().get();s.onStartCommand(delivery,0,1);
        advance(1200);
        assertEquals(a.id,s.current.id);assertEquals(WakeAudio.Result.TONE,s.sound.state);
        assertTrue(s.sound.bundled);assertTrue(s.sound.tone.isPlaying());
        assertTrue(audio.getStreamVolume(AudioManager.STREAM_ALARM)>0);
        s.finishAlarm(false);assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_ALARM));
    }


    @Test @Config(shadows=UnavailableSystemTone.class)
    public void aLocalAlarmWhoseVerifiedOutputDisappearsRecoversOnceDespiteStalePlayingState(){
        var service=Shadows.shadowOf(c.getSystemService(AudioManager.class));
        var alarmUsage=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build();
        var game=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).build();
        service.setActivePlaybackConfigurationsFor(java.util.List.of(alarmUsage,game));
        start(alarm(""));advance(2200);MediaPlayer first=s.sound.tone;assertTrue(first.isPlaying());
        service.setActivePlaybackConfigurationsFor(java.util.List.of(game));advance(2600);
        service.setActivePlaybackConfigurationsFor(java.util.Collections.emptyList());advance(900);
        assertSame("a short or inconclusive output report does not restart the tone",first,s.sound.tone);
        assertEquals(0,generatedAlarmSignals());
        service.setActivePlaybackConfigurationsFor(java.util.List.of(alarmUsage,game));advance(3100);
        service.setActivePlaybackConfigurationsFor(java.util.List.of(game));advance(4000);
        assertTrue("the local renderer vanished even though the player claimed PLAYING",generatedAlarmSignals()>0);
        service.setActivePlaybackConfigurationsFor(java.util.Collections.emptyList());advance(4000);
        MediaPlayer recovered=s.sound.tone;assertNotNull(recovered);assertNotSame(first,recovered);assertTrue(recovered.isPlaying());
        int signals=generatedAlarmSignals();advance(6200);assertSame(recovered,s.sound.tone);assertEquals(signals,generatedAlarmSignals());
        s.finishAlarm(false);advance(3000);assertEquals(signals,generatedAlarmSignals());
    }

    @Test public void sameSlotAppleAlarmStillWakesAfterFirstHasLitTheLockscreen(){
        screenOff();Alarm first=pinned(),second=pinned();fire(first);
        assertTrue(s.current.wakeScreen);
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        assertTrue(c.getSystemService(KeyguardManager.class).isKeyguardLocked());
        fire(second);
        assertTrue("both bookings became due together in the dark",Timetable.load(c,second.id).wakeScreen);
        screenOff();s.finishAlarm(true);
        Notification handoff=timerNotice(RingService.NOTICE);
        assertNotNull("queued Apple alarm must request its own wake",handoff.fullScreenIntent);
        Intent open=Shadows.shadowOf(handoff.fullScreenIntent).getSavedIntent();
        assertEquals(second.id,open.getStringExtra("id"));assertEquals(s.current.ringing,open.getLongExtra("stamp",0));
    }
    @Test public void sameSlotAppleHandoffUpdatesItsOwnFocusedScreenWithoutKeyguard(){
        screenOff();Alarm first=pinned(),second=pinned();fire(first);
        allowAlarmScreen();var screen=openRing();
        assertTrue(screen.get().shows(first.id,s.current.ringing));
        try{
            fire(second);
            dragStop(ringFace(screen.get()),0,0,-75,false);
            Intent stop=Shadows.shadowOf(screen.get()).getNextStartedService();
            assertNotNull(stop);assertEquals(Timetable.STOP,stop.getAction());
            s.onStartCommand(stop,0,2);advance(20);
            assertEquals(second.id,s.current.id);assertFalse(screen.get().isFinishing());
            assertTrue(screen.get().shows(second.id,s.current.ringing));
            s.onStartCommand(stop,0,3);assertEquals(second.id,s.current.id);
            assertNotNull("handoff from our own focused wake screen must present the new alarm",
                timerNotice(RingService.NOTICE).fullScreenIntent);
        }finally{screen.pause().stop().destroy();}
    }
    @Test public void separatelyTimedAppleAlarmOnAnAlreadyLitLockscreenKeepsPopup(){
        screenOff();Alarm first=pinned(),second=pinned();Timetable.cancel(c,second);
        second.due=first.due-2399;Timetable.install(c,second);fire(first);
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        fire(second);screenOff();s.finishAlarm(true);
        assertEquals(second.id,s.current.id);assertNull(timerNotice(RingService.NOTICE).fullScreenIntent);
    }
    @Implements(MediaSessionManager.class)
    public static class KeyRouteSessions extends MockSessions{
        static MediaSession.Token handset;
        @Implementation protected MediaSession.Token getMediaKeyEventSession(){return handset;}
    }

    private void nextLockedAlarmFindsHandsetKeyRoute(boolean onlyCastListed){
        KeyRouteSessions.handset=null;NotificationPlayer.owner=AppleMusicRequest.PLAYER;
        try{
            screenOff();
            MediaController first=apple(PlaybackState.STATE_PAUSED);
            MockTransport.onMediaId=()->selectedSong(first);
            Alarm morning=pinned();start(morning);advance(3500);assertSongAudible(first);
            s.finishAlarm(false);setState(first,PlaybackState.STATE_PAUSED);
            assertEquals(1,Timetable.load(c,morning.id).snoozeNumber);
            MediaController old=onlyCastListed?castPlayer():first;
            MediaController key=apple(PlaybackState.STATE_PAUSED);
            var manager=Shadows.shadowOf(c.getSystemService(MediaSessionManager.class));
            manager.clearControllers();manager.addController(old);
            KeyRouteSessions.handset=key.getSessionToken();
            Alarm next=alarm("次の曲");next.choice=new MusicChoice("次の曲","",java.util.List.of(
                    new MusicChoice.Track("next-song","次の曲","別の歌手")));Timetable.store(c,next);
            MockTransport.onMediaId=()->{
                MediaController target=s.sound.controller;
                if(target!=null && KeyRouteSessions.handset.equals(target.getSessionToken())){
                    assertEquals("next-song",MockTransport.lastId);
                    assertEquals(0,c.getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_MUSIC));
                    meta(target,"next-song","次の曲","別の歌手");setState(target,PlaybackState.STATE_PLAYING);
                }
            };
            start(next);advance(12500);
            assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
            assertEquals(key.getSessionToken(),s.sound.owned.getSessionToken());
            assertEquals("next-song",s.sound.owned.getMetadata().getString(MediaMetadata.METADATA_KEY_MEDIA_ID));
            AudioManager audio=c.getSystemService(AudioManager.class);
            assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),audio.getStreamVolume(AudioManager.STREAM_MUSIC));
            assertEquals(onlyCastListed?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED,AppleSessions.state(old));
            s.finishAlarm(false);
        }finally{KeyRouteSessions.handset=null;NotificationPlayer.owner=null;}
    }

    @Test @Config(shadows={KeyRouteSessions.class,NotificationPlayer.class})
    public void staleControllerFromSnoozedAlarmCannotHideTheNextHandsetMediaKeySession(){
        nextLockedAlarmFindsHandsetKeyRoute(false);
    }

    @Test @Config(shadows={KeyRouteSessions.class,NotificationPlayer.class})
    public void castOnlyActiveListCannotHideNextLockedAlarmsHandsetMediaKeySession(){
        nextLockedAlarmFindsHandsetKeyRoute(true);
    }
    private void deliverScreenOffClock(Alarm booked,int round) throws PendingIntent.CanceledException{
        AlarmManager manager=c.getSystemService(AlarmManager.class);
        assertEquals(booked.due,manager.getNextAlarmClock().getTriggerTime());
        for(var reservation:Shadows.shadowOf(manager).getScheduledAlarms()){
            PendingIntent operation=reservation.operation;
            Intent original=Shadows.shadowOf(operation).getSavedIntent();
            if(!Timetable.FIRE.equals(original.getAction()) || !booked.id.equals(original.getStringExtra("id")))continue;
            assertEquals(booked.due,reservation.getTriggerAtMs());
            assertEquals(booked.due,original.getLongExtra("stamp",0));
            assertTrue(operation.isForegroundService());
            operation.send();
            manager.cancel(operation);
            Intent delivered=Shadows.shadowOf((Application)c).getNextStartedService();
            assertNotNull(delivered);assertTrue(original.filterEquals(delivered));
            if(s==null)s=Robolectric.buildService(RingService.class).create().get();
            s.onStartCommand(delivered,0,round+1);return;
        }
        fail("no exact alarm delivery for occurrence "+round);
    }

    private enum ScreenOffChain { WARM, COLD, UNANSWERED }

    private void verifyScreenOffAppleChain(ScreenOffChain mode) throws PendingIntent.CanceledException{
        boolean recreate=mode==ScreenOffChain.COLD;
        boolean unanswered=mode==ScreenOffChain.UNANSWERED;
        android.provider.Settings.Global.putInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,3);
        AlarmNotificationManager.fullscreen=true;
        Shadows.shadowOf(c.getSystemService(NotificationManager.class)).setNotificationsEnabled(true);
        c.getSystemService(NotificationManager.class).setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL);
        android.view.Display display=c.getSystemService(android.hardware.display.DisplayManager.class)
            .getDisplay(android.view.Display.DEFAULT_DISPLAY);
        var app=Shadows.shadowOf((Application)c);
        var manager=Shadows.shadowOf(c.getSystemService(MediaSessionManager.class));
        AudioManager audio=c.getSystemService(AudioManager.class);audio.setStreamVolume(AudioManager.STREAM_MUSIC,2,0);
        Alarm alarm=alarm("朝の曲");alarm.days=0;
        alarm.choice=new MusicChoice(alarm.playlist,"",java.util.List.of(new MusicChoice.Track("track1","朝の曲","A")));
        Timetable.store(c,alarm);
        MediaController warm=recreate?null:apple(PlaybackState.STATE_PAUSED);
        long previousStamp=0;
        int[] selections={0};
        assertEquals(10,Alarm.SNOOZE_LIMIT);
        for(int round=0;round<=Alarm.SNOOZE_LIMIT;round++){
            screenOff();Shadows.shadowOf(display).setState(android.view.Display.STATE_OFF);
            c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));advance(5);
            assertTrue(AlarmScreenWake.asleep(c));
            MediaController player=recreate?apple(PlaybackState.STATE_PAUSED):warm;
            setState(player,PlaybackState.STATE_PAUSED);meta(player,"foreign","前の曲","B");
            if(recreate)manager.clearControllers();
            MockTransport.onMediaId=()->{
                assertEquals(0,MockTransport.volumeAtDispatch);
                assertEquals("track1",MockTransport.lastId);
                assertSame(player,s.sound.controller);
                selections[0]++;selectedSong(player);
            };
            Alarm booked=Timetable.load(c,alarm.id);
            long deliveryElapsed=SystemClock.elapsedRealtime();
            deliverScreenOffClock(booked,round);
            long maxLateness=Math.max(0,System.currentTimeMillis()-booked.due);
            assertEquals(round,s.current.snoozeNumber);
            long stamp=s.current.ringing;
            assertTrue("fresh occurrence "+round,stamp>previousStamp);previousStamp=stamp;
            if(recreate && (round==5 || round==10)){
                // Recreate after FIRE persisted this occurrence, before sound or SystemUI ran.
                s.onDestroy();s=Robolectric.buildService(RingService.class).create().get();
                s.onStartCommand(null,0,round+2);
                assertEquals(stamp,s.current.ringing);
            }
            assertTrue(Timetable.load(c,alarm.id).wakeScreen);assertTrue(s.lock.isHeld());
            Notification posted=Shadows.shadowOf(s).getLastForegroundNotification();
            assertEquals(Notification.CATEGORY_ALARM,posted.category);
            assertEquals(0,posted.flags & Notification.FLAG_ONLY_ALERT_ONCE);
            assertNotNull(posted.fullScreenIntent);assertTrue(posted.fullScreenIntent.isActivity());
            posted.fullScreenIntent.send();
            Intent launched=app.getNextStartedActivity();assertNotNull(launched);
            assertEquals(new ComponentName(c,RingActivity.class),launched.getComponent());
            assertEquals(alarm.id,launched.getStringExtra("id"));assertEquals(stamp,launched.getLongExtra("stamp",0));
            var screen=Robolectric.buildActivity(RingActivity.class,launched).setup();
            var ring=screen.get();assertTrue(ring.shows(alarm.id,stamp));assertFalse(ring.isFinishing());
            assertTrue(Shadows.shadowOf(ring).getTurnScreenOn());assertTrue(Shadows.shadowOf(ring).getShowWhenLocked());
            assertTrue((ring.getWindow().getAttributes().flags & android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)!=0);
            // Simulate SystemUI responding only after the occurrence's real display-on request.
            Shadows.shadowOf(display).setState(android.view.Display.STATE_ON);
            Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
            Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsDeviceIdleMode(false);
            c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));screen.windowFocusChanged(true);
            if(recreate){
                advance(650);assertFalse(s.sound.requestSent);manager.addController(player);
            }
            advance(3900);
            assertSongAudible(player);assertEquals(round+1,selections[0]);
            assertEquals("track1",player.getMetadata().getString(MediaMetadata.METADATA_KEY_MEDIA_ID));
            var stops=new java.util.ArrayList<android.view.View>();
            ring.getWindow().getDecorView().findViewsWithText(stops,"アラームを停止",android.view.View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
            assertEquals(1,stops.size());assertTrue(stops.get(0).isShown());
            PendingIntent snooze=null;
            for(Notification.Action action:posted.actions){
                if(Timetable.SNOOZE.equals(Shadows.shadowOf(action.actionIntent).getSavedIntent().getAction()))snooze=action.actionIntent;
            }
            boolean finalRound=round==Alarm.SNOOZE_LIMIT;
            if(finalRound)assertNull(snooze);else assertNotNull("snooze action "+round,snooze);
            int pauses=MockTransport.pauses;
            long wall;
            long interval=Alarm.SNOOZE_INTERVAL;
            long endedAt;
            if(unanswered){
                long length=round==0?15*60_000L:3*60_000L;
                long deadline=s.current.soundDeadline;
                assertEquals(length,s.current.ringDuration());
                assertTrue("full ring window "+round,deadline>=deliveryElapsed+length-(round==0?0:maxLateness) &&
                        deadline<=deliveryElapsed+length);
                // Frames can drain other due callbacks and advance Robolectric's uptime.
                // Sample the playing state in the last 64 ms, then deliver the timeout across a frame.
                org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(deadline-SystemClock.elapsedRealtime()-64));
                advance(0);
                long beforeEnd=SystemClock.elapsedRealtime();
                assertTrue("running before the cutoff",beforeEnd>=deadline-64 && beforeEnd<deadline);
                assertTrue(RingService.active(alarm.id,stamp));assertSongAudible(player);
                assertFalse(ring.isFinishing());wall=System.currentTimeMillis();
                advance((int)(deadline-beforeEnd));advance(32);
                assertFalse("timeout must release this occurrence "+round,RingService.active(alarm.id,stamp));
                endedAt=deadline;
                if(round>0)interval=2*60_000L;
            }else{
                if(finalRound)assertTrue(stops.get(0).performClick());else snooze.send();
                Intent control=app.getNextStartedService();assertNotNull(control);
                assertEquals(finalRound?Timetable.STOP:Timetable.SNOOZE,control.getAction());
                assertEquals(stamp,control.getLongExtra("stamp",0));assertEquals(alarm.id,control.getStringExtra("id"));
                wall=System.currentTimeMillis();endedAt=SystemClock.elapsedRealtime();
                s.onStartCommand(control,0,round+1);
            }
            advance(10);
            assertEquals(pauses+1,MockTransport.pauses);assertNull(s.current);assertTrue(ring.isFinishing());
            assertEquals(2,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
            screen.pause().stop().destroy();
            if(recreate){s.onDestroy();s=null;}
            Alarm next=Timetable.load(c,alarm.id);assertEquals(0,next.ringing);
            if(finalRound){
                assertFalse(next.enabled);assertEquals(0,next.due);assertEquals(0,next.snoozeDeadline);
                advance((int)Alarm.SNOOZE_INTERVAL+1);
                assertNull(c.getSystemService(AlarmManager.class).getNextAlarmClock());
                assertNull(app.getNextStartedActivity());assertNull(app.getNextStartedService());
            }else{
                assertEquals(round+1,next.snoozeNumber);
                long wallAfter=System.currentTimeMillis();
                long frameAllowance=unanswered?64:0;
                assertTrue("wall booking after occurrence "+round,next.due>=wall+interval-frameAllowance && next.due<=wallAfter+interval);
                assertTrue("elapsed booking after occurrence "+round,
                        Math.abs(next.snoozeDeadline-endedAt-interval)<=wallAfter-wall+frameAllowance+1);
                assertEquals(next.due,c.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
                // Robolectric's elapsed clock advances independently of the JVM wall clock.
                org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(next.snoozeDeadline-SystemClock.elapsedRealtime()));
                new Reconcile().onReceive(c,new Intent(Intent.ACTION_TIME_CHANGED));
            }
        }
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void screenOffClockWakesAndPlaysOneRegisteredSongAcrossAllTenRequestedSnoozes() throws Exception{
        verifyScreenOffAppleChain(ScreenOffChain.WARM);
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void recreatedServiceAndColdApplePlayerStillWakeAndRingTheEntireTenSnoozeChain() throws Exception{
        verifyScreenOffAppleChain(ScreenOffChain.COLD);
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void unansweredScreenOffAppleAlarmWakesForFifteenThenTenThreeMinuteRings() throws Exception{
        verifyScreenOffAppleChain(ScreenOffChain.UNANSWERED);
    }
    @Test @Config(shadows={AlarmNotificationManager.class,HandoffPause.class})
    public void twoLockedAppleAlarmsDeliverTheirOwnWakeScreenAndSongOnAllTenSnoozes() throws Exception {
        grantAlarmPresentation();
        android.provider.Settings.Global.putInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,8);
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        HandoffPause.first=player.getTransportControls();HandoffPause.firstPauses=0;
        HandoffPause.onFirstPause=()->setState(player,PlaybackState.STATE_PAUSED);
        MusicChoice.Track[] songs={new MusicChoice.Track("a-song","朝の光","Singer A"),
            new MusicChoice.Track("b-song","海の音","Singer B")};
        int[] requests={0,0};
        long slot=System.currentTimeMillis()/60000*60000;
        Alarm[] alarms=new Alarm[2];
        for(int i=0;i<2;i++){
            Alarm a=new Alarm("two-locked-"+i);
            ZonedDateTime at=Instant.ofEpochMilli(slot).atZone(ZoneId.systemDefault());
            a.hour=at.getHour();a.minute=at.getMinute();a.due=slot;a.playlist=songs[i].title;
            a.choice=new MusicChoice(a.playlist,"",java.util.List.of(songs[i]));
            Timetable.install(c,a);alarms[i]=a;
            assertEquals(songs[i].id,Timetable.load(c,a.id).choice.tracks.get(0).id);
        }
        MockTransport.onMediaId=()->{
            int index=songs[0].id.equals(MockTransport.lastId)?0:1;
            MusicChoice.Track requested=songs[index];
            assertEquals(requested.id,MockTransport.lastId);
            assertEquals(0,MockTransport.volumeAtDispatch);
            requests[index]++;
            meta(player,requested.id,requested.title,requested.artist);setState(player,PlaybackState.STATE_PLAYING);
        };
        AlarmManager manager=c.getSystemService(AlarmManager.class);
        var display=c.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(android.view.Display.DEFAULT_DISPLAY);
        var power=Shadows.shadowOf(c.getSystemService(PowerManager.class));
        s=Robolectric.buildService(RingService.class).create().get();
        java.util.Set<android.net.Uri> screens=new java.util.HashSet<>();
        java.util.Set<android.net.Uri> controls=new java.util.HashSet<>();
        for(int n=0;n<=Alarm.SNOOZE_LIMIT;n++){
            String round="initial/snooze "+n;
            screenOff();Shadows.shadowOf(display).setState(android.view.Display.STATE_OFF);
            if(n>0){
                long later=Math.max(Timetable.load(c,alarms[0].id).snoozeDeadline,Timetable.load(c,alarms[1].id).snoozeDeadline);
                assertTrue(round,later>SystemClock.elapsedRealtime());
                org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(later-SystemClock.elapsedRealtime()));
                // Android elapsed time is virtual in this test, while the JVM wall clock stays live.
                // Deliver the real system clock-change receiver before consuming its new RTC bookings.
                new Reconcile().onReceive(c,new Intent(Intent.ACTION_TIME_CHANGED));
            }
            int first=n%2,second=1-first;
            int[] before=requests.clone();
            assertEquals(round,2,Shadows.shadowOf(manager).getScheduledAlarms().size());
            for(int index:new int[]{first,second}){
                Alarm booked=Timetable.load(c,alarms[index].id);
                assertEquals(round,n,booked.snoozeNumber);
                if(n==0)assertEquals(slot,booked.due);
                assertFalse(c.getSystemService(PowerManager.class).isInteractive());
                assertTrue(c.getSystemService(KeyguardManager.class).isKeyguardLocked());
                sendBookedClock(manager,booked);
            }
            assertEquals(round,alarms[first].id,s.current.id);
            assertEquals(round,Alarm.WAITING_FOR_SPEAKER,Timetable.load(c,alarms[second].id).soundSince);
            assertTrue(round,Shadows.shadowOf(manager).getScheduledAlarms().isEmpty());
            for(int index:new int[]{first,second}){
                String at=round+" "+alarms[index].id;
                assertEquals(at,alarms[index].id,s.current.id);assertEquals(at,n,s.current.snoozeNumber);
                assertTrue(at,s.current.wakeScreen);assertTrue(at,s.lock!=null && s.lock.isHeld());
                Notification notice=Shadows.shadowOf(s).getLastForegroundNotification();
                assertEquals(at,Notification.CATEGORY_ALARM,notice.category);assertNotNull(at,notice.fullScreenIntent);
                assertTrue(at,notice.fullScreenIntent.isImmutable());
                notice.fullScreenIntent.send();
                Intent wake=Shadows.shadowOf(s).getNextStartedActivity();
                assertNotNull(at,wake);assertEquals(at,RingActivity.class.getName(),wake.getComponent().getClassName());
                assertEquals(at,alarms[index].id,wake.getStringExtra("id"));assertEquals(at,s.current.ringing,wake.getLongExtra("stamp",0));
                assertTrue(at,screens.add(wake.getData()));
                var page=Robolectric.buildActivity(RingActivity.class,wake).setup();page.windowFocusChanged(true);
                assertTrue(at,page.get().shows(s.current.id,s.current.ringing));
                int flags=android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON|android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED;
                assertEquals(at,flags,page.get().getWindow().getAttributes().flags & flags);
                // Simulate SystemUI honoring the full-screen request while keyguard remains locked.
                power.setIsInteractive(true);Shadows.shadowOf(display).setState(android.view.Display.STATE_ON);
                c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));advance(4200);
                assertSongAudible(player);assertTrue(at,requests[index]>before[index]);
                if(index==first)assertEquals(at,before[second],requests[second]);
                assertEquals(at,songs[index].id,player.getMetadata().getString(MediaMetadata.METADATA_KEY_MEDIA_ID));
                assertEquals(at,PlaybackState.STATE_PLAYING,player.getPlaybackState().getState());
                int pauses=HandoffPause.firstPauses;
                boolean snooze=n<Alarm.SNOOZE_LIMIT && index==second;
                if(snooze){
                    assertEquals(at,"5分スヌーズ",notice.actions[0].title.toString());
                    notice.actions[0].actionIntent.send();
                }else{
                    dragStop(ringFace(page.get()),0,0,-85,false);
                    boolean sameSlotWaiting=index==first && Timetable.load(c,alarms[second].id).firedAt()==s.current.firedAt();
                    assertEquals(at,!sameSlotWaiting,page.get().isFinishing());
                }
                Intent command=Shadows.shadowOf(page.get()).getNextStartedService();
                assertNotNull(at,command);assertEquals(at,snooze?Timetable.SNOOZE:Timetable.STOP,command.getAction());
                assertEquals(at,s.current.id,command.getStringExtra("id"));assertEquals(at,s.current.ringing,command.getLongExtra("stamp",0));
                assertTrue(at,controls.add(command.getData()));
                page.pause().stop().destroy();
                screenOff();Shadows.shadowOf(display).setState(android.view.Display.STATE_OFF);
                c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
                long since=System.currentTimeMillis();
                s.onStartCommand(command,0,1);
                assertEquals(at,pauses+1,HandoffPause.firstPauses);
                Alarm stopped=Timetable.load(c,alarms[index].id);
                assertEquals(at,0,stopped.ringing);
                if(n<Alarm.SNOOZE_LIMIT){
                    assertEquals(at,n+1,stopped.snoozeNumber);assertTrue(at,stopped.enabled);
                    assertTrue(at,stopped.due>=since+Alarm.SNOOZE_INTERVAL && stopped.due<=System.currentTimeMillis()+Alarm.SNOOZE_INTERVAL);
                }else{assertFalse(at,stopped.enabled);assertEquals(at,0,stopped.due);}
            }
            assertNull(round,s.current);
            java.util.Set<String> nextIds=new java.util.HashSet<>();
            for(var reservation:Shadows.shadowOf(manager).getScheduledAlarms()){
                Intent event=Shadows.shadowOf(reservation.operation).getSavedIntent();
                assertEquals(round,Timetable.FIRE,event.getAction());String id=event.getStringExtra("id");
                assertTrue(round,nextIds.add(id));Alarm next=Timetable.load(c,id);
                assertNotNull(round,next);assertEquals(round,next.due,event.getLongExtra("stamp",0));
                assertEquals(round,next.due,reservation.getAlarmClockInfo().getTriggerTime());
                assertEquals(round,next.due,reservation.getTriggerAtMs());
            }
            assertEquals(round,n<Alarm.SNOOZE_LIMIT?java.util.Set.of(alarms[0].id,alarms[1].id):java.util.Set.of(),nextIds);
        }
        assertEquals(22,screens.size());assertEquals(22,controls.size());assertNull(manager.getNextAlarmClock());
    }

    private void sendBookedClock(AlarmManager manager,Alarm alarm) throws PendingIntent.CanceledException {
        for(var booking:Shadows.shadowOf(manager).getScheduledAlarms()){
            Intent stored=Shadows.shadowOf(booking.operation).getSavedIntent();
            if(!alarm.id.equals(stored.getStringExtra("id")))continue;
            assertEquals(alarm.due,booking.getTriggerAtMs());assertEquals(alarm.due,booking.getAlarmClockInfo().getTriggerTime());
            assertTrue(booking.operation.isForegroundService());
            manager.cancel(booking.operation);booking.operation.send();
            Intent delivered=Shadows.shadowOf(s).getNextStartedService();
            assertNotNull(delivered);assertEquals(RingService.class.getName(),delivered.getComponent().getClassName());
            assertEquals(Timetable.FIRE,delivered.getAction());assertEquals(alarm.id,delivered.getStringExtra("id"));
            assertEquals(alarm.due,delivered.getLongExtra("stamp",0));
            s.onStartCommand(delivered,0,1);return;
        }
        fail("Missing Android booking "+alarm.id+" "+alarm.due);
    }
    @Test @Config(shadows=AlarmNotificationManager.class)
    public void firstUnlockBetweenTwoDarkRingsRestoresTheRegisteredSongOnTheNextSnooze() throws Exception{
        screenOff();Alarm alarm=pinned();
        alarm.choice=new MusicChoice("朝","",java.util.List.of(myList().tracks.get(0)));Timetable.store(c,alarm);
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        android.provider.Settings.Global.putInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,3);
        var user=Shadows.shadowOf(c.getSystemService(UserManager.class));
        user.setUserUnlocked(false);deliverScreenOffClock(alarm,0);advance(200);
        assertNotNull(timerNotice(RingService.NOTICE).fullScreenIntent);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);assertTrue(s.sound.bundled && s.sound.tone.isPlaying());
        assertEquals(0,MockTransport.searches);assertNull(MockTransport.lastId);
        s.finishAlarm(true);long due=Timetable.load(c,alarm.id).snoozeDeadline;
        user.setUserUnlocked(true);new Reconcile().onReceive(c,new Intent(Intent.ACTION_BOOT_COMPLETED));
        long afterUnlock=Timetable.load(c,alarm.id).snoozeDeadline;
        assertTrue(Math.abs(afterUnlock-due)<1000);
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(afterUnlock-SystemClock.elapsedRealtime()));
        new Reconcile().onReceive(c,new Intent(Intent.ACTION_TIME_CHANGED));
        screenOff();MockTransport.onMediaId=()->selectedSong(player);
        deliverScreenOffClock(Timetable.load(c,alarm.id),1);
        assertEquals(1,s.current.snoozeNumber);assertNotNull(timerNotice(RingService.NOTICE).fullScreenIntent);
        advance(4100);assertSongAudible(player);assertEquals("track1",MockTransport.lastId);
    }

    private Intent sendFullScreenNotice(PendingIntent fullScreen) throws PendingIntent.CanceledException{
        assertNotNull(fullScreen);assertTrue(fullScreen.isActivity());assertTrue(fullScreen.isImmutable());
        fullScreen.send();
        Intent launched=Shadows.shadowOf((Application)c).getNextStartedActivity();
        assertNotNull(launched);assertEquals(RingActivity.class.getName(),launched.getComponent().getClassName());
        return launched;
    }

    @Test public void repeatedAppleFullScreenDeliveryKeepsAnInProgressStopSwipe() throws Exception{
        screenOff();start(pinned());Notification notice=Shadows.shadowOf(s).getLastForegroundNotification();
        var screen=Robolectric.buildActivity(RingActivity.class,sendFullScreenNotice(notice.fullScreenIntent)).setup();
        screen.windowFocusChanged(true);
        android.view.View face=ringFace(screen.get());
        dragStop(face,0,0,0,false);
        var matches=new java.util.ArrayList<android.view.View>();
        face.findViewsWithText(matches,"アラームを停止",android.view.View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        android.view.View stop=matches.get(0);
        float x=stop.getWidth()/2f,y=stop.getHeight()/2f;
        long down=SystemClock.uptimeMillis();
        android.view.MotionEvent event=android.view.MotionEvent.obtain(down,down,android.view.MotionEvent.ACTION_DOWN,x,y,0);
        stop.dispatchTouchEvent(event);event.recycle();assertTrue(stop.isPressed());
        screen.newIntent(sendFullScreenNotice(notice.fullScreenIntent));
        matches.clear();ringFace(screen.get()).findViewsWithText(matches,"アラームを停止",android.view.View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        android.view.View displayed=matches.get(0);
        float up=y-100*displayed.getResources().getDisplayMetrics().density;
        for(int action:new int[]{android.view.MotionEvent.ACTION_MOVE,android.view.MotionEvent.ACTION_UP}){
            event=android.view.MotionEvent.obtain(down,down+35,action,x,up,0);displayed.dispatchTouchEvent(event);event.recycle();
        }
        Intent command=Shadows.shadowOf(screen.get()).getNextStartedService();
        assertNotNull("a duplicate full-screen delivery must preserve the current stop gesture",command);
        assertEquals(Timetable.STOP,command.getAction());assertEquals(s.current.ringing,command.getLongExtra("stamp",0));
        s.onStartCommand(command,0,2);assertNull(s.current);screen.pause().stop().destroy();
    }

    @Test public void delayedFullScreenSnoozeAfterServiceDeathCannotShowExpiredControls() throws Exception{
        screenOff();Alarm a=pinned();a.snoozeNumber=2;Timetable.store(c,a);start(a);
        PendingIntent full=Shadows.shadowOf(s).getLastForegroundNotification().fullScreenIntent;
        long stamp=s.current.ringing;s.onDestroy();s=null;
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(Alarm.SNOOZE_RING+1000));
        assertEquals(stamp,Timetable.load(c,a.id).ringing);
        var screen=Robolectric.buildActivity(RingActivity.class,sendFullScreenNotice(full)).create();
        assertTrue("this delayed system launch no longer has an audible occurrence",screen.get().isFinishing());
        assertNull(screen.get().id);screen.destroy();
    }

    @Test public void previousFullScreenIntentCannotCloseNewerSnoozeWhileServiceIsRestoring() throws Exception{
        screenOff();Alarm a=pinned();start(a);
        PendingIntent first=Shadows.shadowOf(s).getLastForegroundNotification().fullScreenIntent;
        long original=s.current.ringing;
        s.finishAlarm(true);
        Alarm next=Timetable.load(c,a.id);
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(next.snoozeDeadline-SystemClock.elapsedRealtime()));
        assertTrue(Timetable.reconcileAlarm(c,next,Intent.ACTION_TIME_CHANGED,System.currentTimeMillis()));
        fire(Timetable.load(c,a.id));assertEquals(1,s.current.snoozeNumber);assertNotEquals(original,s.current.ringing);
        long stamp=s.current.ringing;
        var screen=Robolectric.buildActivity(RingActivity.class,sendFullScreenNotice(Shadows.shadowOf(s).getLastForegroundNotification().fullScreenIntent)).setup();
        screen.windowFocusChanged(true);
        s.onDestroy();s=null;
        screen.newIntent(sendFullScreenNotice(first));
        assertFalse("the current snooze is still recoverable while its service is being recreated",screen.get().isFinishing());
        assertTrue(screen.get().shows(a.id,stamp));
        screen.pause().stop().destroy();
    }

    @Test public void sleepingColdAlarmTriesApplesReceiverWhenTheSystemPlayKeyIsIgnored(){
        screenOff();MediaController player=dormantAppleWithReceiver();MockSessions.keyTarget=AppleMusicRequest.PLAYER;
        Alarm a=pinned();a.snoozeNumber=4;Timetable.store(c,a);
        AudioManager audio=c.getSystemService(AudioManager.class);audio.setStreamVolume(AudioManager.STREAM_MUSIC,4,0);
        start(a);advance(1800);
        assertEquals(2,Shadows.shadowOf(audio).getDispatchedMediaKeyEvents().size());assertTrue(appleButtons().isEmpty());
        advance(3300);
        var buttons=appleButtons();assertEquals("retry directed to Apple's declared receiver",2,buttons.size());
        for(Intent i:buttons){
            assertEquals(new ComponentName(AppleMusicRequest.PLAYER,"test.PlayerButton"),i.getComponent());
            assertEquals(android.view.KeyEvent.KEYCODE_MEDIA_PLAY,
                i.getParcelableExtra(Intent.EXTRA_KEY_EVENT,android.view.KeyEvent.class).getKeyCode());
        }
        assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        MockTransport.onMediaId=()->selectedSong(player);
        Shadows.shadowOf(c.getSystemService(MediaSessionManager.class)).addController(player);
        advance(3400);assertSongAudible(player);assertEquals(2,appleButtons().size());
        s.finishAlarm(false);assertEquals(4,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }

    @Test public void aConfirmedSleepingAlarmRecoversItsOwnTrackWhenThePlayerPausesOrStops(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        for(int idle:new int[]{PlaybackState.STATE_PAUSED,PlaybackState.STATE_STOPPED}){
            Alarm a=pinned();a.snoozeNumber=6;Timetable.store(c,a);
            MockTransport.onMediaId=()->selectedSong(player);
            start(a);advance(3300);assertSongAudible(player);
            setState(player,idle);
            MockTransport.onMediaId=()->{
                assertEquals("track1",MockTransport.lastId);assertEquals(0,MockTransport.volumeAtDispatch);selectedSong(player);
            };
            advance(5500);assertEquals("track1",MockTransport.lastId);assertSongAudible(player);
            assertNull(Shadows.shadowOf(s).getNextStartedActivity());
            s.finishAlarm(false);setState(player,PlaybackState.STATE_PAUSED);
        }
    }

    @Test @Config(shadows=HandoffPause.class)
    public void confirmedMusicActuallyPausesAcrossAllTenScheduledSnoozesWhenFirstPauseIsLost(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        HandoffPause.first=player.getTransportControls();
        HandoffPause.onFirstPause=()->{if(HandoffPause.firstPauses>=2)setState(player,PlaybackState.STATE_PAUSED);};
        MockTransport.onMediaId=()->selectedSong(player);
        Alarm a=pinned();a.days=0;Timetable.store(c,a);
        AlarmManager bookings=c.getSystemService(AlarmManager.class);
        s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(consumeAlarmBooking(bookings,a),0,1);
        for(int n=0;n<=Alarm.SNOOZE_LIMIT;n++){
            advance(4500);assertSongAudible(player);assertEquals(n,s.current.snoozeNumber);
            HandoffPause.firstPauses=0;
            s.finishAlarm(false);advance(1900);assertNull(s.current);
            assertEquals("the registered song kept playing between rings "+n,PlaybackState.STATE_PAUSED,AppleSessions.state(player));
            assertEquals(2,HandoffPause.firstPauses);
            Alarm next=Timetable.load(c,a.id);
            if(n==Alarm.SNOOZE_LIMIT){assertFalse(next.enabled);break;}
            assertEquals(n+1,next.snoozeNumber);
            org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(next.snoozeDeadline-SystemClock.elapsedRealtime()));
            Timetable.reconcileAlarm(c,next,Intent.ACTION_TIME_CHANGED,System.currentTimeMillis());
            s.onStartCommand(consumeAlarmBooking(bookings,Timetable.load(c,a.id)),0,2);
        }
    }

    @Test public void aResponsiveSystemWakeNeedsNoSecondReceiverCommand(){
        screenOff();MediaController player=dormantAppleWithReceiver();MockSessions.keyTarget=AppleMusicRequest.PLAYER;
        start(pinned());advance(1700);assertTrue(appleButtons().isEmpty());
        MockTransport.onMediaId=()->selectedSong(player);
        Shadows.shadowOf(c.getSystemService(MediaSessionManager.class)).addController(player);
        advance(6200);assertSongAudible(player);assertTrue(appleButtons().isEmpty());s.finishAlarm(false);
    }

    @Test public void anIdleAppleRendererCannotDelayTheLocalToneOrTakeOverOtherMedia(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        var audio=Shadows.shadowOf(c.getSystemService(AudioManager.class));
        for(boolean busy:new boolean[]{false,true}){
            MockTransport.onMediaId=()->selectedSong(player);start(pinned());advance(3200);assertSongAudible(player);
            setState(player,PlaybackState.STATE_PAUSED);audio.setIsMusicActive(busy);MockTransport.onMediaId=null;
            advance(5200);assertEquals(WakeAudio.Result.TONE,s.sound.state);assertTrue(s.sound.tone.isPlaying());
            assertEquals(busy?"list-exact":"track1",MockTransport.lastId);
            s.finishAlarm(false);setState(player,PlaybackState.STATE_PAUSED);
        }
    }

    @Test @Config(shadows=HandoffPause.class)
    public void pauseConfirmationLeavesALaterUserPlaybackOrNewAlarmAlone(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        HandoffPause.first=player.getTransportControls();HandoffPause.onFirstPause=null;HandoffPause.firstPauses=0;
        MockTransport.onMediaId=()->selectedSong(player);
        start(pinned());advance(3300);assertSongAudible(player);s.finishAlarm(false);
        int pauses=HandoffPause.firstPauses;advance(120);
        selectedSong(player);advance(2000);assertEquals("new playback anchor",pauses,HandoffPause.firstPauses);
        start(pinned());advance(3300);assertSongAudible(player);s.finishAlarm(false);
        pauses=HandoffPause.firstPauses;
        start(pinned());advance(3300);assertSongAudible(player);assertEquals("new alarm owns this player",pauses,HandoffPause.firstPauses);
        s.finishAlarm(false);
    }

    private MediaController dormantAppleWithBothButtonEndpoints(){
        MediaController player=dormantAppleWithReceiver();MockSessions.keyTarget=AppleMusicRequest.PLAYER;
        ResolveInfo info=new ResolveInfo();info.serviceInfo=new ServiceInfo();
        info.serviceInfo.applicationInfo=new ApplicationInfo();info.serviceInfo.applicationInfo.packageName=AppleMusicRequest.PLAYER;
        info.serviceInfo.name="test.ButtonService";info.serviceInfo.packageName=AppleMusicRequest.PLAYER;
        info.serviceInfo.enabled=true;info.serviceInfo.exported=true;
        org.robolectric.util.ReflectionHelpers.setField(info.serviceInfo,"mForegroundServiceType",ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        Shadows.shadowOf(c.getPackageManager()).addResolveInfoForIntent(new Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(AppleMusicRequest.PLAYER),info);
        return player;
    }

    @Test public void coldAppleCanRecoverViaItsReceiverAfterBothKeyAndServiceWereIgnored(){
        screenOff();MediaController player=dormantAppleWithBothButtonEndpoints();start(pinned());advance(4000);
        assertNotNull(s.sound.coldService);assertTrue(appleButtons().isEmpty());
        assertEquals(2,Shadows.shadowOf(c.getSystemService(AudioManager.class)).getDispatchedMediaKeyEvents().size());
        advance(2600);assertEquals("one receiver wake after the service had time to respond",2,appleButtons().size());
        assertEquals(android.view.KeyEvent.KEYCODE_MEDIA_PLAY,appleButtons().get(0)
            .getParcelableExtra(Intent.EXTRA_KEY_EVENT,android.view.KeyEvent.class).getKeyCode());
        assertEquals(0,c.getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_MUSIC));
        MockTransport.onMediaId=()->selectedSong(player);
        Shadows.shadowOf(c.getSystemService(MediaSessionManager.class)).addController(player);
        advance(4600);assertSongAudible(player);assertEquals(2,appleButtons().size());
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());s.finishAlarm(false);
    }

    @Test public void stoppingBothPendingAppleWakeRoutesCancelsTheServiceAndReceiver(){
        screenOff();dormantAppleWithBothButtonEndpoints();start(pinned());advance(7200);
        var service=Shadows.shadowOf(s);Intent play=service.getNextStartedService();
        assertNotNull(play);assertEquals("test.ButtonService",play.getComponent().getClassName());
        assertEquals(2,appleButtons().size());s.finishAlarm(false);
        Intent pause=service.getNextStartedService();assertNotNull(pause);assertEquals(play.getComponent(),pause.getComponent());
        assertEquals(android.view.KeyEvent.KEYCODE_MEDIA_PAUSE,pause.getParcelableExtra(Intent.EXTRA_KEY_EVENT,android.view.KeyEvent.class).getKeyCode());
        var events=appleButtons();assertEquals(4,events.size());assertEquals(events.get(0).getComponent(),events.get(3).getComponent());
        assertEquals(android.view.KeyEvent.KEYCODE_MEDIA_PAUSE,events.get(3)
            .getParcelableExtra(Intent.EXTRA_KEY_EVENT,android.view.KeyEvent.class).getKeyCode());
        advance(6000);assertEquals(4,appleButtons().size());
    }

    @Test public void foreignOutputAndNewCastPreventTheDelayedReceiverWake(){
        screenOff();dormantAppleWithBothButtonEndpoints();start(pinned());advance(4200);
        assertNotNull(s.sound.coldService);
        var audio=Shadows.shadowOf(c.getSystemService(AudioManager.class));audio.setIsMusicActive(true);
        advance(3000);assertTrue(appleButtons().isEmpty());
        castPlayer();audio.setIsMusicActive(false);advance(1500);
        assertTrue(appleButtons().isEmpty());assertEquals(WakeAudio.Result.TONE,s.sound.state);
        s.finishAlarm(false);assertEquals(0,MockTransport.pauses);assertEquals(2,audio.getDispatchedMediaKeyEvents().size());
    }
    @Test @Config(shadows={AlarmNotificationManager.class,HandoffPause.class},
        instrumentedPackages={"app.hiro.clocknext.RingService","app.hiro.clocknext.Timetable","app.hiro.clocknext.RingActivity","app.hiro.clocknext.WakeAudio"})
    public void regularAppleAlarmHalfwayThroughAnotherSnoozeCannotStealItsFollowingTurn() throws Exception {
        // Instrumented scheduling and service calls both use Robolectric's wall clock, which
        // advances alongside elapsed time. No manual rebasing of reservations is necessary.
        long slot=Instant.parse("2026-12-05T07:00:00Z").toEpochMilli();
        assertTrue(SystemClock.setCurrentTimeMillis(slot-10000));
        grantAlarmPresentation();
        android.provider.Settings.Global.putInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,8);
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        HandoffPause.first=player.getTransportControls();HandoffPause.firstPauses=0;
        HandoffPause.onFirstPause=()->setState(player,PlaybackState.STATE_PAUSED);
        Alarm a=new Alarm("stagger-A"),b=new Alarm("stagger-B");
        for(Alarm alarm:new Alarm[]{a,b}){
            alarm.due=alarm==a?slot:slot+180000;
            ZonedDateTime at=Instant.ofEpochMilli(alarm.due).atZone(ZoneId.systemDefault());
            alarm.hour=at.getHour();alarm.minute=at.getMinute();alarm.playlist="曲 "+alarm.id;
            alarm.choice=new MusicChoice(alarm.playlist,"",java.util.List.of(new MusicChoice.Track(alarm.id,alarm.playlist,"演奏者")));
            Timetable.install(c,alarm);
        }
        java.util.List<String> plays=new java.util.ArrayList<>();
        MockTransport.onMediaId=()->{
            String song=MockTransport.lastId;
            assertTrue(a.id.equals(song) || b.id.equals(song));plays.add(song);
            meta(player,song,"曲 "+song,"演奏者");setState(player,PlaybackState.STATE_PLAYING);
        };
        AlarmManager manager=c.getSystemService(AlarmManager.class);
        s=Robolectric.buildService(RingService.class).create().get();
        advanceMultiClockTo(slot);screenOff();sendBookedClock(manager,a);
        Notification first=postedAppleScreen(a,0);
        advanceMultiClockTo(slot+30000);assertSongAudible(player);
        assertEquals(a.id,player.getMetadata().getString(MediaMetadata.METADATA_KEY_MEDIA_ID));
        assertEquals("5分スヌーズ",first.actions[0].title.toString());
        first.actions[0].actionIntent.send();s.onStartCommand(Shadows.shadowOf(s).getNextStartedService(),0,1);
        Alarm nap=Timetable.load(c,a.id);assertNull(s.current);
        assertEquals(slot+330000,nap.due);assertEquals(slot+330000,nap.snoozeDeadline);
        advanceMultiClockTo(b.due);screenOff();
        assertEquals(150000,nap.snoozeDeadline-SystemClock.elapsedRealtime());
        assertEquals(b.due,manager.getNextAlarmClock().getTriggerTime());sendBookedClock(manager,b);
        Notification second=postedAppleScreen(b,0);
        PendingIntent oldStop=null;
        for(Notification.Action control:second.actions)if("停止".contentEquals(control.title))oldStop=control.actionIntent;
        assertNotNull(oldStop);
        advance(4200);assertSongAudible(player);assertEquals(b.id,player.getMetadata().getString(MediaMetadata.METADATA_KEY_MEDIA_ID));
        screenOff();c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));advanceMultiClockTo(nap.snoozeDeadline);
        assertEquals(nap.snoozeDeadline,SystemClock.elapsedRealtime());assertEquals(nap.due,manager.getNextAlarmClock().getTriggerTime());
        sendBookedClock(manager,nap);
        assertEquals(b.id,s.current.id);assertEquals(Alarm.WAITING_FOR_SPEAKER,Timetable.load(c,a.id).soundSince);
        assertEquals(b.id,player.getMetadata().getString(MediaMetadata.METADATA_KEY_MEDIA_ID));
        oldStop.send();long stoppedAt=SystemClock.elapsedRealtime();
        s.onStartCommand(Shadows.shadowOf(s).getNextStartedService(),0,1);
        postedAppleScreen(a,1);advance(4200);assertSongAudible(player);
        long active=s.current.ringing;WakeAudio ownership=s.sound;
        assertEquals(a.id,player.getMetadata().getString(MediaMetadata.METADATA_KEY_MEDIA_ID));
        assertEquals(java.util.List.of(a.id,b.id,a.id),plays);
        oldStop.send();s.onStartCommand(Shadows.shadowOf(s).getNextStartedService(),0,1);advance(200);
        assertEquals(a.id,s.current.id);assertEquals(active,s.current.ringing);assertSame(ownership,s.sound);assertSongAudible(player);
        Alarm stopped=Timetable.load(c,b.id);
        assertEquals(1,stopped.snoozeNumber);assertEquals(stoppedAt+Alarm.SNOOZE_INTERVAL,stopped.due);
    }

    private void advanceMultiClockTo(long time){
        long delta=time-SystemClock.elapsedRealtime();assertTrue(delta>=0);
        advance(Math.toIntExact(delta));assertEquals(time,SystemClock.elapsedRealtime());
    }

    private Notification postedAppleScreen(Alarm expected,int round) throws PendingIntent.CanceledException {
        assertFalse(c.getSystemService(PowerManager.class).isInteractive());
        assertTrue(c.getSystemService(KeyguardManager.class).isKeyguardLocked());
        assertEquals(expected.id,s.current.id);assertEquals(round,s.current.snoozeNumber);
        Notification posted=Shadows.shadowOf(s).getLastForegroundNotification();assertNotNull(posted.fullScreenIntent);
        posted.fullScreenIntent.send();Intent shown=Shadows.shadowOf(s).getNextStartedActivity();
        assertEquals(expected.id,shown.getStringExtra("id"));assertEquals(s.current.ringing,shown.getLongExtra("stamp",0));
        var page=Robolectric.buildActivity(RingActivity.class,shown).setup();page.windowFocusChanged(true);
        assertTrue(page.get().shows(expected.id,s.current.ringing));
        assertNotEquals(0,page.get().getWindow().getAttributes().flags & android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));advance(0);
        page.pause().stop().destroy();
        return posted;
    }
    @Test public void coldAppleFireRebooksAnotherDueAppleClockWhoseDeliveryDiedBeforeSaving(){
        Reconcile.onOpen(c);screenOff();
        Alarm lost=alarm("先の予約"),arrived=alarm("後の予約");
        for(Alarm alarm:new Alarm[]{lost,arrived}){
            alarm.choice=new MusicChoice(alarm.playlist,"",java.util.List.of(new MusicChoice.Track(alarm.id,alarm.playlist,"歌手")));
            Timetable.store(c,alarm);
        }
        AlarmManager bookings=c.getSystemService(AlarmManager.class);
        Intent lostDelivery=consumeAlarmBooking(bookings,lost);
        // The old process received the first FIRE, then died before it could save its occurrence.
        s=Robolectric.buildService(RingService.class).create().get();s.onDestroy();
        Intent otherDelivery=consumeAlarmBooking(bookings,arrived);
        assertNull(bookings.getNextAlarmClock());
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        MockTransport.onMediaId=()->{
            assertEquals(s.current.id,MockTransport.lastId);
            meta(player,s.current.id,s.current.playlist,"歌手");setState(player,PlaybackState.STATE_PLAYING);
        };
        s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(otherDelivery,0,1);advance(3600);
        assertEquals(arrived.id,s.current.id);assertSongAudible(player);assertNotNull(s.notification(true).fullScreenIntent);
        Intent repaired=consumeAlarmBooking(bookings,Timetable.load(c,lost.id));
        assertTrue(lostDelivery.filterEquals(repaired));
        s.onStartCommand(repaired,0,2);s.finishAlarm(true);
        advance(4100);
        assertEquals(lost.id,s.current.id);assertSongAudible(player);assertNotNull(s.notification(true).fullScreenIntent);
        WakeAudio original=s.sound;s.onStartCommand(lostDelivery,0,3);
        assertSame(original,s.sound);assertEquals(lost.due,s.current.ringing);
        s.finishAlarm(true);assertEquals(1,Timetable.load(c,arrived.id).snoozeNumber);assertEquals(1,Timetable.load(c,lost.id).snoozeNumber);
    }
    @Test @Config(shadows={AlarmNotificationManager.class,HandoffPause.class},
        instrumentedPackages={"app.hiro.clocknext.RingService","app.hiro.clocknext.Timetable","app.hiro.clocknext.Reconcile",
            "app.hiro.clocknext.RingActivity","app.hiro.clocknext.WakeAudio"})
    public void staleStopFirstAfterLostSnoozeDeliveryKeepsAllElevenAppleAlarmsAndWakeScreens() throws Exception{
        long slot=Instant.parse("2026-12-05T07:00:00Z").toEpochMilli();
        assertTrue(SystemClock.setCurrentTimeMillis(slot-10_000));
        grantAlarmPresentation();
        android.provider.Settings.Global.putInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,9);
        Alarm a=new Alarm("cold-stop-chain");ZonedDateTime local=Instant.ofEpochMilli(slot).atZone(ZoneId.systemDefault());
        a.hour=local.getHour();a.minute=local.getMinute();a.due=slot;a.playlist="朝の曲";
        a.choice=new MusicChoice(a.playlist,"",java.util.List.of(new MusicChoice.Track("track1",a.playlist,"A")));
        Timetable.install(c,a);
        AlarmManager alarms=c.getSystemService(AlarmManager.class);
        var display=c.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(android.view.Display.DEFAULT_DISPLAY);
        var power=Shadows.shadowOf(c.getSystemService(PowerManager.class));
        var sessions=Shadows.shadowOf(c.getSystemService(MediaSessionManager.class));
        reportActiveUsages(AudioAttributes.USAGE_MEDIA);
        HandoffPause.firstPauses=0;
        int[] starts={0};long previousStamp=0;PendingIntent oldestStop=null;
        s=Robolectric.buildService(RingService.class).create().get();
        for(int round=0;round<=Alarm.SNOOZE_LIMIT;round++){
            Alarm booked=Timetable.load(c,a.id);
            assertEquals(round,booked.snoozeNumber);assertEquals(booked.due,alarms.getNextAlarmClock().getTriggerTime());
            screenOff();boolean dozing=round%2==1;
            power.setIsInteractive(dozing);
            Shadows.shadowOf(display).setState(dozing?android.view.Display.STATE_DOZE:android.view.Display.STATE_OFF);
            assertTrue(AlarmScreenWake.asleep(c));
            advanceMultiClockTo(booked.due);
            if(round==5){
                // Android consumed the due one-shot. The service died before persisting FIRE.
                Intent lost=consumeAlarmBooking(alarms,booked);assertNull(alarms.getNextAlarmClock());
                s.onDestroy();s=Robolectric.buildService(RingService.class).create().get();
                advance(1800);
                oldestStop.send();s.onStartCommand(Shadows.shadowOf(s).getNextStartedService(),0,1);
                assertNull(s.current);
                assertNotNull("cold stale Stop must restore the consumed snooze",alarms.getNextAlarmClock());
                assertEquals(lost.getLongExtra("stamp",0),alarms.getNextAlarmClock().getTriggerTime());
            }
            sessions.clearControllers();MediaController player=apple(PlaybackState.STATE_PAUSED);
            meta(player,"wrong","前の曲","B");HandoffPause.first=player.getTransportControls();
            HandoffPause.onFirstPause=()->setState(player,PlaybackState.STATE_PAUSED);
            MockTransport.onMediaId=()->{
                assertSame(player,s.sound.controller);assertEquals("track1",MockTransport.lastId);
                assertEquals(0,MockTransport.volumeAtDispatch);starts[0]++;selectedSong(player);
            };
            sendBookedClock(alarms,booked);long stamp=s.current.ringing;
            assertTrue(stamp>previousStamp);previousStamp=stamp;assertTrue(s.current.wakeScreen);assertTrue(s.lock.isHeld());
            Notification notice=Shadows.shadowOf(s).getLastForegroundNotification();
            Intent wake=sendFullScreenNotice(notice.fullScreenIntent);
            assertEquals(a.id,wake.getStringExtra("id"));assertEquals(stamp,wake.getLongExtra("stamp",0));
            var page=Robolectric.buildActivity(RingActivity.class,wake).setup();page.windowFocusChanged(true);
            assertTrue(Shadows.shadowOf(page.get()).getTurnScreenOn());assertTrue(Shadows.shadowOf(page.get()).getShowWhenLocked());
            var label=new java.util.ArrayList<android.view.View>();
            ringFace(page.get()).findViewsWithText(label,a.playlist,android.view.View.FIND_VIEWS_WITH_TEXT);
            assertEquals(1,label.size());assertTrue(label.get(0).isShown());
            power.setIsInteractive(true);Shadows.shadowOf(display).setState(android.view.Display.STATE_ON);
            c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));advance(4200);
            assertSongAudible(player);assertEquals("track1",player.getMetadata().getString(MediaMetadata.METADATA_KEY_MEDIA_ID));
            assertEquals(round+1,starts[0]);assertTrue(page.get().shows(a.id,stamp));assertFalse(page.get().isFinishing());
            Notification status=timerNotice(RingService.NOTICE);assertNotNull(status);
            assertTrue(status.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains(a.playlist));
            PendingIntent stop=null,snooze=null;
            for(Notification.Action action:status.actions){
                String name=Shadows.shadowOf(action.actionIntent).getSavedIntent().getAction();
                if(Timetable.STOP.equals(name))stop=action.actionIntent;
                if(Timetable.SNOOZE.equals(name))snooze=action.actionIntent;
            }
            assertNotNull(stop);
            if(round==0)oldestStop=stop;
            else{
                WakeAudio playing=s.sound;oldestStop.send();
                s.onStartCommand(Shadows.shadowOf(s).getNextStartedService(),0,2);
                assertSame(playing,s.sound);assertEquals(stamp,s.current.ringing);assertSongAudible(player);
            }
            boolean last=round==Alarm.SNOOZE_LIMIT;
            if(last)assertNull(snooze);else assertNotNull(snooze);
            (last?stop:snooze).send();s.onStartCommand(Shadows.shadowOf(s).getNextStartedService(),0,3);
            advance(50);assertNull(s.current);assertEquals(round+1,HandoffPause.firstPauses);
            page.pause().stop().destroy();
        }
        Alarm finished=Timetable.load(c,a.id);
        assertEquals(11,starts[0]);assertFalse(finished.enabled);assertEquals(0,finished.due);assertNull(alarms.getNextAlarmClock());
    }
    private Alarm versionAlarm(String version,String artist){
        Alarm a=alarm(version);
        a.choice=new MusicChoice(version,"",java.util.List.of(new MusicChoice.Track(version,"朝の曲",artist)));
        Timetable.store(c,a);return a;
    }

    @Test public void queuedStudioAlarmCannotRingInsteadOfTheNextLiveAlarmWithoutAnActiveQueueNumber(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        MockController session=org.robolectric.shadow.api.Shadow.extract(player);
        session.queue=java.util.List.of(recording("studio","歌手",11),recording("live","歌手",12));
        MockTransport.onMediaId=()->{meta(player,"studio","朝の曲","歌手");setState(player,PlaybackState.STATE_PLAYING);};
        Alarm studio=versionAlarm("studio","歌手");start(studio);advance(2700);assertSongAudible(player);
        s.finishAlarm(false);assertEquals(1,Timetable.load(c,studio.id).snoozeNumber);
        MockTransport.onMediaId=()->{};start(versionAlarm("live","歌手"));advance(2700);
        AudioManager audio=c.getSystemService(AudioManager.class);
        assertEquals("old recording has its own published queue entry",0,audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        meta(player,"live","朝の曲","歌手");advance(3100);assertSongAudible(player);
        s.finishAlarm(false);
    }

    @Test public void reusedQueueNumberCannotKeepMusicAudibleAfterApplePublishesAnotherRecordingsId(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        MockController session=org.robolectric.shadow.api.Shadow.extract(player);
        session.queue=java.util.List.of(recording("live","歌手",7));
        start(versionAlarm("live","歌手"));
        meta(player,"live","朝の曲","歌手");playingQueueItem(player,7);advance(2600);assertSongAudible(player);
        session.queue=java.util.List.of(recording("studio","歌手",7),recording("live","歌手",8));
        meta(player,"studio","朝の曲","歌手");
        // Metadata has already changed, but the asynchronous queue callback has not arrived yet.
        advance(850);assertEquals(0,c.getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_MUSIC));
        meta(player,"live","朝の曲","歌手");playingQueueItem(player,8);
        advance(3200);assertSongAudible(player);s.finishAlarm(false);
    }

    @Test public void missingPlaybackArtistCannotOverrideTheOnlyPublishedArtistsExplicitContradiction(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        MockController session=org.robolectric.shadow.api.Shadow.extract(player);
        session.queue=java.util.List.of(recording("current","別の歌手",1));
        start(versionAlarm("current","登録した歌手"));
        meta(player,"current","朝の曲","");setState(player,PlaybackState.STATE_PLAYING);advance(2700);
        assertEquals(0,c.getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_MUSIC));
        session.queue=java.util.List.of(recording("current","登録した歌手",1));
        meta(player,"current","朝の曲","登録した歌手");advance(3100);assertSongAudible(player);s.finishAlarm(false);
    }
    @Implements(MediaController.class)
    public static class QueueNotPublished extends MockController{
        @Implementation @Override protected java.util.List<MediaSession.QueueItem> getQueue(){
            throw new IllegalStateException("player does not expose its queue");
        }
    }

    @Test @Config(shadows=QueueNotPublished.class)
    public void contextualIdStillStartsTheRegisteredSongWhenAppleDoesNotProvideAQueue(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        MockTransport.onMediaId=()->{meta(player,"apple-library-alias","朝の曲","歌手");setState(player,PlaybackState.STATE_PLAYING);};
        start(versionAlarm("catalog-id","歌手"));advance(3100);assertSongAudible(player);s.finishAlarm(false);
    }

    @Test public void aLateVerifiedSleepingSongKeepsItsShortOutputGraceAfterTheMuteGateOpens(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        var route=Shadows.shadowOf(c.getSystemService(AudioManager.class));
        start(pinned());advance(10800);
        selectedSong(player);route.setIsMusicActive(false);
        advance(2300);
        assertEquals("renderer is ready; the selected audio output is still starting",WakeAudio.Result.WAITING,s.sound.state);
        route.setIsMusicActive(true);advance(1500);assertSongAudible(player);
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());s.finishAlarm(false);
    }

    @Test public void confirmedSongCanRecoverFromAnInPlaceApplePlaybackError(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        MockTransport.onMediaId=()->selectedSong(player);
        start(pinned());advance(3300);assertSongAudible(player);
        setState(player,PlaybackState.STATE_ERROR);
        MockTransport.onMediaId=()->{
            assertEquals(0,MockTransport.volumeAtDispatch);assertEquals("track1",MockTransport.lastId);
            selectedSong(player);
        };
        advance(5400);assertEquals("track1",MockTransport.lastId);assertSongAudible(player);
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());s.finishAlarm(false);
    }

    @Test @Config(shadows=HandoffPause.class)
    public void lateApplePlaybackAfterFallbackIsSilencedWhenItsFirstPauseIsIgnored(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        start(pinned());advance(14500);assertEquals(WakeAudio.Result.TONE,s.sound.state);
        HandoffPause.first=player.getTransportControls();HandoffPause.firstPauses=0;
        HandoffPause.onFirstPause=()->{if(HandoffPause.firstPauses>=2)setState(player,PlaybackState.STATE_PAUSED);};
        selectedSong(player);advance(2400);
        assertEquals(PlaybackState.STATE_PAUSED,AppleSessions.state(player));assertEquals(2,HandoffPause.firstPauses);
        assertTrue(s.sound.tone.isPlaying());s.finishAlarm(false);
    }

    @Test @Config(shadows=HandoffPause.class)
    public void lateApplePlaybackAfterSnoozeIsSilencedWhenItsFirstPauseIsIgnored(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        start(pinned());s.finishAlarm(false);
        HandoffPause.first=player.getTransportControls();HandoffPause.firstPauses=0;
        HandoffPause.onFirstPause=()->{if(HandoffPause.firstPauses>=2)setState(player,PlaybackState.STATE_PAUSED);};
        selectedSong(player);advance(1900);
        assertEquals(PlaybackState.STATE_PAUSED,AppleSessions.state(player));assertEquals(2,HandoffPause.firstPauses);
        assertNull(s.current);
    }

    @Test @Config(shadows=HandoffPause.class)
    public void stoppingAfterALateSavedTrackRetryCancelsItsOwnDelayedResponse(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        start(pinned());setState(player,PlaybackState.STATE_BUFFERING);advance(17500);
        meta(player,"wrong","別の曲","B");setState(player,PlaybackState.STATE_ERROR);
        advance(650);assertEquals("track1",MockTransport.lastId);
        s.finishAlarm(false);advance(4000);
        HandoffPause.first=player.getTransportControls();HandoffPause.firstPauses=0;
        HandoffPause.onFirstPause=()->setState(player,PlaybackState.STATE_PAUSED);
        selectedSong(player);advance(1200);
        assertEquals("late track was requested only seconds before snoozing",PlaybackState.STATE_PAUSED,AppleSessions.state(player));
        assertEquals(1,HandoffPause.firstPauses);assertNull(s.current);
    }

    @Test @Config(shadows={AlternateAlarmPlayer.class,NotificationPlayer.class,HandoffPause.class})
    public void aLateCommandedBrowserSongStopsEvenWithoutNotificationAccess(){
        prepareAlternateAlarmPlayers();NotificationPlayer.owner=AppleMusicRequest.PLAYER;
        Shadows.shadowOf(c.getSystemService(NotificationManager.class)).setNotificationListenerAccessGranted(
            new ComponentName(c,PlaybackAccess.class),false);
        MockTransport.onMediaId=null;start(pinned());advance(500);
        assertFalse(s.sound.sessions.access);assertTrue(s.sound.requestSent);
        MediaController player=s.sound.sessions.browserPlayer;assertNotNull(player);s.finishAlarm(false);
        HandoffPause.first=player.getTransportControls();HandoffPause.firstPauses=0;
        HandoffPause.onFirstPause=()->setState(player,PlaybackState.STATE_PAUSED);
        selectedSong(player);advance(1600);
        assertEquals(PlaybackState.STATE_PAUSED,AppleSessions.state(player));assertEquals(1,HandoffPause.firstPauses);
    }

    @Test @Config(shadows=HandoffPause.class)
    public void latePauseConfirmationCannotSilenceANewRecordingOnTheSamePlayer(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        start(pinned());s.finishAlarm(false);
        HandoffPause.first=player.getTransportControls();HandoffPause.firstPauses=0;
        HandoffPause.onFirstPause=()->{
            meta(player,"track2","2曲目","B");setState(player,PlaybackState.STATE_PLAYING);
        };
        selectedSong(player);advance(2100);
        assertEquals(1,HandoffPause.firstPauses);assertEquals(PlaybackState.STATE_PLAYING,AppleSessions.state(player));
        assertEquals("track2",player.getMetadata().getString(MediaMetadata.METADATA_KEY_MEDIA_ID));
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void queuedScreenOnAndOffAtAodCannotRestartTheWakeAttempt(){
        grantAlarmPresentation();start(pinned());
        var display=c.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(android.view.Display.DEFAULT_DISPLAY);
        Shadows.shadowOf(display).setState(android.view.Display.STATE_DOZE);
        // The ON broadcast was queued while interactive. By delivery the phone is back at AOD.
        c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
        advance(4000);
        assertNull("manual off must not post a new full-screen alert",timerNotice(RingService.RETRIED_NOTICE));
        assertNull(wakePanel());assertNull(Shadows.shadowOf(s).getNextStartedActivity());assertNotNull(s.sound);
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void aLateAutomaticWakeAfterUnlockCannotReopenButNotificationTapStillWorks() throws Exception{
        grantAlarmPresentation();start(pinned());
        Notification issued=Shadows.shadowOf(s).getLastForegroundNotification();
        Intent inFlight=sendFullScreenNotice(issued.fullScreenIntent);
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        Shadows.shadowOf(c.getSystemService(KeyguardManager.class)).setKeyguardLocked(false);
        c.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));advance(30);
        var late=Robolectric.buildActivity(RingActivity.class,inFlight).create();
        assertTrue("a full-screen launch already in transit must not show over the unlocked app",late.get().isFinishing());
        late.destroy();
        try{issued.fullScreenIntent.send();fail("a deferred SystemUI send must be canceled");}
        catch(PendingIntent.CanceledException expected){}
        var manual=Robolectric.buildActivity(RingActivity.class,sendFullScreenNotice(issued.contentIntent)).setup();
        assertFalse(manual.get().isFinishing());assertTrue(manual.get().shows(s.current.id,s.current.ringing));
        manual.pause().stop().destroy();
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void screenOffAfterConfirmedControlsPreventsServiceRestartFromWakingSameSnoozeAgain(){
        grantAlarmPresentation();Alarm a=pinned();a.snoozeNumber=3;Timetable.store(c,a);start(a);
        long stamp=s.current.ringing;
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        var screen=openRing();screen.pause().stop();
        screenOff();c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));advance(60);
        screen.destroy();s.onDestroy();s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(new Intent(Reconcile.RESUME_RINGING),0,2);
        assertEquals(stamp,s.current.ringing);
        Notification same=Shadows.shadowOf(s).getLastForegroundNotification();
        assertNull("restoring audible service must not undo an explicit screen off",same.fullScreenIntent);
        assertNotNull(same.contentIntent);advance(4000);assertNull(wakePanel());
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());assertNotNull(s.sound);
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void dismissingOneAutomaticWakeNeverMutesTheNextTenSnoozes() throws Exception{
        grantAlarmPresentation();Alarm a=pinned();start(a);
        Intent previous=null;
        for(int n=0;n<=Alarm.SNOOZE_LIMIT;n++){
            assertEquals(n,s.current.snoozeNumber);
            Notification notice=Shadows.shadowOf(s).getLastForegroundNotification();
            Intent dispatched=sendFullScreenNotice(notice.fullScreenIntent);
            assertEquals(s.current.ringing,dispatched.getLongExtra("stamp",0));
            if(previous!=null){
                var late=Robolectric.buildActivity(RingActivity.class,previous).create();
                assertTrue(late.get().isFinishing());late.destroy();
            }
            previous=dispatched;
            Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
            c.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));advance(50);
            assertNull("explicit unlock should cancel this occurrence only",s.notification(true).fullScreenIntent);
            assertNotNull(s.sound);
            Intent stop=Shadows.shadowOf(s.action(Timetable.STOP)).getSavedIntent();
            s.onStartCommand(stop,0,10+n);
            if(n==Alarm.SNOOZE_LIMIT)break;
            screenOff();
            Alarm next=Timetable.load(c,a.id);
            org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(next.snoozeDeadline-SystemClock.elapsedRealtime()));
            assertTrue(Timetable.reconcileAlarm(c,next,Intent.ACTION_TIME_CHANGED,System.currentTimeMillis()));
            fire(Timetable.load(c,a.id));
        }
        assertNull(s.current);assertFalse(Timetable.load(c,a.id).enabled);
    }
    @Test public void delayedQueueAndMetadataCallbacksCannotLeaveAnUnregisteredSingerAtAlarmVolume(){
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        MockController session=org.robolectric.shadow.api.Shadow.extract(player);
        session.queue=java.util.List.of(recording("wanted","登録した歌手",7));
        start(versionAlarm("wanted","登録した歌手"));
        meta(player,"wanted","朝の曲","登録した歌手");playingQueueItem(player,7);advance(2700);assertSongAudible(player);
        session.queue=java.util.List.of(recording("cover","別の歌手",7));
        // The latest queue is available to read while the metadata and callback are still stale.
        advance(3600);
        assertEquals(0,c.getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_MUSIC));
        session.queue=java.util.List.of(recording("wanted","登録した歌手",7));
        for(MediaController.Callback listener:session.getCallbacks())listener.onQueueChanged(session.queue);
        advance(3200);assertSongAudible(player);s.finishAlarm(false);
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void rejectedAutomaticLaunchDoesNotRequestScreenPowerButAUserTapStillCan() throws Exception{
        grantAlarmPresentation();start(alarm(""));
        Notification issued=Shadows.shadowOf(s).getLastForegroundNotification();
        Intent delayed=sendFullScreenNotice(issued.fullScreenIntent);
        var first=Robolectric.buildActivity(RingActivity.class,delayed).setup();first.windowFocusChanged(true);
        assertTrue(Shadows.shadowOf(first.get()).getTurnScreenOn());
        first.pause().stop();
        assertFalse("a stopped alarm task must release its turn-on request",Shadows.shadowOf(first.get()).getTurnScreenOn());
        first.destroy();
        c.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));advance(50);
        var stale=Robolectric.buildActivity(RingActivity.class,delayed).create();
        assertTrue(stale.get().isFinishing());assertFalse(Shadows.shadowOf(stale.get()).getTurnScreenOn());
        stale.destroy();
        var manual=Robolectric.buildActivity(RingActivity.class,sendFullScreenNotice(issued.contentIntent)).setup();
        assertTrue(Shadows.shadowOf(manual.get()).getTurnScreenOn());manual.pause().stop().destroy();
    }
    @Test @Config(shadows={AlarmNotificationManager.class,HandoffPause.class},
        instrumentedPackages={"app.hiro.clocknext.RingService","app.hiro.clocknext.Timetable","app.hiro.clocknext.WakeAudio"})
    public void delayedSameSlotAppleSnoozeKeepsDarkScreenFromAQueuedPeer() throws Exception {
        checkLateApplePeer("queued",true);
    }

    @Test @Config(shadows={AlarmNotificationManager.class,HandoffPause.class},
        instrumentedPackages={"app.hiro.clocknext.RingService","app.hiro.clocknext.Timetable","app.hiro.clocknext.WakeAudio"})
    public void deletingTheFirstDarkPeerDoesNotEraseTheOtherBookedAlarmsWake() throws Exception {
        checkLateApplePeer("deleted",true);
    }

    @Test @Config(shadows={AlarmNotificationManager.class,HandoffPause.class},
        instrumentedPackages={"app.hiro.clocknext.RingService","app.hiro.clocknext.Timetable","app.hiro.clocknext.WakeAudio"})
    public void lateAppleDeliveryKeepsOriginalDarkSlotAfterItsPeerAlreadySnoozed() throws Exception {
        checkLateApplePeer("snoozed",true);
    }

    @Test @Config(shadows={AlarmNotificationManager.class,HandoffPause.class},
        instrumentedPackages={"app.hiro.clocknext.RingService","app.hiro.clocknext.Timetable","app.hiro.clocknext.WakeAudio"})
    public void lateApplePeerDoesNotCoverTheUsersUnlockedScreen() throws Exception {
        checkLateApplePeer("deleted",false);
    }

    @Test @Config(shadows={AlarmNotificationManager.class,HandoffPause.class},
        instrumentedPackages={"app.hiro.clocknext.RingService","app.hiro.clocknext.Timetable","app.hiro.clocknext.WakeAudio"})
    public void rearmingTheSameClockMinuteDoesNotReuseItsPreviousDarkSlot() throws Exception {
        checkLateApplePeer("rearmed",true);
    }

    private void checkLateApplePeer(String firstPeer,boolean locked) throws Exception {
        boolean rearmed=firstPeer.equals("rearmed"),expectWake=locked && !rearmed;
        // User saves use Instant.now(). Keep the rearmed calendar minute in its future while
        // the virtual Android clock revisits the original due slot.
        long slot=rearmed?(System.currentTimeMillis()/60000+10)*60000:Instant.parse("2026-12-05T07:00:00Z").toEpochMilli();
        assertTrue(SystemClock.setCurrentTimeMillis(slot-60000));
        grantAlarmPresentation();
        android.provider.Settings.Global.putInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,8);
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        HandoffPause.first=player.getTransportControls();HandoffPause.firstPauses=0;
        HandoffPause.onFirstPause=()->setState(player,PlaybackState.STATE_PAUSED);
        Alarm x=new Alarm("earlier-clock"),a=new Alarm("same-A"),b=new Alarm("same-B");
        for(Alarm alarm:new Alarm[]{x,a,b}){
            alarm.due=alarm==x?slot-60000:slot;
            ZonedDateTime at=Instant.ofEpochMilli(alarm.due).atZone(ZoneId.systemDefault());
            alarm.hour=at.getHour();alarm.minute=at.getMinute();
            if(alarm!=a){alarm.snoozeNumber=2;alarm.snoozeDeadline=alarm.due;alarm.snoozeBoot=8;}
            alarm.playlist="曲 "+alarm.id;
            alarm.choice=new MusicChoice(alarm.playlist,"",java.util.List.of(new MusicChoice.Track(alarm.id,alarm.playlist,"演奏者")));
            Timetable.install(c,alarm);
        }
        MockTransport.onMediaId=()->{
            String song=MockTransport.lastId;meta(player,song,"曲 "+song,"演奏者");setState(player,PlaybackState.STATE_PLAYING);
        };
        AlarmManager manager=c.getSystemService(AlarmManager.class);
        s=Robolectric.buildService(RingService.class).create().get();
        screenOff();sendBookedClock(manager,x);
        Notification earlier=postedAppleScreen(x,2);advance(4200);assertSongAudible(player);
        PendingIntent stopX=java.util.Arrays.stream(earlier.actions).filter(action->"停止".contentEquals(action.title))
            .findFirst().get().actionIntent;
        screenOff();c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));advanceMultiClockTo(slot);
        sendBookedClock(manager,a);
        Alarm queued=Timetable.load(c,a.id);
        assertTrue(queued.wakeScreen);assertEquals(Alarm.WAITING_FOR_SPEAKER,queued.soundSince);
        assertEquals(x.id,s.current.id);assertEquals(x.id,player.getMetadata().getString(MediaMetadata.METADATA_KEY_MEDIA_ID));
        Intent oldA=Timetable.identity(c,RingService.class,Timetable.STOP,a.id,queued.ringing);
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        Shadows.shadowOf(c.getSystemService(KeyguardManager.class)).setKeyguardLocked(locked);
        if(firstPeer.equals("deleted") || rearmed)assertTrue(Timetable.delete(c,queued));
        if(rearmed){
            Alarm replacement=Timetable.load(c,b.id);
            replacement.enabled=false;assertTrue(Timetable.save(c,replacement));
            replacement.enabled=true;assertTrue(Timetable.save(c,replacement));
            assertEquals(slot,replacement.due);
        }
        if(firstPeer.equals("snoozed")){
            stopX.send();s.onStartCommand(Shadows.shadowOf(s).getNextStartedService(),0,1);
            assertEquals(a.id,s.current.id);s.onStartCommand(oldA,0,1);assertNull(s.current);
            assertEquals(1,Timetable.load(c,a.id).snoozeNumber);
        }
        advance(1500);sendBookedClock(manager,b);
        assertEquals("delayed same-slot FIRE must retain the dark slot while still locked",expectWake,Timetable.load(c,b.id).wakeScreen);
        if(!firstPeer.equals("snoozed")){
            assertEquals(x.id,s.current.id);assertEquals(Alarm.WAITING_FOR_SPEAKER,Timetable.load(c,b.id).soundSince);
            stopX.send();s.onStartCommand(Shadows.shadowOf(s).getNextStartedService(),0,1);
            if(firstPeer.equals("queued")){
                assertEquals(a.id,s.current.id);advance(4200);assertSongAudible(player);
                assertEquals(a.id,player.getMetadata().getString(MediaMetadata.METADATA_KEY_MEDIA_ID));
                Alarm off=Timetable.load(c,a.id);off.enabled=false;assertTrue(Timetable.save(c,off));advance(5);
            }
        }
        assertEquals(b.id,s.current.id);assertEquals(rearmed?0:2,s.current.snoozeNumber);
        Notification shown=Shadows.shadowOf(s).getLastForegroundNotification();
        if(expectWake){
            assertNotNull(shown.fullScreenIntent);
            shown.fullScreenIntent.send();Intent wake=Shadows.shadowOf(s).getNextStartedActivity();
            assertEquals(b.id,wake.getStringExtra("id"));assertEquals(s.current.ringing,wake.getLongExtra("stamp",0));
        }else assertNull(shown.fullScreenIntent);
        advance(4200);assertSongAudible(player);assertEquals(b.id,player.getMetadata().getString(MediaMetadata.METADATA_KEY_MEDIA_ID));
        WakeAudio ownership=s.sound;long token=s.current.ringing;
        stopX.send();s.onStartCommand(Shadows.shadowOf(s).getNextStartedService(),0,1);
        s.onStartCommand(oldA,0,1);advance(100);
        assertSame(ownership,s.sound);assertEquals(token,s.current.ringing);assertSongAudible(player);
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void anInFlightWakeCannotCloseManualControlsPausedForNewIntent() throws Exception{
        grantAlarmPresentation();start(alarm(""));
        Notification notice=Shadows.shadowOf(s).getLastForegroundNotification();
        Intent old=sendFullScreenNotice(notice.fullScreenIntent);
        c.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));advance(30);
        var manual=Robolectric.buildActivity(RingActivity.class,sendFullScreenNotice(notice.contentIntent)).setup();
        manual.windowFocusChanged(true);
        // Android may pause a started activity before dispatching onNewIntent.
        manual.pause().newIntent(old);
        assertFalse("preserve the manual screen through transient loss of focus",manual.get().isFinishing());
        assertTrue(manual.get().shows(s.current.id,s.current.ringing));manual.stop().destroy();
    }

    @Test @Config(shadows=AlarmNotificationManager.class)
    public void queuedLegacyActivityRetryCannotTakeHomeFocusAfterTheUserUnlocks(){
        grantAlarmPresentation();start(pinned());
        Shadows.shadowOf(c.getSystemService(PowerManager.class)).setIsInteractive(true);
        Shadows.shadowOf(c.getSystemService(KeyguardManager.class)).setKeyguardLocked(false);
        c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));advance(4000);
        Intent dispatched=Shadows.shadowOf(s).getNextStartedActivity();assertNotNull(dispatched);
        c.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));advance(30);
        var late=Robolectric.buildActivity(RingActivity.class,dispatched).create();
        assertTrue("a queued activity retry must honor the subsequent explicit unlock",late.get().isFinishing());
        assertFalse(Shadows.shadowOf(late.get()).getTurnScreenOn());late.destroy();
        assertNotNull(s.sound);assertNull(Shadows.shadowOf(s).getNextStartedActivity());
    }
    private Alarm disabledEditorAlarm(){
        Alarm a=Alarm.fresh();a.hour=6;a.minute=28;a.enabled=false;
        assertTrue(Timetable.save(c,a));return a;
    }

    @Test public void newAlarmOpensOnFromTheAddButtonAndIsScheduledOnlyWhenSaved(){
        var main=Robolectric.buildActivity(MainActivity.class).setup();
        editorButton(main.get(),"＋  アラームを追加").performClick();
        Intent add=Shadows.shadowOf(main.get()).getNextStartedActivity();
        assertEquals(Editor.class.getName(),add.getComponent().getClassName());
        var screen=Robolectric.buildActivity(Editor.class,add).setup();
        assertTrue(screen.get().enabled.isChecked());assertTrue(Timetable.all(c).isEmpty());
        screen.get().enabled.performClick();screen.recreate();assertFalse(screen.get().enabled.isChecked());
        editorButton(screen.get(),"キャンセル").performClick();assertTrue(Timetable.all(c).isEmpty());
        screen.pause().stop().destroy();
        screen=Robolectric.buildActivity(Editor.class,add).setup();
        assertTrue(screen.get().enabled.isChecked());String id=screen.get().a.id;
        editorButton(screen.get(),"保存").performClick();
        Alarm saved=Timetable.load(c,id);assertTrue(saved.enabled);
        assertEquals(saved.due,c.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
        screen.pause().stop().destroy();main.pause().stop().destroy();
    }

    @Test public void disabledAlarmOpenedFromTheListShowsOnWithoutArmingOnCancel(){
        Alarm a=disabledEditorAlarm();
        var main=Robolectric.buildActivity(MainActivity.class).setup();
        var views=new java.util.ArrayList<android.view.View>();
        main.get().body.findViewsWithText(views,a.time(),android.view.View.FIND_VIEWS_WITH_TEXT);
        android.view.View row=views.get(0);
        while(!row.hasOnClickListeners())row=(android.view.View)row.getParent();
        row.performClick();Intent edit=Shadows.shadowOf(main.get()).getNextStartedActivity();
        assertEquals(a.id,edit.getStringExtra("id"));
        var screen=Robolectric.buildActivity(Editor.class,edit).setup();
        assertTrue(screen.get().enabled.isChecked());
        assertFalse(Timetable.load(c,a.id).enabled);
        assertNull(c.getSystemService(AlarmManager.class).getNextAlarmClock());
        editorButton(screen.get(),"キャンセル").performClick();
        assertFalse(Timetable.load(c,a.id).enabled);
        screen.pause().stop().destroy();main.pause().stop().destroy();
    }

    @Test public void disabledWidgetAlarmDefaultsOnAndOnlySaveArmsTheAssignedAlarm(){
        Alarm a=disabledEditorAlarm(),other=disabledEditorAlarm();
        AppWidgetManager manager=AppWidgetManager.getInstance(c);var host=Shadows.shadowOf(manager);
        int w=host.createWidget(AlarmWidget.class,R.layout.widget_empty);
        Timetable.prefs(c).edit().putString(AlarmWidget.key(w),a.id).commit();
        AlarmWidget.update(c,manager,w);
        host.getViewFor(w).findViewById(R.id.hiro_alarm_card).performClick();
        Intent edit=Shadows.shadowOf((Application)c).getNextStartedActivity();
        assertNotNull(edit);assertEquals(w,edit.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,-1));
        var screen=Robolectric.buildActivity(Editor.class,edit).setup();
        assertTrue(screen.get().enabled.isChecked());screen.recreate();
        assertTrue(screen.get().enabled.isChecked());assertFalse(Timetable.load(c,a.id).enabled);
        editorButton(screen.get(),"保存").performClick();Alarm saved=Timetable.load(c,a.id);
        assertTrue(saved.enabled);assertFalse(Timetable.load(c,other.id).enabled);
        assertEquals(saved.due,c.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
        screen.pause().stop().destroy();
    }

    @Test public void explicitlyTurningTheEditDraftOffSurvivesRotationAndAnExternalEnable(){
        Alarm a=disabledEditorAlarm();Intent edit=new Intent(c,Editor.class).putExtra("id",a.id);
        var screen=Robolectric.buildActivity(Editor.class,edit).setup();
        assertTrue(screen.get().enabled.isChecked());screen.get().enabled.performClick();
        assertFalse(screen.get().enabled.isChecked());screen.recreate();
        assertFalse(screen.get().enabled.isChecked());
        Alarm latest=Timetable.load(c,a.id);latest.enabled=true;assertTrue(Timetable.save(c,latest));
        editorButton(screen.get(),"保存").performClick();
        assertFalse(Timetable.load(c,a.id).enabled);assertNull(c.getSystemService(AlarmManager.class).getNextAlarmClock());
        screen.pause().stop().destroy();
    }

    @Test public void untouchedDefaultOnCannotUndoANewerOffDecisionEvenAfterRotation(){
        Alarm a=disabledEditorAlarm();Intent edit=new Intent(c,Editor.class).putExtra("id",a.id);
        var screen=Robolectric.buildActivity(Editor.class,edit).setup();
        assertTrue(screen.get().enabled.isChecked());
        Alarm latest=Timetable.load(c,a.id);latest.enabled=true;assertTrue(Timetable.save(c,latest));
        latest=Timetable.load(c,a.id);latest.enabled=false;assertTrue(Timetable.save(c,latest));
        screen.recreate();assertFalse(screen.get().enabled.isChecked());
        editorButton(screen.get(),"保存").performClick();assertFalse(Timetable.load(c,a.id).enabled);
        assertNull(c.getSystemService(AlarmManager.class).getNextAlarmClock());
        screen.pause().stop().destroy();
    }

    @Test public void sleepingAlarmSkipsToItsRegisteredAppleIdWhenQueueSubtitleIsAnAlbum(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);meta(player,"old","無関係の曲","B");
        MockController shadow=org.robolectric.shadow.api.Shadow.extract(player);
        shadow.queue=java.util.List.of(new MediaSession.QueueItem(new MediaDescription.Builder()
            .setMediaId("track1").setTitle("朝の曲").setSubtitle("朝のアルバム").build(),29));
        screenOff();start(pinned());advance(6500);
        assertEquals("Apple's queue can label the exact recording with its album",29,MockTransport.queueSelection);
        assertEquals(0,MockTransport.volumeAtDispatch);
        meta(player,"track1","朝の曲","A");MockTransport.onPlay=()->selectedSong(player);
        advance(4000);assertSongAudible(player);s.finishAlarm(false);assertNull(s.current);
    }

    @Test public void exactQueueIdWithMissingTitleCanSelectUnderMuteButContradictoryExplicitArtistCannot(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        MockController shadow=org.robolectric.shadow.api.Shadow.extract(player);
        MusicChoice selected=myList();
        Bundle incorrect=new Bundle();incorrect.putCharSequence(MediaMetadata.METADATA_KEY_ARTIST,"別の歌手");
        shadow.queue=java.util.List.of(new MediaSession.QueueItem(new MediaDescription.Builder()
            .setMediaId("track1").setTitle("朝の曲").setSubtitle("A").setExtras(incorrect).build(),7));
        assertEquals(MediaSession.QueueItem.UNKNOWN_ID,selected.queueId(player,0));
        shadow.queue=java.util.List.of(new MediaSession.QueueItem(new MediaDescription.Builder()
            .setMediaId("track1").build(),11));
        assertEquals(11,selected.queueId(player,0));
        meta(player,"wrong","朝の曲","別の歌手");assertTrue(selected.startIndex(player,null)<0);
    }

    @Test public void twoStalledAppleSessionsCannotHideAThirdReadyHandsetWhileScreenIsOff(){
        MediaController first=apple(PlaybackState.STATE_BUFFERING);meta(first,"old1","前の曲","B");
        MediaController stalled=apple(PlaybackState.STATE_BUFFERING);meta(stalled,"old2","停止中の曲","C");
        MediaController phone=apple(PlaybackState.STATE_PAUSED);meta(phone,"old3","以前の再生","D");
        var manager=Shadows.shadowOf(c.getSystemService(MediaSessionManager.class));
        manager.clearControllers();manager.addController(first);manager.addController(stalled);
        screenOff();fire(pinned());s.sound.sessions.browserPlayer=phone;
        MockTransport.onMediaId=()->{if(s.sound.controller==phone)selectedSong(phone);};
        MockTransport.onSearch=()->{if(s.sound.controller==phone)selectedSong(phone);};
        advance(17000);assertSongAudible(phone);assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        s.finishAlarm(false);assertNull(s.current);
    }
    @Test @Config(shadows=UnavailableSystemTone.class)
    public void aBufferingBundledAlarmRecoversWhileThePlayerStillClaimsPlaying(){
        var info=new org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(2000,5);
        info.scheduleBufferUnderrunAtOffset(450,20000);
        org.robolectric.shadows.ShadowMediaPlayer.addMediaInfo(bundledAlarmSource(),info);
        start(alarm(""));MediaPlayer original=s.sound.tone;advance(700);
        assertTrue(original.isPlaying());assertFalse(Shadows.shadowOf(original).isReallyPlaying());
        org.robolectric.shadows.ShadowMediaPlayer.addMediaInfo(bundledAlarmSource(),
            new org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(2000,5));
        advance(4500);assertTrue("an independent alarm signal covered the underrun",generatedAlarmSignals()>0);
        assertNotSame(original,s.sound.tone);assertTrue(Shadows.shadowOf(s.sound.tone).isReallyPlaying());
    }

    @Test @Config(shadows=UnavailableSystemTone.class)
    public void transientLocalBufferingCanResumeTheSameAlarmPlayer(){
        var info=new org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(9000,5);
        info.scheduleBufferUnderrunAtOffset(450,550);
        org.robolectric.shadows.ShadowMediaPlayer.addMediaInfo(bundledAlarmSource(),info);
        start(alarm(""));MediaPlayer original=s.sound.tone;advance(500);
        assertTrue(original.isPlaying());assertFalse(Shadows.shadowOf(original).isReallyPlaying());
        advance(3400);assertSame(original,s.sound.tone);assertTrue(Shadows.shadowOf(original).isReallyPlaying());
        assertEquals(0,generatedAlarmSignals());
    }

    @Implements(RingtoneManager.class)
    public static class DelayedSystemToneManager {
        @Implementation protected static android.net.Uri getActualDefaultRingtoneUri(Context c,int type){return null;}
        @Implementation protected static Ringtone getRingtone(Context c,android.net.Uri uri){
            return org.robolectric.util.ReflectionHelpers.callConstructor(Ringtone.class,
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(Context.class,c),
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(boolean.class,false));
        }
    }
    @Implements(Ringtone.class)
    public static class DelayedSystemTone {
        static int delay;
        long requestTime=-1;
        @Implementation protected void setAudioAttributes(AudioAttributes attrs){}
        @Implementation protected void setLooping(boolean loop){}
        @Implementation protected void setVolume(float gain){}
        @Implementation protected void play(){requestTime=SystemClock.elapsedRealtime();}
        @Implementation protected void stop(){requestTime=-1;}
        @Implementation protected boolean isPlaying(){
            return requestTime>=0 && SystemClock.elapsedRealtime()-requestTime>=delay;
        }
    }

    @Test @Config(shadows={DelayedSystemToneManager.class,DelayedSystemTone.class})
    public void aSlowSystemRingtoneCanStartWhileTheNativeSignalCoversIt(){
        DelayedSystemTone.delay=2200;
        org.robolectric.shadows.ShadowMediaPlayer.addException(bundledAlarmSource(),
            new java.io.IOException("decoder disconnected"));
        start(alarm(""));Ringtone first=s.sound.systemTone;assertNotNull(first);
        advance(1500);assertTrue(generatedAlarmSignals()>0);
        advance(2200);assertSame("the service needs time to finish starting",first,s.sound.systemTone);
        assertTrue(first.isPlaying());int signals=generatedAlarmSignals();
        advance(3500);assertEquals(signals,generatedAlarmSignals());
        s.finishAlarm(false);assertFalse(first.isPlaying());
    }

    @Test @Config(shadows={DelayedSystemToneManager.class,DelayedSystemTone.class})
    public void aSystemRingtoneThatNeverStartsIsRetriedAndStopsWithTheAlarm(){
        DelayedSystemTone.delay=60000;
        org.robolectric.shadows.ShadowMediaPlayer.addException(bundledAlarmSource(),
            new java.io.IOException("decoder disconnected"));
        start(alarm(""));Ringtone first=s.sound.systemTone;assertNotNull(first);
        advance(6100);assertNotSame(first,s.sound.systemTone);assertFalse(first.isPlaying());
        int signals=generatedAlarmSignals();assertTrue(signals>=3);
        s.finishAlarm(false);advance(6100);assertEquals(signals,generatedAlarmSignals());
    }
    @Implements(android.provider.Settings.Global.class)
    public static class RecoveringBootCount extends org.robolectric.shadows.ShadowSettings.ShadowGlobal{
        static boolean unavailable;
        @Implementation protected static int getInt(ContentResolver resolver,String name,int fallback){
            if(unavailable && android.provider.Settings.Global.BOOT_COUNT.equals(name))
                throw new IllegalStateException("settings provider restarting");
            try{return android.provider.Settings.Global.getInt(resolver,name);}
            catch(android.provider.Settings.SettingNotFoundException absent){return fallback;}
        }
    }

    @Test @Config(shadows={RecoveringBootCount.class,HandoffPause.class})
    public void unavailableBootCountDoesNotSilenceTwoScheduledAppleAlarmsAndAQueuedTimer() throws Exception{
        screenOff();MediaController player=apple(PlaybackState.STATE_PAUSED);
        HandoffPause.first=player.getTransportControls();HandoffPause.firstPauses=0;
        HandoffPause.onFirstPause=()->setState(player,PlaybackState.STATE_PAUSED);
        Alarm first=alarm("A"),second=alarm("B");
        for(Alarm item:new Alarm[]{first,second}){
            item.choice=new MusicChoice(item.playlist,"",java.util.List.of(new MusicChoice.Track(item.id,item.playlist,"歌手")));
            Timetable.store(c,item);
        }
        java.util.List<String> played=new java.util.ArrayList<>();
        MockTransport.onMediaId=()->{
            String id=MockTransport.lastId;assertTrue(first.id.equals(id)||second.id.equals(id));
            assertEquals(0,MockTransport.volumeAtDispatch);played.add(id);
            meta(player,id,first.id.equals(id)?"A":"B","歌手");setState(player,PlaybackState.STATE_PLAYING);
        };
        Countdown timer=Countdown.read(c);assertTrue(timer.start(c,1000));
        AlarmManager manager=c.getSystemService(AlarmManager.class);
        s=Robolectric.buildService(RingService.class).create().get();
        try{
            RecoveringBootCount.unavailable=true;
            sendBookedClock(manager,first);sendBookedClock(manager,second);
            advance(Math.toIntExact(timer.deadline-SystemClock.elapsedRealtime()));
            var expiry=Shadows.shadowOf(manager).getScheduledAlarms().stream().filter(b->
                Countdown.ID.equals(Shadows.shadowOf(b.operation).getSavedIntent().getStringExtra("id"))).findFirst().get();
            manager.cancel(expiry.operation);expiry.operation.send();
            s.onStartCommand(Shadows.shadowOf(s).getNextStartedService(),0,2);
            assertEquals(Alarm.WAITING_FOR_SPEAKER,Countdown.read(c).soundSince);
            advance(3500);assertSongAudible(player);assertEquals(first.id,s.current.id);
            s.finishAlarm(false);advance(3500);assertSongAudible(player);assertEquals(second.id,s.current.id);
        }finally{RecoveringBootCount.unavailable=false;}
        s.finishAlarm(false);advance(750);assertEquals(Countdown.ID,s.current.id);
        assertTrue(s.sound.tone.isPlaying());assertEquals(java.util.List.of(first.id,second.id),played);
        s.finishAlarm(false);assertNull(s.current);assertEquals(Countdown.IDLE,Countdown.read(c).phase);
    }

    @Test public void failedAppleSessionCannotConsumeTheRemainingTimeOfALateScreenOffSnooze(){
        MediaController first=apple(PlaybackState.STATE_PAUSED),second=apple(PlaybackState.STATE_PAUSED);
        MediaSessionManager sessions=c.getSystemService(MediaSessionManager.class);
        var manager=Shadows.shadowOf(sessions);manager.clearControllers();manager.addController(first);manager.addController(second);
        var players=sessions.getActiveSessions(new ComponentName(c,PlaybackAccess.class));
        MediaController failed=players.get(0),phone=players.get(1);
        setState(failed,PlaybackState.STATE_ERROR);meta(failed,"failed","再生できなかった曲","別の歌手");
        meta(phone,"old","前の曲","B");
        MockTransport.onMediaId=()->{if(s.sound.controller==phone)selectedSong(phone);};
        MockTransport.onSearch=()->{if(s.sound.controller==phone)selectedSong(phone);};
        screenOff();Alarm late=pinned();Timetable.cancel(c,late);
        late.snoozeNumber=Alarm.SNOOZE_LIMIT;late.due=System.currentTimeMillis()-Alarm.SNOOZE_RING+11000;
        Timetable.install(c,late);start(late);advance(6500);
        assertSongAudible(phone);assertTrue(s.current.snoozeNumber==Alarm.SNOOZE_LIMIT);
        s.finishAlarm(false);assertNull(s.current);
    }

    @Test public void onlyLocalAppleSessionMayRecoverFromItsPreviousErrorOnNewSelection(){
        MediaController phone=apple(PlaybackState.STATE_ERROR);meta(phone,"failed","前の曲","B");
        MockTransport.onMediaId=()->selectedSong(phone);
        screenOff();start(pinned());advance(4000);assertSongAudible(phone);
        s.finishAlarm(false);assertNull(s.current);
    }
    @Implements(NotificationManager.class)
    public static class FailingOptionalQuietChannel extends org.robolectric.shadows.ShadowNotificationManager{
        static boolean refuseLookup,refuseCreate;
        @Implementation @Override protected NotificationChannel getNotificationChannel(String id){
            if(refuseLookup && RingService.CHANNEL.equals(id))throw new IllegalStateException("channel lookup unavailable");
            return super.getNotificationChannel(id);
        }
        @Implementation @Override protected void createNotificationChannel(NotificationChannel channel){
            if(refuseCreate && (RingService.CHANNEL+"_no_vibration").equals(channel.getId()))
                throw new SecurityException("optional channel registration refused");
            super.createNotificationChannel(channel);
        }
    }

    private void checkOptionalClockChannelFailure(boolean lookup){
        NotificationManager manager=c.getSystemService(NotificationManager.class);
        NotificationChannel primary=new NotificationChannel(RingService.CHANNEL,"既存のアラーム",NotificationManager.IMPORTANCE_HIGH);
        primary.setSound(null,null);primary.enableVibration(true);manager.createNotificationChannel(primary);
        Alarm target=alarm("");target.vibrate=false;Timetable.store(c,target);
        FailingOptionalQuietChannel.refuseLookup=lookup;FailingOptionalQuietChannel.refuseCreate=!lookup;
        try{
            screenOff();start(target);advance(150);
            assertNotNull("optional notification channel cannot cancel ringing",s.current);
            assertEquals(WakeAudio.Result.TONE,s.sound.state);assertTrue(s.sound.tone.isPlaying());
            Notification notice=timerNotice(RingService.NOTICE);assertNotNull(notice);
            assertEquals(RingService.CHANNEL,notice.getChannelId());
            assertFalse(Shadows.shadowOf(c.getSystemService(VibratorManager.class).getDefaultVibrator()).isVibrating());
            s.finishAlarm(false);
        }finally{FailingOptionalQuietChannel.refuseLookup=false;FailingOptionalQuietChannel.refuseCreate=false;}
    }

    @Test @Config(shadows=FailingOptionalQuietChannel.class)
    public void quietClockRingsWhenTheOptionalChannelLookupIsUnavailable(){checkOptionalClockChannelFailure(true);}

    @Test @Config(shadows=FailingOptionalQuietChannel.class)
    public void quietClockRingsWhenTheOptionalChannelCreationIsRefused(){checkOptionalClockChannelFailure(false);}

    @Test public void quietClockNeverUsesAnAlternateChannelToBypassABlockedOriginal(){
        NotificationManager manager=c.getSystemService(NotificationManager.class);
        NotificationChannel blocked=new NotificationChannel(RingService.CHANNEL,"無効",NotificationManager.IMPORTANCE_NONE);
        blocked.enableVibration(true);manager.createNotificationChannel(blocked);
        assertEquals(RingService.CHANNEL,TimerNotifications.channelForVibration(c,RingService.CHANNEL,false));
        assertNull(manager.getNotificationChannel(RingService.CHANNEL+"_no_vibration"));
    }

    @Test @Config(shadows=FailingOptionalQuietChannel.class)
    public void aRegistrationRefusalPreservesAnAlreadyInstalledQuietChannel(){
        NotificationManager manager=c.getSystemService(NotificationManager.class);
        String id=RingService.CHANNEL,quiet=id+"_no_vibration";
        NotificationChannel original=new NotificationChannel(id,"既存",NotificationManager.IMPORTANCE_HIGH);
        original.enableVibration(true);manager.createNotificationChannel(original);
        manager.createNotificationChannel(new NotificationChannel(quiet,"既存の静音",NotificationManager.IMPORTANCE_NONE));
        FailingOptionalQuietChannel.refuseCreate=true;
        try{assertEquals(quiet,TimerNotifications.channelForVibration(c,id,false));}
        finally{FailingOptionalQuietChannel.refuseCreate=false;}
    }

    @Test public void rememberingAnotherHandsetsOldPositionCannotUnmuteTheOriginalPlayersPreviousSong(){
        MediaController first=apple(PlaybackState.STATE_PAUSED),second=apple(PlaybackState.STATE_PAUSED);
        meta(first,"old-first","前の収録","B");meta(second,"old-second","別の収録","C");
        Shadows.shadowOf(first).setPlaybackState(new PlaybackState.Builder().setState(
            PlaybackState.STATE_PAUSED,67000,0,SystemClock.elapsedRealtime()).build());
        Shadows.shadowOf(second).setPlaybackState(new PlaybackState.Builder().setState(
            PlaybackState.STATE_PAUSED,41000,0,SystemClock.elapsedRealtime()).build());
        var sessions=Shadows.shadowOf(c.getSystemService(MediaSessionManager.class));
        sessions.clearControllers();sessions.addController(first);
        screenOff();fire(pinned());s.sound.sessions.browserPlayer=second;
        advance(9000);assertSame("the alternate local session was also asked to select",second,s.sound.controller);
        meta(first,"track1","朝の曲","A");simulateOutput(first,PlaybackState.STATE_PLAYING);
        Shadows.shadowOf(first).setPlaybackState(new PlaybackState.Builder().setState(
            PlaybackState.STATE_PLAYING,67000,1,SystemClock.elapsedRealtime()).build());
        advance(2800);assertSame(first,s.sound.controller);
        assertEquals("metadata switched but the original handset still has its old playhead",0,
            c.getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_MUSIC));
        assertNotEquals(WakeAudio.Result.MUSIC,s.sound.state);
        setState(first,PlaybackState.STATE_PLAYING);advance(3000);assertSongAudible(first);
        s.finishAlarm(false);assertNull(s.current);
    }
}

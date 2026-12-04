package app.hiro.clock;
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

@RunWith(RobolectricTestRunner.class) @Config(sdk=35,shadows={AlarmIntegrationTest.MockTransport.class})
public class AlarmIntegrationTest {
    Context c; RingService s;
    final long now=System.currentTimeMillis();
    @Before public void init(){MockTransport.pauses=0;c=RuntimeEnvironment.getApplication();Timetable.prefs(c).edit().clear().commit();
        android.net.Uri sound=android.net.Uri.parse("android.resource://"+c.getPackageName()+"/"+R.raw.wake_tone);
        org.robolectric.shadows.ShadowMediaPlayer.addMediaInfo(
          org.robolectric.shadows.util.DataSource.toDataSource(c,sound),new org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(2000,5));
        Shadows.shadowOf(c.getSystemService(UserManager.class)).setUserUnlocked(true);}
    @After public void end(){if(s!=null)s.onDestroy();}
    Alarm alarm(String playlist){
        Alarm a=Alarm.fresh();a.hour=7;a.minute=30;a.playlist=playlist;a.due=now;a.enabled=true;Timetable.install(c,a);return a;
    }
    void start(Alarm a){
        if(s==null)s=Robolectric.buildService(RingService.class).create().get();
        s.onStartCommand(Timetable.identity(c,RingService.class,Timetable.FIRE,a.id,a.due),0,1);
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
    @Test public void missingAppleUsesToneAndStopClearsOneShot(){
        Alarm a=alarm("朝の曲");start(a);assertNotNull(s.sound);assertEquals(WakeAudio.Result.TONE,s.sound.state);
        assertNotNull(s.sound.tone);
        assertEquals(android.media.AudioAttributes.USAGE_ALARM,Shadows.shadowOf(s.sound.tone).getAudioAttributes().getUsage());
        WakeAudio old=s.sound;s.finishAlarm(false);assertEquals(WakeAudio.Result.ENDED,old.state);
        assertNull(old.tone);assertFalse(Timetable.load(c,a.id).enabled);
    }
    @Test public void snoozeIsFiveMinutesAndOldDismissIsIgnored(){
        Alarm a=alarm("");start(a);long stamp=s.current.ringing;long before=System.currentTimeMillis();s.finishAlarm(true);
        Alarm saved=Timetable.load(c,a.id);assertTrue(saved.enabled && saved.snoozed);
        assertTrue(saved.due>=before+300000 && saved.due<=System.currentTimeMillis()+300000);
        assertFalse(Timetable.finish(c,a.id,stamp,false,before));assertTrue(Timetable.load(c,a.id).snoozed);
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
        Timetable.reconcile(c,false);
        assertTrue(Timetable.load(c,a.id).due>now);assertFalse(Timetable.load(c,old.id).enabled);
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
        setState(controller,initial);
        Shadows.shadowOf(c.getSystemService(MediaSessionManager.class)).addController(controller);
        return controller;
    }
    void setState(MediaController controller,int state){
        Shadows.shadowOf(controller).setPlaybackState(new PlaybackState.Builder().setState(state,0,1).build());
    }
    void advance(int ms){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));}
    @Test public void appleStartsAndSnoozePausesOnlyItsSession(){
        MediaController ctrl=apple(PlaybackState.STATE_PAUSED);
        c.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC,5,0);
        start(alarm("朝"));assertEquals(WakeAudio.Result.WAITING,s.sound.state);advance(1200);assertTrue(s.sound.requestSent);
        setState(ctrl,PlaybackState.STATE_PLAYING);advance(700);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        WakeAudio old=s.sound;assertSame(ctrl,old.owned);s.finishAlarm(true);
        assertEquals(WakeAudio.Result.ENDED,old.state);
        assertEquals(1,MockTransport.pauses);
    }
    @Test public void silentMediaFallsBackWithinSevenSeconds(){
        MediaController ctrl=apple(PlaybackState.STATE_PAUSED);
        c.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC,0,0);
        start(alarm("朝"));advance(1200);setState(ctrl,PlaybackState.STATE_PLAYING);advance(6000);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);assertNotNull(s.sound.tone);assertTrue(MockTransport.pauses>=1);
    }
    @Test public void unresponsiveAppleFallsBackAndStreamLossTriggersTone(){
        MediaController ctrl=apple(PlaybackState.STATE_PAUSED);start(alarm("朝"));advance(14000);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);s.finishAlarm(false);
        c.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC,5,0);
        start(alarm("朝"));advance(1200);setState(ctrl,PlaybackState.STATE_PLAYING);advance(600);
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
        start(alarm("朝"));advance(1200);setState(player,PlaybackState.STATE_PLAYING);advance(600);
        setState(player,PlaybackState.STATE_BUFFERING);advance(7000);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);assertEquals(0,MockTransport.pauses);
        setState(player,PlaybackState.STATE_PLAYING);advance(1000);assertSame(player,s.sound.owned);
    }
    @Test public void latePlayingStateAfterConnectionDoesNotStopSong(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        c.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC,5,0);
        start(alarm("朝"));advance(1200);setState(player,PlaybackState.STATE_CONNECTING);advance(9500);
        setState(player,PlaybackState.STATE_PLAYING);advance(900);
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
        advance(900);assertEquals(WakeAudio.Result.MUSIC,s.sound.state);assertSame(player,s.sound.owned);
        s.finishAlarm(false);assertEquals(1,MockTransport.pauses);
    }
    @Test public void reselectingSameTrackRecognizesPositionReset(){
        MediaController player=apple(PlaybackState.STATE_PLAYING);
        c.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC,5,0);
        advance(4000);start(alarm("朝"));advance(1200);
        // Same track and reported position, but the new position anchor restarts playback.
        setState(player,PlaybackState.STATE_PLAYING);advance(600);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);assertSame(player,s.sound.owned);
    }
    @Test public void foregroundDoesNotRepeatSearchDuringStartup(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        c.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC,5,0);
        start(alarm("朝"));advance(1200);assertTrue(s.sound.requestSent);
        Activity screen=Robolectric.buildActivity(Activity.class).setup().get();
        assertNotNull(Shadows.shadowOf(s).getNextStartedActivity());
        s.sound.launch(screen,true);
        assertNull(Shadows.shadowOf(screen).getNextStartedActivity());
        setState(player,PlaybackState.STATE_BUFFERING);advance(5200);
        s.sound.launch(screen,true);assertNull(Shadows.shadowOf(screen).getNextStartedActivity());
    }
    @Test public void stuckBufferingStillUsesAlarmTone(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        c.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC,5,0);
        start(alarm("朝"));advance(1200);setState(player,PlaybackState.STATE_PLAYING);advance(500);
        setState(player,PlaybackState.STATE_BUFFERING);advance(22300);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);assertNotNull(s.sound.tone);
    }
    @Test public void startupWaitIsBoundedEvenWhileConnecting(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        c.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC,5,0);
        start(alarm("朝"));advance(1200);setState(player,PlaybackState.STATE_CONNECTING);advance(21500);
        assertEquals(WakeAudio.Result.TONE,s.sound.state);
    }
    @Implements(MediaController.TransportControls.class)
    public static class MockTransport {
        static int pauses;
        @Implementation protected void pause(){pauses++;}
    }
    @Test public void editorAndListOpen(){
        MainActivity list=Robolectric.buildActivity(MainActivity.class).setup().get();assertNotNull(list.body);
        Editor editor=Robolectric.buildActivity(Editor.class).setup().get();assertNotNull(editor.playlist);
        assertTrue(editor.enabled.isChecked());
    }
}

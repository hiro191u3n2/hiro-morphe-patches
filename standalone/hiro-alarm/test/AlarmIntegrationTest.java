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

@RunWith(RobolectricTestRunner.class) @Config(sdk=35,shadows={AlarmIntegrationTest.MockTransport.class,AlarmIntegrationTest.MockController.class})
public class AlarmIntegrationTest {
    Context c; RingService s;
    final long now=System.currentTimeMillis();
    @Before public void init(){MockTransport.seeks=0;MockTransport.onSeek=null;MockTransport.preparedId=null;MockTransport.preparedQuery=null;MockTransport.pauses=0;MockTransport.searches=0;MockTransport.searchExtras=null;MockTransport.lastId=null;MockTransport.onMediaId=null;MockTransport.plays=0;MockTransport.onPlay=null;c=RuntimeEnvironment.getApplication();Timetable.prefs(c).edit().clear().commit();
        android.net.Uri sound=android.net.Uri.parse("android.resource://"+c.getPackageName()+"/"+R.raw.wake_tone);
        org.robolectric.shadows.ShadowMediaPlayer.addMediaInfo(
          org.robolectric.shadows.util.DataSource.toDataSource(c,sound),new org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(2000,5));
        Shadows.shadowOf(c.getSystemService(UserManager.class)).setUserUnlocked(true);}
    @After public void end(){if(s!=null)s.onDestroy();}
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
        ((MockController)org.robolectric.shadow.api.Shadow.extract(controller)).queueTitle="朝";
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
        assertEquals(RingActivity.class.getName(),Shadows.shadowOf(s.notification(true).fullScreenIntent)
            .getSavedIntent().getComponent().getClassName());
    }
    @Test public void foregroundEditorGoesStraightToRingingControls(){
        var editor=Robolectric.buildActivity(Editor.class).setup();
        editor.windowFocusChanged(true);start(alarm(""));
        Intent shown=Shadows.shadowOf(editor.get()).getNextStartedActivity();
        assertNotNull(shown);assertEquals(RingActivity.class.getName(),shown.getComponent().getClassName());
        assertEquals(s.current.id,shown.getStringExtra("id"));assertEquals(s.current.ringing,shown.getLongExtra("stamp",0));
        editor.pause().stop().destroy();
    }
    @Test public void foregroundDoesNotRepeatSearchDuringStartup(){
        MediaController player=apple(PlaybackState.STATE_PAUSED);
        c.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC,5,0);
        start(alarm("朝"));advance(1200);assertTrue(s.sound.requestSent);
        var screen=openRing();
        assertNull(Shadows.shadowOf(s).getNextStartedActivity());
        screen.windowFocusChanged(true);
        setState(player,PlaybackState.STATE_BUFFERING);advance(7000);
        screen.windowFocusChanged(false);screen.windowFocusChanged(true);
        assertEquals(1,MockTransport.searches);
        assertNull(Shadows.shadowOf(screen.get()).getNextStartedActivity());
        screen.pause().stop().destroy();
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
        start(pinned());var screen=openRing();RingActivity ring=screen.get();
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
        apple(PlaybackState.STATE_PAUSED);start(pinned());var screen=openRing();RingActivity ring=screen.get();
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
        MediaController player=apple(PlaybackState.STATE_PAUSED);start(pinned());var screen=openRing();
        meta(player,"track1","朝の曲","A");setState(player,PlaybackState.STATE_PLAYING);advance(2300);
        assertEquals(WakeAudio.Result.MUSIC,s.sound.state);
        java.util.ArrayList<android.view.View> matches=new java.util.ArrayList<>();
        screen.get().getWindow().getDecorView().findViewsWithText(matches,"停止",android.view.View.FIND_VIEWS_WITH_TEXT);
        assertTrue(matches.stream().anyMatch(v->v instanceof android.widget.Button && v.performClick()));
        Intent stop=Shadows.shadowOf(screen.get()).getNextStartedService();
        assertNotNull(stop);assertEquals(Timetable.STOP,stop.getAction());
        s.onStartCommand(stop,0,2);assertNull(s.current);assertEquals(1,MockTransport.pauses);
        screen.pause().stop().destroy();
    }
    @Test public void leavingOrStoppingRingControlsCancelsAnyScreenHandoff(){
        apple(PlaybackState.STATE_PAUSED);start(pinned());var screen=openRing();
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
        static int seeks; static Runnable onSeek; static String preparedId,preparedQuery; static Bundle searchExtras; static Runnable onMediaId,onPlay; static int searches, pauses, plays, volumeAtDispatch; static String lastId;
        static void observeVolume(){
            volumeAtDispatch=RuntimeEnvironment.getApplication().getSystemService(AudioManager.class)
                .getStreamVolume(AudioManager.STREAM_MUSIC);
        }
        @Implementation protected void seekTo(long position){assertEquals(0,position);observeVolume();seeks++;if(onSeek!=null)onSeek.run();}
        @Implementation protected void prepareFromMediaId(String id,Bundle extras){observeVolume();preparedId=id;}
        @Implementation protected void prepareFromSearch(String query,Bundle extras){observeVolume();preparedQuery=query;}
        @Implementation protected void playFromSearch(String text,Bundle extras){observeVolume();searches++;searchExtras=extras;}
        @Implementation protected void playFromMediaId(String id,Bundle extras){observeVolume();lastId=id;if(onMediaId!=null)onMediaId.run();}
        @Implementation protected void play(){plays++;if(onPlay!=null)onPlay.run();}
        @Implementation protected void pause(){pauses++;}
    }
    Editor openFromWidget(Alarm a){
        Intent intent=Shadows.shadowOf(Timetable.editor(c,a.id)).getSavedIntent();
        assertEquals(Editor.class.getName(),intent.getComponent().getClassName());
        return Robolectric.buildActivity(Editor.class,intent).setup().get();
    }
    android.widget.Button editorButton(Editor e,String text){
        java.util.ArrayList<android.view.View> matches=new java.util.ArrayList<>();
        e.getWindow().getDecorView().findViewsWithText(matches,text,android.view.View.FIND_VIEWS_WITH_TEXT);
        for(android.view.View view:matches)if(view instanceof android.widget.Button &&
            text.contentEquals(((android.widget.Button)view).getText()))return (android.widget.Button)view;
        throw new AssertionError(text);
    }
    @Test public void widgetOpensDirectWheelsAndSaveReschedulesItsAlarm(){
        Alarm a=pinned();a.days=31;Timetable.store(c,a);
        Editor e=openFromWidget(a);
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
    @Test public void editorAndListOpen(){
        MainActivity list=Robolectric.buildActivity(MainActivity.class).setup().get();assertNotNull(list.body);
        Editor editor=Robolectric.buildActivity(Editor.class).setup().get();assertNotNull(editor.playlist);
        assertTrue(editor.enabled.isChecked());
    }
}

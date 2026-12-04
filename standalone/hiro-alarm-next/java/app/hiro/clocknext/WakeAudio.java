package app.hiro.clocknext;

import android.app.NotificationManager;
import android.content.*;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.*;
import android.media.browse.MediaBrowser;
import android.media.session.*;
import android.net.Uri;
import android.os.*;
import android.view.KeyEvent;
import java.util.ArrayDeque;

final class WakeAudio {
    enum Result { WAITING, MUSIC, TONE, ENDED }
    final RingService owner;
    final String playlist;
    MusicChoice choice;
    final AlarmVolume volume;
    NamedPlaylist resolver;
    boolean resolving, corrected, sentId, resumeTried;
    int currentTrack=-1, requestedTrack=0;
    boolean triedPrepare;
    boolean triedQueue, triedTrackId, triedWake, wokePlayer;
    long coldWakeAt=-1, nextQueueCheck;
    final java.util.Set<MediaSession.Token> commandedSessions=new java.util.HashSet<>();
    final MusicStartGate intro=new MusicStartGate();
    MediaSession.Token preparingSession;
    long prepareDeadline, firstCommandAt;
    long mismatchAt=-1;
    private long conflictSince=-1;
    private MediaSession.Token pausedConflict;
    private final java.util.Set<MediaSession.Token> manualPeers=new java.util.HashSet<>();
    final Handler h=new Handler(Looper.getMainLooper());
    final AudioManager audio;
    private static final long START_TIMEOUT = 12_000, LOAD_TIMEOUT = 20_000, STOP_TIMEOUT = 8_000;
    private static final long MUTE_TIMEOUT = 2_000, SEARCH_RETRY_DELAY = 3_000, SCREEN_RETRY_DELAY = 6_000;
    final AppleSessions sessions;
    Result state=Result.WAITING;
    final ArrayDeque<ComponentName> services=new ArrayDeque<>();
    ComponentName coldReceiver, coldService;
    boolean checkedButtonService, triedReceiver, triedLauncher;
    long launcherAt=-1, screenAttemptAt=-1;
    boolean retriedConnection;
    MediaBrowser browser;
    private long browserStarted;
    MediaController controller,owned;
    MediaPlayer tone;
    Ringtone systemTone;
    private ToneGenerator signal;
    private long prepareUntil;
    private boolean observedAlarmOutput, missingAlarmReport;
    private final Runnable checkTone=this::checkToneOutput;
    private final Runnable stalledToneBuffer=()->{if(tone!=null)recoverTone(tone);};
    private boolean retryToneVolume;
    final boolean preferBundledTone;
    private final long ringEndElapsed;
    private static final long TONE_RESERVE_MS=5000;
    boolean retriedSilentPlayer, retriedInterruptedOutput;
    long noOutputSince=-1;
    final Runnable outputDeadline=this::finishStalledStart;
    AudioFocusRequest toneFocus;
    private static int generation;
    private int run;
    boolean requestSent, triedScreen, searchActivityStarted, bundled, loading;
    long searchActivityAt=-1;
    boolean musicActiveAtStart;
    long sentAt, lastIdAt, lastPlaybackAt, mutedAt=-1;
    String fallbackReason="";
    long started, lostAt;
    final Runnable poll=this::inspect;
    WakeAudio(RingService owner,Alarm alarm){
        this.owner=owner;this.playlist=alarm.playlist;this.choice=alarm.choice;this.volume=new AlarmVolume(owner);sessions=new AppleSessions(owner);audio=owner.getSystemService(AudioManager.class);
        preferBundledTone=TimerNotifications.lockedOrAsleep(owner);
        ringEndElapsed=SystemClock.elapsedRealtime()+Math.max(0,alarm.ringDuration()-alarm.soundAge(owner,System.currentTimeMillis()));
    }
    static void userPreview(){generation++;}
    static boolean hasAccess(Context c){
        try{
            return c.getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(
                new ComponentName(c,PlaybackAccess.class));
        }catch(RuntimeException unavailable){return false;}
    }
    private boolean unlocked(){
        try{return owner.getSystemService(UserManager.class).isUserUnlocked();}
        catch(RuntimeException unavailable){return false;}
    }
    void start(){start(false);}
    void start(boolean userRetry){
        started=SystemClock.elapsedRealtime();
        if(playlist.isEmpty()){fallback("");return;}
        if(!unlocked()){fallback("再起動後の初回ロック解除前");return;}
        // A late delivery or process restart may leave less time than Apple needs to connect.
        long connectionBudget=ringEndElapsed-started-TONE_RESERVE_MS;
        if(connectionBudget<=0){fallback("鳴動終了まで残りわずか");return;}
        h.postDelayed(outputDeadline,Math.min(connectionBudget,LOAD_TIMEOUT+START_TIMEOUT));
        try{startApple(userRetry);}
        catch(RuntimeException unavailable){
            android.util.Log.w("WakeAudio","Apple Music startup unavailable",unavailable);
            fallback("Apple Musicの接続を開始できませんでした");
        }
    }
    private void startApple(boolean userRetry){
        // A local timer may take the speaker while an earlier Apple request is still in flight.
        run=++generation;
        sessions.access=hasAccess(owner);
        musicActiveAtStart=musicActive();
        controller=sessions.current(false,null);
        findBrowserServices();
        PackageManager pm=owner.getPackageManager();
        if(controller==null && services.isEmpty() && AppleMusicRequest.playlist(playlist).resolveActivity(pm)==null &&
                pm.getLaunchIntentForPackage(AppleMusicRequest.PLAYER)==null &&
                (choice==null || unavailablePlayerPackage(pm))){
            fallback("Apple Musicを開けませんでした");return;
        }
        resolving=choice==null && !services.isEmpty();
        // Allow the audio service to apply mute before even connecting to a cold player.
        volume.silenceUnverifiedMusic();
        h.postDelayed(()->{
            if(state!=Result.WAITING)return;
            connectNext();
            if(userRetry && controller==null)tryVisibleAlarm(SystemClock.elapsedRealtime());
            inspect();
        },180);
    }
    private static boolean unavailablePlayerPackage(PackageManager pm){
        try{
            android.content.pm.ApplicationInfo app=pm.getApplicationInfo(AppleMusicRequest.PLAYER,0);
            int setting=pm.getApplicationEnabledSetting(AppleMusicRequest.PLAYER);
            return !app.enabled || setting==PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
                setting==PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER ||
                setting==PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED;
        }catch(PackageManager.NameNotFoundException removed){return true;}
        catch(RuntimeException temporarilyUnavailable){return false;}
    }
    private void findBrowserServices(){
        for(ResolveInfo info:MusicPicker.services(owner)){
            if(info.serviceInfo!=null && info.serviceInfo.exported &&
                    AppleMusicRequest.PLAYER.equals(info.serviceInfo.packageName)){
                ComponentName component=new ComponentName(info.serviceInfo.packageName,info.serviceInfo.name);
                if(!services.contains(component))services.add(component);
            }
        }
    }
    private void retryConnection(){
        if(retriedConnection)return;
        retriedConnection=true;
        if(services.isEmpty())findBrowserServices();
        connectNext();
    }
    private void disconnectBrowser(){
        MediaBrowser old=browser;browser=null;
        if(resolver!=null){resolver.close();resolver=null;}
        if(old!=null)try{old.disconnect();}catch(RuntimeException unavailable){}
    }
    private void connectNext(){
        if(browser!=null)sessions.browserPlayer=null;
        disconnectBrowser();
        while(!services.isEmpty()){
            BrowserConnection callback=new BrowserConnection();
            try{
                callback.client=new MediaBrowser(owner,services.removeFirst(),callback,null);
                browser=callback.client;browserStarted=SystemClock.elapsedRealtime();browser.connect();return;
            }catch(RuntimeException unavailable){browser=null;}
        }
        resolving=false;
    }
    private final class BrowserConnection extends MediaBrowser.ConnectionCallback{
        MediaBrowser client;
        @Override public void onConnected(){
            if(browser!=client || state==Result.TONE || state==Result.ENDED)return;
            try{
                sessions.browserPlayer=new MediaController(owner,client.getSessionToken());
                controller=sessions.current(requestSent,owned);
                if(choice==null && state==Result.WAITING){
                    if(resolver!=null)resolver.close();
                    resolver=new NamedPlaylist(client,playlist,found->{
                        if(browser!=client || state!=Result.WAITING)return;
                        if(found==null && !services.isEmpty()){
                            connectNext();return;
                        }
                        resolving=false;
                        if(found!=null){
                            choice=found;
                            if(requestSent && !(isPlaying(controller) && selection(controller)>=0)){
                                requestSent=false;triedPrepare=false;preparingSession=null;
                            }
                        }
                        playFromSession();
                    });
                    resolver.start();
                }else playFromSession();
            }catch(RuntimeException unavailable){onConnectionFailed();}
        }
        @Override public void onConnectionSuspended(){
            if(browser==client)sessions.browserPlayer=null;
        }
        @Override public void onConnectionFailed(){
            if(browser!=client)return;
            sessions.browserPlayer=null;browser=null;
            try{client.disconnect();}catch(RuntimeException unavailable){}
            if(state==Result.WAITING)connectNext();
        }
    }
    private static boolean isPlaying(MediaController c){
        return AppleSessions.state(c)==PlaybackState.STATE_PLAYING;
    }
    private void sent(){
        lastPlaybackAt=SystemClock.elapsedRealtime();
        if(!requestSent){sentAt=lastPlaybackAt;resumeTried=false;}
        requestSent=true;
        if(controller!=null && commandedSessions.add(controller.getSessionToken()))
            firstCommandAt=SystemClock.elapsedRealtime();
    }
    private long lastStartRequest(){
        return Math.max(lastPlaybackAt,Math.max(sentAt,Math.max(searchActivityAt,coldWakeAt)));
    }
    private void sentMediaId(){
        sentId=true;lastIdAt=SystemClock.elapsedRealtime();sent();
    }
    private boolean armMusicOutput(){
        intro.reset();
        if(controller!=null && selection(controller)<0)intro.rememberForeignPosition(controller,SystemClock.elapsedRealtime());
        return volume.silenceUnverifiedMusic();
    }

    // Prefer a preparation command when another song is paused. Preparation does not start playback.
    private boolean prepareBeforePlay(){
        long now=SystemClock.elapsedRealtime();
        if(preparingSession!=null){
            if(preparingSession.equals(controller.getSessionToken())){
                int state=AppleSessions.state(controller);
                if(selection(controller)>=0 && (state==PlaybackState.STATE_PAUSED || state==PlaybackState.STATE_PLAYING)){
                    preparingSession=null;
                    if(state==PlaybackState.STATE_PAUSED){
                        if(!armMusicOutput())return false;
                        controller.getTransportControls().play();
                    }
                    sent();resumeTried=true;return true;
                }
                if(now<prepareDeadline)return true;
            }
            preparingSession=null;
        }
        if(triedPrepare || AppleSessions.state(controller)!=PlaybackState.STATE_PAUSED || selection(controller)>=0)return false;
        triedPrepare=true;
        PlaybackState capabilities=controller.getPlaybackState();
        if(capabilities==null)return false;
        long actions=capabilities.getActions();
        String id=choice==null?"":choice.requestedId(requestedTrack,!corrected);
        boolean byId=!id.isEmpty() && (actions & PlaybackState.ACTION_PREPARE_FROM_MEDIA_ID)!=0;
        if(!byId && (actions & PlaybackState.ACTION_PREPARE_FROM_SEARCH)==0)return false;
        if(!armMusicOutput())return false;
        if(byId)controller.getTransportControls().prepareFromMediaId(id,null);
        else{
            Intent query=musicRequest();
            controller.getTransportControls().prepareFromSearch(query.getStringExtra(android.app.SearchManager.QUERY),query.getExtras());
        }
        preparingSession=controller.getSessionToken();
        prepareDeadline=now+1500;
        return true;
    }
    private void playFromSession(){
        if(state!=Result.WAITING||controller==null||requestSent||resolving)return;
        try{
            if(prepareBeforePlay())return;
            if(choice!=null && choice.sendId(controller,requestedTrack,!corrected,this::armMusicOutput)){
                triedTrackId=choice.requestedId(requestedTrack,!corrected).equals(choice.tracks.get(requestedTrack).id);
                sentMediaId();return;
            }
            // Some sessions handle search while publishing an empty action mask.
            sendSearch(musicRequest());
        }catch(RuntimeException ignored){}
    }
    private void sendSearch(Intent request){
        if(!armMusicOutput())return;
        controller.getTransportControls().playFromSearch(request.getStringExtra(android.app.SearchManager.QUERY),request.getExtras());
        sentId=false;sent();
    }
    // Media keys can restart a dormant player. Only use the route Android attributes to Apple.
    private boolean appleMediaKey(int code){
        if(!sessions.access)return false;
        try{
            MediaSessionManager manager=owner.getSystemService(MediaSessionManager.class);
            if(!AppleMusicRequest.PLAYER.equals(manager.getMediaKeyEventSessionPackageName()))return false;
            long time=SystemClock.uptimeMillis();
            audio.dispatchMediaKeyEvent(new KeyEvent(time,time,KeyEvent.ACTION_DOWN,code,0));
            audio.dispatchMediaKeyEvent(new KeyEvent(time,time,KeyEvent.ACTION_UP,code,0));
            return true;
        }catch(RuntimeException unavailable){return false;}
    }
    private boolean wakeApple(){
        if(!musicActiveAtStart && !musicActive() && appleMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY))return true;
        return wakeAppleReceiver();
    }
    private boolean wakeAppleReceiver(){
        triedReceiver=true;
        // The system's last media app can be a different player. Address only Apple's public receiver.
        PackageManager pm=owner.getPackageManager();
        Intent buttons=new Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(AppleMusicRequest.PLAYER);
        for(ResolveInfo info:pm.queryBroadcastReceivers(buttons,0)){
            ActivityInfo target=info.activityInfo;
            if(target==null || !target.exported || !target.enabled || !AppleMusicRequest.PLAYER.equals(target.packageName))continue;
            if(target.permission!=null && owner.checkSelfPermission(target.permission)!=PackageManager.PERMISSION_GRANTED)continue;
            ComponentName receiver=new ComponentName(target.packageName,target.name);
            if(sendAppleButton(receiver,KeyEvent.KEYCODE_MEDIA_PLAY)){coldReceiver=receiver;return true;}
        }
        return false;
    }
    private boolean sendAppleButton(ComponentName receiver,int code){
        long time=SystemClock.uptimeMillis();
        try{
            for(int action:new int[]{KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP})
                owner.sendBroadcast(new Intent(Intent.ACTION_MEDIA_BUTTON).setComponent(receiver)
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                    .putExtra(Intent.EXTRA_KEY_EVENT,new KeyEvent(time,time,action,code,0)));
            return true;
        }catch(SecurityException denied){return false;}
    }

    private void tryButtonService(long now){
        if(checkedButtonService || now-started<3500)return;
        checkedButtonService=true;
        Intent action=new Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(AppleMusicRequest.PLAYER);
        for(ResolveInfo info:owner.getPackageManager().queryIntentServices(action,0)){
            android.content.pm.ServiceInfo target=info.serviceInfo;
            if(target==null || !target.enabled || !target.exported || !AppleMusicRequest.PLAYER.equals(target.packageName))continue;
            if(target.permission!=null && owner.checkSelfPermission(target.permission)!=PackageManager.PERMISSION_GRANTED)continue;
            // Only a service explicitly declaring the media-button entry point and media playback.
            if((target.getForegroundServiceType() & android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)==0)continue;
            if(!volume.silenceUnverifiedMusic())return;
            ComponentName component=new ComponentName(target.packageName,target.name);
            try{
                if(owner.startForegroundService(buttonServiceIntent(component,KeyEvent.KEYCODE_MEDIA_PLAY))!=null){
                    coldService=component;wokePlayer=true;coldWakeAt=sentAt=now;
                    return;
                }
            }catch(RuntimeException unavailable){/* A device can decline background media starts. */}
        }
    }
    private static Intent buttonServiceIntent(ComponentName component,int code){
        return new Intent(Intent.ACTION_MEDIA_BUTTON).setComponent(component)
            .putExtra(Intent.EXTRA_KEY_EVENT,new KeyEvent(KeyEvent.ACTION_DOWN,code));
    }

    private void reconnectPlayer(long now){
        if(state!=Result.WAITING && state!=Result.MUSIC)return;
        if(controller==null){
            if(state==Result.MUSIC){
                // Give Android a chance to reconnect a suspended browser before replacing it.
                if(lostAt>0 && now-lostAt>=1500)retryConnection();
                return;
            }
            if(browser==null?now-started>=3500:now-browserStarted>=6500)retryConnection();
            if(sessions.remotePlayerPresent){
                if(now-started>=SCREEN_RETRY_DELAY)fallback("Apple Musicが外部機器で再生中です");
                return;
            }
            if(choice!=null && !requestSent && !triedWake && sessions.access && now-started>=1200
                    && volume.silenceUnverifiedMusic()){
                triedWake=true;
                wokePlayer=wakeApple();
                if(wokePlayer){sentAt=now;coldWakeAt=now;}
            }
            if(choice!=null && !requestSent && sessions.access){
                tryButtonService(now);
                // Neither global key dispatch nor an accepted service start confirms that Apple woke.
                if(wokePlayer && !triedReceiver && now-coldWakeAt>=2800 &&
                        !musicActive() && volume.silenceUnverifiedMusic())wakeAppleReceiver();
            }
            return;
        }
        if(wokePlayer && !requestSent && isPlaying(controller)){
            sessions.acceptSelection(controller);
            if(selection(controller)<0)pause(controller);
        }
        if(!requestSent)return;
        int playback=AppleSessions.state(controller);
        if(playback==PlaybackState.STATE_PLAYING && selection(controller)>=0)return;
        if(commandedSessions.contains(controller.getSessionToken())){
            if(state!=Result.WAITING || now-firstCommandAt<7000)return;
            MediaController alternate=sessions.current(true,null,p->!commandedSessions.contains(p.getSessionToken()) &&
                !AppleSessions.transitioning(AppleSessions.state(p)));
            if(alternate==null)return;
            if(AppleSessions.transitioning(AppleSessions.state(alternate)))return;
            controller=alternate;
            sessions.alternateSelection=alternate.getSessionToken();
            if(isPlaying(controller) && selection(controller)>=0)return;
        }else if(AppleSessions.transitioning(playback))return;
        // A different Apple session cannot complete a selection sent to its predecessor.
        if(state==Result.MUSIC){
            state=Result.WAITING;
            long budget=Math.min(STOP_TIMEOUT,ringEndElapsed-now-TONE_RESERVE_MS);
            if(budget<=0){fallback("鳴動終了まで残りわずか");return;}
            h.postDelayed(outputDeadline,budget);
        }
        intro.prepareNewPlayer();
        owned=null;requestSent=false;triedPrepare=false;triedQueue=false;triedTrackId=false;
        preparingSession=null;loading=false;lostAt=0;noOutputSince=-1;mismatchAt=-1;
    }
    private boolean retryRegisteredTrack(long now,int matched,int playerState){
        if(choice==null || controller==null || !requestSent || matched>=0 ||
                now-sentAt<SCREEN_RETRY_DELAY || AppleSessions.transitioning(playerState))return false;
        try{
            if(!triedQueue && now>=nextQueueCheck){
                nextQueueCheck=now+1000;
                long id=choice.queueId(controller,requestedTrack);
                if(id!=MediaSession.QueueItem.UNKNOWN_ID && armMusicOutput()){
                    triedQueue=true;
                    controller.getTransportControls().skipToQueueItem(id);
                    sentAt=now;resumeTried=false;mismatchAt=-1;sentId=false;
                    return true;
                }
            }
            // A saved track ID can still work when the playlist ID or title search is ignored.
            String trackId=choice.tracks.get(requestedTrack).id;
            if(!triedTrackId && !trackId.isEmpty() && armMusicOutput()){
                triedTrackId=true;
                controller.getTransportControls().playFromMediaId(trackId,null);
                resumeTried=false;mismatchAt=-1;sentMediaId();
                return true;
            }
            return false;
        }catch(RuntimeException unavailable){return false;}
    }

    private void cancelWake(){
        if(!wokePlayer)return;
        wokePlayer=false;
        // Resolve the route again: a remote session can appear between polling and Stop.
        MediaController live=sessions.current(true,controller);
        if(live!=null){
            // A targeted selection is cancelled by fallback/end on the identified player.
            if(!requestSent && sessions.attributable(live))pause(live);
            return;
        }
        if(sessions.remotePlayerPresent)return;
        if(coldService!=null){
            try{owner.startService(buttonServiceIntent(coldService,KeyEvent.KEYCODE_MEDIA_PAUSE));}catch(RuntimeException unavailable){}
            if(coldReceiver!=null)sendAppleButton(coldReceiver,KeyEvent.KEYCODE_MEDIA_PAUSE);
        }
        else if(coldReceiver!=null)sendAppleButton(coldReceiver,KeyEvent.KEYCODE_MEDIA_PAUSE);
        else appleMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE);
    }
    private int selection(MediaController player){
        if(choice!=null)return choice.startIndex(player,intro);
        try{
            String queue=NamedPlaylist.key(player.getQueueTitle());
            if(queue.isEmpty())return MusicChoice.PENDING;
            return NamedPlaylist.key(playlist).equals(queue)?0:MusicChoice.DIFFERENT;
        }catch(RuntimeException disconnected){return MusicChoice.PENDING;}
    }
    private Intent musicRequest(){
        return choice==null?AppleMusicRequest.playlist(playlist):AppleMusicRequest.song(choice.tracks.get(requestedTrack));
    }
    private boolean tryVisibleAlarm(long now){
        if(preparingSession!=null || (controller==null && (!sessions.access || sessions.remotePlayerPresent)))return false;
        Page page=Page.foreground();
        if(!(page instanceof RingActivity))return false;
        RingActivity ring=(RingActivity)page;
        if(owner.current==null || !ring.shows(owner.current.id,owner.current.ringing))return false;
        if(!triedScreen){
            triedScreen=true;screenAttemptAt=now;
            try{
                Intent search=musicRequest();
                if(search.resolveActivity(owner.getPackageManager())!=null && ring.requestApplePlayback(search,this::armMusicOutput)){
                    searchActivityStarted=true;searchActivityAt=now;
                    sentId=false;sent();sentAt=now;return true;
                }
            }catch(RuntimeException unavailable){/* Try the launcher if the search activity is unavailable. */}
        }
        if(controller!=null || triedLauncher || (searchActivityStarted && now-screenAttemptAt<4000))return false;
        triedLauncher=true;
        Intent launcher=owner.getPackageManager().getLaunchIntentForPackage(AppleMusicRequest.PLAYER);
        if(launcher==null)return false;
        try{
            if(ring.requestApplePlayback(launcher,this::armMusicOutput)){
                launcherAt=now;
                // Launching the app creates no selection. Send the registered track when a session appears.
                requestSent=false;
                return true;
            }
        }catch(RuntimeException unavailable){/* Continue waiting for an independent session. */}
        return false;
    }
    void requestFromControls(){
        if(state==Result.WAITING && controller==null)tryVisibleAlarm(SystemClock.elapsedRealtime());
    }
    private boolean musicActive(){
        try{return audio.isMusicActive();}catch(RuntimeException unavailable){return false;}
    }
    private boolean musicMuted(){
        try{return audio.getStreamVolume(AudioManager.STREAM_MUSIC)==0 || audio.isStreamMute(AudioManager.STREAM_MUSIC);}
        catch(RuntimeException unavailable){return true;}
    }
    private enum OutputReport { EXPECTED, UNKNOWN, OTHER }

    private OutputReport playbackUsages(int primary,AudioAttributes alternate){
        try{
            java.util.List<AudioPlaybackConfiguration> active=audio.getActivePlaybackConfigurations();
            if(active.isEmpty())return OutputReport.UNKNOWN;
            boolean unknown=false;
            for(AudioPlaybackConfiguration config:active){
                AudioAttributes attributes=config.getAudioAttributes();
                int usage=attributes==null?AudioAttributes.USAGE_UNKNOWN:attributes.getUsage();
                if(usage==AudioAttributes.USAGE_UNKNOWN)unknown=true;
                else if(usage==primary || (alternate!=null && usage==alternate.getUsage()))return OutputReport.EXPECTED;
            }
            return unknown?OutputReport.UNKNOWN:OutputReport.OTHER;
        }catch(RuntimeException unavailable){return OutputReport.UNKNOWN;}
    }

    private boolean onlyOtherPlaybackUsages(){
        try{
            MediaController.PlaybackInfo route=controller.getPlaybackInfo();
            AudioAttributes expected=route==null?null:route.getAudioAttributes();
            return playbackUsages(AudioAttributes.USAGE_MEDIA,expected)==OutputReport.OTHER;
        }catch(RuntimeException unavailable){return false;}
    }
    private boolean hasLocalOutput(){
        if(controller==null || !musicActive())return false;
        try{
            MediaController.PlaybackInfo info=controller.getPlaybackInfo();
            return info==null || info.getPlaybackType()==MediaController.PlaybackInfo.PLAYBACK_TYPE_LOCAL;
        }catch(RuntimeException disconnected){return false;}
    }

    // A final bound across reconnects; ordinary startup uses the same loading grace as v1.0.7.
    private void finishStalledStart(){
        if(state==Result.WAITING)fallback("Apple Musicの音声出力を確認できませんでした");
    }

    private boolean canRestartIdleSong(){
        try{return !audio.isMusicActive() && audio.getMode()==AudioManager.MODE_NORMAL;}
        catch(RuntimeException unavailable){return false;}
    }

    private void retrySilentSong(int index){
        retriedSilentPlayer=true;
        requestedTrack=index;
        try{
            if(choice.sendId(controller,index,false,this::armMusicOutput)){
                sentMediaId();return;
            }
            sendSearch(musicRequest());
        }catch(RuntimeException disconnected){/* The off-screen deadline still rings the local alarm. */}
    }
    private void inspect(){
        if(state==Result.ENDED)return;
        try{inspectSession();}
        catch(RuntimeException unavailable){
            android.util.Log.w("WakeAudio","Apple Music output unavailable",unavailable);
            if(state!=Result.TONE)fallback("Apple Musicの音声出力を確認できませんでした");
        }
    }

    private void inspectSession(){
        long now=SystemClock.elapsedRealtime();
        MediaController preferred=owned!=null?owned:(requestSent?controller:null);
        controller=state==Result.TONE?playerForStop(preferred):sessions.current(requestSent,preferred);
        if(state==Result.WAITING && browser!=null && !services.isEmpty()){
            long window=5000;
            if(choice!=null)window=AppleSessions.transitioning(AppleSessions.state(controller))?LOAD_TIMEOUT:7000;
            if(now-browserStarted>=window && !(isPlaying(controller) && selection(controller)>=0))connectNext();
        }
        if(state!=Result.TONE && choice!=null && requestSent && isPlaying(controller)){
            MediaController selected=sessions.otherPlaying(controller,p->sessions.attributable(p) &&
                choice.startIndex(p,null)>=0 && selection(controller)==MusicChoice.DIFFERENT);
            if(selected!=null)controller=selected;
        }
        reconnectPlayer(now);
        if(controller==null && preparingSession!=null && now>=prepareDeadline)preparingSession=null;
        // Let name search proceed while a slow Apple library can still supply a saved track.
        if(resolving && now-started>=2200)resolving=false;
        playFromSession();
        int playerState=AppleSessions.state(controller);
        int matched=controller==null?MusicChoice.PENDING:selection(controller);
        if(state!=Result.TONE && requestSent && choice!=null && matched>=0){
            MediaController other=sessions.otherPlaying(controller,p->sessions.startedOrAdvanced(p,started) &&
                choice.startIndex(p,null)==MusicChoice.DIFFERENT);
            if(other!=null){
                // Both players share the handset media stream. Wait for the competing renderer to stop.
                intro.reset();volume.silenceUnverifiedMusic();
                if(conflictSince<0)conflictSince=now;
                MediaSession.Token token=other.getSessionToken();
                if(sessions.wasPlayingBeforeRequest(other))manualPeers.add(token);
                else if(!token.equals(pausedConflict) && commandedSessions.contains(token)){
                    pausedConflict=token;pause(other);
                }
                if(now-conflictSince>=3000 || ringEndElapsed-now<=TONE_RESERVE_MS){
                    fallback("Apple Musicで別の曲も再生中です");return;
                }
                h.removeCallbacks(poll);h.postDelayed(poll,150);return;
            }
        }
        conflictSince=-1;pausedConflict=null;
        // Android's device-wide music flag also includes games. A list containing only other
        // usages is evidence against Apple output even when its session still says PLAYING.
        boolean onlyOtherAudio=state!=Result.TONE && requestSent && matched>=0 && onlyOtherPlaybackUsages();
        if(state==Result.WAITING && requestSent){
            intro.observe(controller,matched,playerState,now);
            if(choice!=null && !onlyOtherAudio && intro.needsAudibleStart(controller,now)){
                volume.prepareMusic();
                if(playerState==PlaybackState.STATE_PAUSED){
                    resumeTried=true;
                    try{
                        if(choice.sendId(controller,matched,false,()->true))sent();
                        if(AppleSessions.state(controller)==PlaybackState.STATE_PAUSED && selection(controller)==matched){
                            controller.getTransportControls().play();sent();
                        }
                    }catch(RuntimeException disconnected){}
                    playerState=AppleSessions.state(controller);
                    matched=selection(controller);
                }
            }
            if(!resumeTried && now-sentAt>=900 && playerState==PlaybackState.STATE_PAUSED &&
                choice!=null && matched>=0){
                resumeTried=true;
                try{controller.getTransportControls().play();sent();}catch(RuntimeException disconnected){}
                playerState=AppleSessions.state(controller);
                matched=selection(controller);
            }
        }
        boolean active=playerState==PlaybackState.STATE_PLAYING;
        // Reselecting the same registered song may produce no pause, seek, or metadata change.
        if(active && requestSent && choice!=null && matched>=0)
            sessions.acceptSelection(controller);
        boolean playing=active && sessions.attributable(controller);
        // Once the song has started, an interruption near timeout must still leave time for a local alarm.
        if(state==Result.MUSIC && ringEndElapsed-now<=TONE_RESERVE_MS &&
                (!playing || matched<0 || onlyOtherAudio || musicMuted() || !hasLocalOutput())){
            fallback("鳴動終了前にApple Musicの音声出力が止まりました");return;
        }
        boolean wrong=requestSent && playing && matched==MusicChoice.DIFFERENT;
        if(state!=Result.TONE && wrong){
            intro.reset();volume.silenceUnverifiedMusic();
            if(mismatchAt<0)mismatchAt=now;
            if(now-mismatchAt>=(choice==null || (corrected&&!sentId)?3500:1500)){
                if(choice==null){fallback("リスト名を確認できません。リストまたは再生中の曲を登録してください");return;}
                if(corrected && sentId){
                    // A player can accept an ID command while leaving the old queue active.
                    pause(controller);
                    sentId=false;
                    try{sendSearch(musicRequest());}catch(RuntimeException unavailable){}
                    sentAt=now;mismatchAt=now;
                    h.removeCallbacks(poll);h.postDelayed(poll,300);return;
                }
                if(corrected){
                    if(tryVisibleAlarm(now)){
                        mismatchAt=now;h.removeCallbacks(poll);h.postDelayed(poll,300);return;
                    }
                    fallback("登録した曲と再生中の曲が一致しません");return;
                }
                // A stale queue or autoplay may still point at a different track.
                pause(controller);
                requestedTrack=(currentTrack+1)%choice.tracks.size();
                if(state==Result.MUSIC){
                    long budget=Math.min(LOAD_TIMEOUT+START_TIMEOUT,ringEndElapsed-now-TONE_RESERVE_MS);
                    h.postDelayed(outputDeadline,Math.max(0,budget));
                }
                corrected=true;sentId=false;state=Result.WAITING;requestSent=false;
                owned=null;started=now;lostAt=0;loading=false;mismatchAt=-1;
                playFromSession();
                h.removeCallbacks(poll);h.postDelayed(poll,300);return;
            }
        }else mismatchAt=-1;
        boolean selectedPlaying=playing && matched>=0;
        if(state!=Result.TONE && requestSent){
            intro.observe(controller,matched,playerState,now);
            if(!intro.open && !intro.audibleStart)volume.silenceUnverifiedMusic();
        }
        boolean canOutput=state!=Result.TONE && requestSent && selectedPlaying && intro.canFade(controller,choice!=null,now);
        if(canOutput && onlyOtherAudio)volume.silenceUnverifiedMusic();
        boolean fading=canOutput && !onlyOtherAudio && volume.raiseSelectedMusic();
        boolean muted=musicMuted();
        if(state==Result.TONE){
            if(now-Math.max(started,lastStartRequest())>LOAD_TIMEOUT+STOP_TIMEOUT)return;
            if(requestSent && playing){pauseAndConfirm(controller,matched);return;}
        }else{
            if(!muted || !canOutput || onlyOtherAudio)mutedAt=-1;
            else if(mutedAt<0)mutedAt=now;
            else if(now-mutedAt>=MUTE_TIMEOUT){fallback("メディア音量がゼロまたは消音");return;}
            boolean transition=AppleSessions.transitioning(playerState);
            boolean shouldBeAudible=canOutput && !muted;
            boolean confirmedIdle=state==Result.MUSIC && choice!=null && owned!=null && controller!=null &&
                controller.getSessionToken().equals(owned.getSessionToken()) && matched==currentTrack &&
                (playerState==PlaybackState.STATE_PAUSED || playerState==PlaybackState.STATE_STOPPED || playerState==PlaybackState.STATE_ERROR);
            boolean missingOutput=confirmedIdle || (canOutput && (onlyOtherAudio || (!muted && !hasLocalOutput())));
            if(missingOutput){
                if(noOutputSince<0)noOutputSince=now;
                boolean canRetry=state==Result.MUSIC ? !retriedInterruptedOutput : !retriedSilentPlayer;
                if(canRetry && choice!=null && (!confirmedIdle || (!onlyOtherAudio && canRestartIdleSong())) && now-noOutputSince>=(state==Result.MUSIC?1200:2500)){
                    if(state==Result.MUSIC){
                        // Recover a silent renderer or the verified song that just stopped on this handset.
                        // The preceding audio poll can be 700 ms old. Keep the local alarm
                        // within five seconds of lost output, even when the retry is ignored.
                        long deadline=Math.min(noOutputSince+4250,ringEndElapsed-TONE_RESERVE_MS);
                        if(deadline<=now){fallback("Apple Musicの音声出力が止まりました");return;}
                        retriedInterruptedOutput=true;owned=null;state=Result.WAITING;
                        sentAt=firstCommandAt=now;resumeTried=false;loading=false;lostAt=0;
                        h.postDelayed(outputDeadline,deadline-now);
                        owner.refreshNotification();
                    }
                    retrySilentSong(matched);
                }else if((state==Result.MUSIC || retriedSilentPlayer || choice==null) && now-noOutputSince>=3500){
                    fallback("Apple Musicの音声出力が止まりました");return;
                }
            }else noOutputSince=-1;
            if(shouldBeAudible && !missingOutput){
                retriedConnection=false;
                h.removeCallbacks(outputDeadline);
                sessions.alternateSelection=null;
                wokePlayer=false;coldWakeAt=-1;
                currentTrack=matched;corrected=false;lostAt=0;loading=false;owned=controller;
                if(state!=Result.MUSIC){
                    state=Result.MUSIC;owner.refreshNotification();
                }
            }else if(state==Result.WAITING){
                if(requestSent && transition)loading=true;
                // Device-wide audio can extend the bounded grace period, never establish playback.
                boolean startingAudio=requestSent && !musicActiveAtStart && musicActive();
                long elapsed=now-(requestSent?sentAt:Math.max(started,Math.max(launcherAt,coldWakeAt)));
                long timeout=loading||startingAudio||(wokePlayer && controller==null)?LOAD_TIMEOUT:START_TIMEOUT;
                // A late registered song may need a moment for local output after the mute gate opens.
                if(selectedPlaying && (choice!=null || !intro.open))timeout+=3000;
                if(elapsed>=timeout){
                    String reason=controller==null?(sessions.access?"Apple Musicのプレーヤーに接続できませんでした":
                        "Apple Musicの再生状態にアクセスできません"):
                        playerState==PlaybackState.STATE_PAUSED?"Apple Musicが一時停止したままです":
                        matched<0?"Apple Musicで登録曲を確認できませんでした":"Apple Musicの再生開始を確認できませんでした";
                    fallback(reason);return;
                }
                boolean idlePlayer=playerState==PlaybackState.STATE_PAUSED || playerState==PlaybackState.STATE_STOPPED ||
                    playerState==PlaybackState.STATE_ERROR;
                if(!resolving && !transition && !playing && (!startingAudio || idlePlayer)){
                    if(sentId && controller!=null && now-lastIdAt>=SEARCH_RETRY_DELAY && !(choice!=null && matched>=0 && playerState==PlaybackState.STATE_PAUSED)){
                        sentId=false;
                        try{sendSearch(musicRequest());}catch(RuntimeException unavailable){}
                    }else if(elapsed>=(requestSent?SCREEN_RETRY_DELAY:2200)){
                        tryVisibleAlarm(now);
                    }
                }
                if(!resolving && !playing && !transition && retryRegisteredTrack(now,matched,playerState)){
                    h.removeCallbacks(poll);h.postDelayed(poll,150);return;
                }
            }else if(state==Result.MUSIC){
                if(lostAt==0)lostAt=now;
                if(transition)loading=true;
                if(now-lostAt>=(loading||musicActive()?LOAD_TIMEOUT:STOP_TIMEOUT)){
                    fallback("Apple Musicの再生が中断しました");return;
                }
            }
        }
        long nextPoll=fading?55:(state==Result.WAITING?300:700);
        if(!intro.open && state!=Result.TONE && (selectedPlaying || now-started<2000))nextPoll=75;
        h.removeCallbacks(poll);h.postDelayed(poll,nextPoll);
    }
    private void pause(MediaController c){
        if(c==null)return;
        try{
            if(!AppleMusicRequest.PLAYER.equals(c.getPackageName()))return;
            MediaController.PlaybackInfo route=c.getPlaybackInfo();
            if(route!=null && route.getPlaybackType()==MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE)return;
            c.getTransportControls().pause();
        }catch(RuntimeException disconnected){/* The route can change after the last sample. */}
    }
    private boolean registeredSelection(MediaController player){
        // Check the queue without attaching callbacks to a stopped alarm.
        return (choice==null?selection(player):choice.startIndex(player,null))>=0;
    }

    private MediaController playerForStop(MediaController preferred){
        return sessions.current(true,preferred,p->sessions.attributable(p) &&
            ((commandedSessions.contains(p.getSessionToken()) && !manualPeers.contains(p.getSessionToken())) ||
             (owned!=null && owned.getSessionToken().equals(p.getSessionToken())) ||
             (isPlaying(p) && registeredSelection(p))));
    }

    void fallback(String reason){
        if(state==Result.ENDED || state==Result.TONE)return;
        cancelWake();
        if(requestSent){
            MediaController player=playerForStop(controller);
            if(isPlaying(player))pause(player);
        }
        volume.restore(AudioManager.STREAM_MUSIC);
        retryToneVolume=!volume.maximum(AudioManager.STREAM_ALARM);
        fallbackReason=reason;
        state=Result.TONE;owner.refreshNotification();
        AudioAttributes attrs=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        try{
            toneFocus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attrs).build();
            audio.requestAudioFocus(toneFocus);
        }catch(RuntimeException ignored){}
        h.removeCallbacks(outputDeadline);
        startTone(!unlocked() ||
            (preferBundledTone && !playlist.isEmpty()));
        if(requestSent){h.removeCallbacks(poll);h.postDelayed(poll,500);}
        else if(coldWakeAt>=0 || searchActivityStarted)pauseLateSession(Math.max(coldWakeAt,searchActivityAt));
    }
    private void startTone(boolean useBundled){
        if(state!=Result.TONE)return;
        releaseTone();bundled=useBundled;
        try{
            Uri sound=useBundled?new Uri.Builder().scheme("android.resource").authority(owner.getPackageName())
                .appendPath(String.valueOf(R.raw.wake_tone)).build():
                RingtoneManager.getActualDefaultRingtoneUri(owner,RingtoneManager.TYPE_ALARM);
            if(sound==null&&!useBundled){startTone(true);return;}
            tone=new MediaPlayer();tone.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            tone.setDataSource(owner,sound);tone.setLooping(true);
            MediaPlayer player=tone;
            player.setOnPreparedListener(p->{
                if(p==tone && state==Result.TONE)try{
                    prepareUntil=0;p.start();if(p.isPlaying())stopSignal();
                }catch(RuntimeException e){recoverTone(p);}
            });
            player.setOnInfoListener((p,what,extra)->{
                if(p!=tone || state!=Result.TONE)return false;
                if(what==MediaPlayer.MEDIA_INFO_BUFFERING_START && !h.hasCallbacks(stalledToneBuffer))
                    h.postDelayed(stalledToneBuffer,localCheckDelay(1500));
                else if(what==MediaPlayer.MEDIA_INFO_BUFFERING_END)h.removeCallbacks(stalledToneBuffer);
                return false;
            });
            player.setOnErrorListener((p,what,extra)->{recoverTone(p);return true;});
            player.setOnCompletionListener(this::recoverTone);
            prepareUntil=SystemClock.elapsedRealtime()+5000;
            player.prepareAsync();
            scheduleToneCheck(localCheckDelay(1600));
        }catch(Exception e){recoverTone(tone);}
    }
    // Leave time for the backup sound even when restoring a nearly finished occurrence.
    private long localCheckDelay(long delay){
        return Math.min(delay,Math.max(0,ringEndElapsed-SystemClock.elapsedRealtime()-1000));
    }
    private void scheduleToneCheck(long delay){
        h.removeCallbacks(checkTone);
        h.postDelayed(checkTone,delay);
    }
    private void checkToneOutput(){
        if(state!=Result.TONE)return;
        if(retryToneVolume || !volume.audible(AudioManager.STREAM_ALARM))
            retryToneVolume=!volume.maximum(AudioManager.STREAM_ALARM);
        if(tonePlaying() && !lostReportedAlarmOutput()){
            prepareUntil=0;stopSignal();scheduleToneCheck(missingAlarmReport?750:3000);return;
        }
        long remaining=prepareUntil-SystemClock.elapsedRealtime();
        if((bundled && tone!=null || systemTone!=null) && remaining>0){
            playSignal();scheduleToneCheck(Math.min(1500,remaining));return;
        }
        if(tone!=null)recoverTone(tone);
        else startTone(true);
    }
    private void recoverTone(MediaPlayer failed){
        if(state!=Result.TONE || failed!=tone)return;
        if(!bundled){startTone(true);return;}
        releaseTone();
        // The system ringtone service has its own default sound if the local decoder fails.
        try{
            systemTone=RingtoneManager.getRingtone(owner,android.provider.Settings.System.DEFAULT_ALARM_ALERT_URI);
            if(systemTone!=null){
                systemTone.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
                systemTone.setLooping(true);systemTone.setVolume(1f);systemTone.play();
                prepareUntil=SystemClock.elapsedRealtime()+5000;
            }
        }catch(RuntimeException unavailable){android.util.Log.w("HiroAlarm","System alarm sound unavailable",unavailable);}
        if(tonePlaying()){prepareUntil=0;stopSignal();scheduleToneCheck(3000);}
        else{playSignal();scheduleToneCheck(1500);}
    }
    private boolean lostReportedAlarmOutput(){
        OutputReport report=playbackUsages(AudioAttributes.USAGE_ALARM,null);
        if(report==OutputReport.EXPECTED)observedAlarmOutput=true;
        if(report!=OutputReport.OTHER || !observedAlarmOutput){missingAlarmReport=false;return false;}
        // Confirm a previously observed alarm disappeared. An empty report cannot establish loss.
        if(!missingAlarmReport){missingAlarmReport=true;return false;}
        return true;
    }
    private boolean tonePlaying(){
        try{return (tone!=null && tone.isPlaying()) || (systemTone!=null && systemTone.isPlaying());}
        catch(RuntimeException unavailable){return false;}
    }
    // This alarm-stream signal needs neither a readable ringtone URI nor a media decoder.
    private void playSignal(){
        try{
            if(signal==null)signal=new ToneGenerator(AudioManager.STREAM_ALARM,ToneGenerator.MAX_VOLUME);
            if(!signal.startTone(ToneGenerator.TONE_SUP_RINGTONE,650))stopSignal();
        }catch(RuntimeException unavailable){stopSignal();}
    }
    private void stopSignal(){
        ToneGenerator old=signal;signal=null;
        if(old==null)return;
        try{old.stopTone();}catch(RuntimeException unavailable){}
        try{old.release();}catch(RuntimeException unavailable){}
    }
    private void releaseTone(){
        h.removeCallbacks(checkTone);h.removeCallbacks(stalledToneBuffer);
        prepareUntil=0;observedAlarmOutput=false;missingAlarmReport=false;
        MediaPlayer player=tone;tone=null;
        Ringtone ringtone=systemTone;systemTone=null;
        if(player!=null)try{player.release();}catch(RuntimeException unavailable){android.util.Log.w("HiroAlarm","Alarm player already unavailable",unavailable);}
        if(ringtone!=null)try{ringtone.stop();}catch(RuntimeException unavailable){android.util.Log.w("HiroAlarm","System ringtone already unavailable",unavailable);}
    }
    void end(){
        if(state==Result.ENDED)return;
        intro.stopWatchingQueue();
        long lastStart=lastStartRequest();
        boolean pending=(requestSent || coldWakeAt>=0 || searchActivityStarted) && owned==null && SystemClock.elapsedRealtime()-lastStart<LOAD_TIMEOUT;
        boolean confirmed=state==Result.MUSIC;
        state=Result.ENDED;h.removeCallbacksAndMessages(null);
        cancelWake();
        if(requestSent){
            MediaController live=playerForStop(owned!=null?owned:controller);
            MediaController target=isPlaying(live)?live:owned;
            if(target==null)target=live;
            if(sessions.attributable(target)){
                int track=confirmed && owned!=null && target.getSessionToken().equals(owned.getSessionToken())?currentTrack:-1;
                pauseAndConfirm(target,track);
            }
        }
        releaseTone();
        stopSignal();
        if(toneFocus!=null)try{audio.abandonAudioFocusRequest(toneFocus);}catch(RuntimeException ignored){}
        // Apple may publish a session just after the user stops a still-pending search.
        if(pending)pauseLateSession(lastStart);
        volume.restore();
        disconnectBrowser();
    }
    private void pauseAndConfirm(MediaController player,int track){
        PlaybackState sample=null;
        if(track>=0 && choice!=null)try{
            if(!AppleSessions.remote(player) && choice.startIndex(player,null)==track)sample=player.getPlaybackState();
        }catch(RuntimeException disconnected){/* Still attempt the normal stop. */}
        pause(player);
        if(sample!=null && sample.getState()==PlaybackState.STATE_PLAYING)confirmPause(player,track,sample,2);
    }
    private void confirmPause(MediaController player,int track,PlaybackState original,int attempts){
        h.postDelayed(()->{
            if(run!=generation)return;
            try{
                PlaybackState sample=player.getPlaybackState();
                // A new anchor or recording can be the user's own playback after the alarm.
                if(sample==null || sample.getState()!=PlaybackState.STATE_PLAYING ||
                        sample.getLastPositionUpdateTime()!=original.getLastPositionUpdateTime() ||
                        sample.getPosition()!=original.getPosition() || AppleSessions.remote(player) ||
                        choice.startIndex(player,null)!=track)return;
                pause(player);
                if(attempts>1)confirmPause(player,track,original,attempts-1);
            }catch(RuntimeException disconnected){/* The stopped player may already be gone. */}
        },attempts==2?400:800);
    }

    private void pauseLateSession(long issuedAt){
        if(!sessions.access && sessions.browserPlayer==null)return;
        h.postDelayed(new Runnable(){
            public void run(){
                if(run!=generation || SystemClock.elapsedRealtime()-issuedAt>LOAD_TIMEOUT)return;
                MediaController candidate=sessions.current(true,null,p->
                    sessions.attributable(p) && isPlaying(p) && registeredSelection(p));
                if(candidate!=null){
                    pauseAndConfirm(candidate,choice==null?-1:choice.startIndex(candidate,null));return;
                }
                h.postDelayed(this,350);
            }
        },350);
    }
}

package app.hiro.clock;

import android.app.NotificationManager;
import android.content.*;
import android.media.*;
import android.media.browse.MediaBrowser;
import android.media.session.*;
import android.net.Uri;
import android.os.*;
import android.service.media.MediaBrowserService;
import java.util.List;

final class WakeAudio {
    enum Result { WAITING, MUSIC, TONE, ENDED }
    final RingService owner;
    final String playlist;
    MusicChoice choice;
    final AlarmVolume volume;
    NamedPlaylist resolver;
    boolean resolving, corrected, sentId, retriedId, resumeTried;
    int currentTrack=-1, requestedTrack=0;
    long mismatchAt=-1;
    final Handler h=new Handler(Looper.getMainLooper());
    final AudioManager audio;
    private static final long START_TIMEOUT = 12_000, LOAD_TIMEOUT = 20_000, STOP_TIMEOUT = 8_000;
    private static final long MUTE_TIMEOUT = 2_000, VISIBLE_RETRY_DELAY = 4_000;
    final AppleSessions sessions;
    Result state=Result.WAITING;
    MediaBrowser browser;
    MediaController controller,owned;
    MediaPlayer tone;
    AudioFocusRequest toneFocus;
    private static int generation;
    final int run=++generation;
    boolean requestSent, launchedFromUi, bundled, fallbackArmed, loading;
    boolean musicActiveAtStart;
    long sentAt, mutedAt=-1;
    java.lang.ref.WeakReference<android.app.Activity> alarmScreen;
    String fallbackReason="";
    long started, lostAt;
    final Runnable poll=this::inspect;
    WakeAudio(RingService owner,Alarm alarm){
        this.owner=owner;this.playlist=alarm.playlist;this.choice=alarm.choice;this.volume=new AlarmVolume(owner);sessions=new AppleSessions(owner);audio=owner.getSystemService(AudioManager.class);
    }
    static void userPreview(){generation++;}
    static boolean hasAccess(Context c){
        return c.getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(
            new ComponentName(c,PlaybackAccess.class));
    }
    void start(){
        started=SystemClock.elapsedRealtime();
        if(playlist.isEmpty()){fallback("");return;}
        if(!owner.getSystemService(UserManager.class).isUserUnlocked()){fallback("再起動後の初回ロック解除前");return;}
        Intent request=AppleMusicRequest.playlist(playlist);
        if(choice==null && request.resolveActivity(owner.getPackageManager())==null){fallback("Apple Musicを開けませんでした");return;}
        sessions.access=hasAccess(owner);
        musicActiveAtStart=audio.isMusicActive();
        controller=sessions.current(false,null);
        List<android.content.pm.ResolveInfo> candidates=MusicPicker.services(owner);
        for(android.content.pm.ResolveInfo info:candidates){
            if(info.serviceInfo==null||!info.serviceInfo.exported)continue;
            try {
                browser=new MediaBrowser(owner,new ComponentName(info.serviceInfo.packageName,info.serviceInfo.name),
                    new MediaBrowser.ConnectionCallback(){
                        @Override public void onConnected(){
                            if(state==Result.TONE || state==Result.ENDED)return;
                            try {
                                sessions.browserPlayer=new MediaController(owner,browser.getSessionToken());
                                controller=sessions.current(requestSent,owned);
                                if(resolving && !requestSent && choice==null){
                                    resolver=new NamedPlaylist(browser,playlist,found->{
                                        if(!resolving||state!=Result.WAITING)return;
                                        resolving=false;if(found!=null)choice=found;playFromSession();
                                    });
                                    resolver.start();
                                }else playFromSession();
                            }catch(RuntimeException ignored){}
                        }
                        @Override public void onConnectionSuspended(){sessions.browserPlayer=null;}
                        @Override public void onConnectionFailed(){sessions.browserPlayer=null;}
                    },null);
                resolving=choice==null;browser.connect();break;
            }catch(RuntimeException ignored){browser=null;}
        }
        playFromSession();
        inspect();
    }
    private static boolean isPlaying(MediaController c){
        return AppleSessions.state(c)==PlaybackState.STATE_PLAYING;
    }
    private void sent(){
        if(!requestSent){sentAt=SystemClock.elapsedRealtime();resumeTried=false;}
        requestSent=true;
    }
    private void playFromSession(){
        if(state!=Result.WAITING||controller==null||requestSent||resolving)return;
        try{
            if(choice!=null && choice.sendId(controller,requestedTrack,!corrected,volume::prepareMusic)){
                sentId=true;retriedId=false;sent();return;
            }
            PlaybackState s=controller.getPlaybackState();
            if(s!=null && (s.getActions() & PlaybackState.ACTION_PLAY_FROM_SEARCH)!=0){
                Intent request=musicRequest();
                sendSearch(request);
                sent();
            }
        }catch(RuntimeException ignored){}
    }
    private void sendSearch(Intent request){
        volume.prepareMusic();
        controller.getTransportControls().playFromSearch(request.getStringExtra(android.app.SearchManager.QUERY),request.getExtras());
    }
    private void startMusicActivity(Context context,Intent request){
        volume.prepareMusic();
        context.startActivity(request);
    }
    private int selection(MediaController player){
        if(choice!=null)return choice.index(player);
        try{
            String queue=NamedPlaylist.key(player.getQueueTitle());
            if(queue.isEmpty())return MusicChoice.PENDING;
            return NamedPlaylist.key(playlist).equals(queue)?0:MusicChoice.DIFFERENT;
        }catch(RuntimeException disconnected){return MusicChoice.PENDING;}
    }
    private Intent musicRequest(){
        return choice==null?AppleMusicRequest.playlist(playlist):AppleMusicRequest.song(choice.tracks.get(requestedTrack));
    }
    void launch(Context context,boolean visible){
        if(state!=Result.WAITING || playlist.isEmpty())return;
        if(visible && context instanceof android.app.Activity)
            alarmScreen=new java.lang.ref.WeakReference<>((android.app.Activity)context);
        if(resolving || (!sessions.access && controller==null) || launchedFromUi)return;
        controller=sessions.current(requestSent,owned);
        if(requestSent){
            if(!visible || SystemClock.elapsedRealtime()-sentAt<VISIBLE_RETRY_DELAY || loading
                || AppleSessions.transitioning(AppleSessions.state(controller))
                || (isPlaying(controller) && sessions.attributable(controller))
                || (!musicActiveAtStart && audio.isMusicActive()))return;
        }
        try{
            Intent i=musicRequest();
            if(!visible)i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startMusicActivity(context,i);
            sentId=false;sent();launchedFromUi=visible;
        }catch(RuntimeException ignored){}
    }
    private void inspect(){
        if(state==Result.ENDED)return;
        long now=SystemClock.elapsedRealtime();
        controller=sessions.current(requestSent,owned);
        if(resolving && now-started>=2200){
            resolving=false;if(resolver!=null)resolver.close();playFromSession();
        }
        int playerState=AppleSessions.state(controller);
        if(state==Result.WAITING && requestSent && !resumeTried && now-sentAt>=900 &&
            playerState==PlaybackState.STATE_PAUSED && choice!=null && choice.index(controller)>=0){
            // Some sessions select the requested item without starting its transport.
            resumeTried=true;
            try{controller.getTransportControls().play();}catch(RuntimeException disconnected){}
            playerState=AppleSessions.state(controller);
        }
        boolean active=playerState==PlaybackState.STATE_PLAYING;
        int matched=active?selection(controller):MusicChoice.PENDING;
        // Reselecting the same registered song may produce no pause, seek, or metadata change.
        if(active && requestSent && choice!=null && matched>=0)
            sessions.acceptSelection(controller);
        boolean playing=active && sessions.attributable(controller);
        boolean wrong=requestSent && playing && matched==MusicChoice.DIFFERENT;
        if(state!=Result.TONE && wrong){
            volume.silenceWrongMusic();
            if(mismatchAt<0)mismatchAt=now;
            if(now-mismatchAt>=(choice==null || (corrected&&!sentId)?3500:1500)){
                if(choice==null){fallback("リスト名を確認できません。リストまたは再生中の曲を登録してください");return;}
                if(corrected && sentId){
                    // A player can accept an ID command while leaving the old queue active.
                    pause(controller);
                    Intent song=musicRequest();
                    try{
                        PlaybackState capabilities=controller.getPlaybackState();
                        if(capabilities!=null && (capabilities.getActions() & PlaybackState.ACTION_PLAY_FROM_SEARCH)!=0){
                            sendSearch(song);
                        }else startMusicActivity(owner,song.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    }catch(RuntimeException unavailable){}
                    sentId=false;retriedId=true;sentAt=now;mismatchAt=now;
                    h.removeCallbacks(poll);h.postDelayed(poll,300);return;
                }
                if(corrected){fallback("登録した曲と再生中の曲が一致しません");return;}
                // A stale queue or autoplay may still point at a different track.
                pause(controller);
                requestedTrack=(currentTrack+1)%choice.tracks.size();
                corrected=true;sentId=false;state=Result.WAITING;requestSent=false;launchedFromUi=false;
                owned=null;started=now;lostAt=0;loading=false;mismatchAt=-1;
                playFromSession();
                if(!requestSent)launch(owner,false);
                h.removeCallbacks(poll);h.postDelayed(poll,300);return;
            }
        }else mismatchAt=-1;
        boolean selectedPlaying=playing && matched>=0;
        boolean fading=state!=Result.TONE && requestSent && selectedPlaying && volume.raiseSelectedMusic();
        boolean muted=audio.getStreamVolume(AudioManager.STREAM_MUSIC)==0 || audio.isStreamMute(AudioManager.STREAM_MUSIC);
        if(state==Result.TONE){
            if(now-started>LOAD_TIMEOUT+STOP_TIMEOUT)return;
            if(requestSent && playing){pause(controller);return;}
        }else{
            if(!muted || !selectedPlaying)mutedAt=-1;
            else if(mutedAt<0)mutedAt=now;
            else if(now-mutedAt>=MUTE_TIMEOUT){fallback("メディア音量がゼロまたは消音");return;}
            boolean transition=AppleSessions.transitioning(playerState);
            if(requestSent && selectedPlaying && !muted){
                currentTrack=matched;corrected=false;lostAt=0;loading=false;owned=controller;
                if(state!=Result.MUSIC){state=Result.MUSIC;owner.refreshNotification();}
            }else if(state==Result.WAITING){
                if(requestSent && transition)loading=true;
                // Device-wide audio can extend the bounded grace period, never establish playback.
                boolean startingAudio=requestSent && !musicActiveAtStart && audio.isMusicActive();
                long elapsed=now-(requestSent?sentAt:started);
                if(elapsed>=(loading||startingAudio?LOAD_TIMEOUT:START_TIMEOUT)){
                    fallback(!requestSent && !sessions.access && sessions.browserPlayer==null
                        ?"Apple Musicの再生状態にアクセスできません":"Apple Musicの再生開始を確認できませんでした");return;
                }
                if(now-started>=700){
                    android.app.Activity screen=alarmScreen==null?null:alarmScreen.get();
                    if(screen!=null && screen.hasWindowFocus())launch(screen,true);
                    else if(!requestSent)launch(owner,false);
                    else if(sentId && !retriedId && !loading && !playing && now-sentAt>=6000){
                        // Some Apple Music builds advertise a session but do not handle catalog IDs.
                        retriedId=true;
                        try{startMusicActivity(owner,musicRequest().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));sentId=false;}
                        catch(RuntimeException ignored){}
                    }
                }
            }else if(state==Result.MUSIC){
                if(lostAt==0)lostAt=now;
                if(transition)loading=true;
                if(now-lostAt>=(loading||audio.isMusicActive()?LOAD_TIMEOUT:STOP_TIMEOUT)){
                    fallback("Apple Musicの再生が中断しました");return;
                }
            }
        }
        long nextPoll=fading?55:(state==Result.WAITING?300:700);
        h.removeCallbacks(poll);h.postDelayed(poll,nextPoll);
    }
    private void pause(MediaController c){
        if(c!=null && AppleMusicRequest.PLAYER.equals(c.getPackageName())){
            try{c.getTransportControls().pause();}catch(RuntimeException ignored){}
        }
    }
    void fallback(String reason){
        if(state==Result.ENDED || state==Result.TONE)return;
        if(requestSent && sessions.attributable(controller) && isPlaying(controller))pause(controller);
        volume.restore(AudioManager.STREAM_MUSIC);
        volume.maximum(AudioManager.STREAM_ALARM);
        fallbackReason=reason;
        state=Result.TONE;owner.refreshNotification();
        AudioAttributes attrs=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        try{
            toneFocus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attrs).build();
            audio.requestAudioFocus(toneFocus);
        }catch(RuntimeException ignored){}
        startTone(!owner.getSystemService(UserManager.class).isUserUnlocked());
        if(requestSent){h.removeCallbacks(poll);h.postDelayed(poll,500);}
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
            tone.setOnPreparedListener(p->{if(p==tone && state==Result.TONE)try{p.start();}catch(RuntimeException e){if(!bundled)startTone(true);}});
            tone.setOnErrorListener((p,what,extra)->{if(p==tone&&!bundled)startTone(true);return true;});
            tone.prepareAsync();
            if(!useBundled && !fallbackArmed){
                fallbackArmed=true;
                h.postDelayed(()->{if(state==Result.TONE&&!bundled&&tone!=null){
                    try{if(!tone.isPlaying())startTone(true);}catch(RuntimeException e){startTone(true);}
                }},1600);
            }
        }catch(Exception e){if(!useBundled)startTone(true);else releaseTone();}
    }
    private void releaseTone(){if(tone!=null){tone.release();tone=null;}}
    void end(){
        if(state==Result.ENDED)return;
        boolean pending=requestSent && owned==null && SystemClock.elapsedRealtime()-sentAt<LOAD_TIMEOUT;
        state=Result.ENDED;h.removeCallbacksAndMessages(null);
        if(requestSent){
            MediaController live=sessions.current(true,owned);
            MediaController target=sessions.attributable(live) && isPlaying(live)?live:owned;
            if(target==null)target=live;
            if(sessions.attributable(target))pause(target);
        }
        releaseTone();
        if(toneFocus!=null)try{audio.abandonAudioFocusRequest(toneFocus);}catch(RuntimeException ignored){}
        // Apple may publish a session just after the user stops a still-pending search.
        if(pending && sessions.access){
            Runnable cancelLate=new Runnable(){
                public void run(){
                    if(run!=generation || SystemClock.elapsedRealtime()-sentAt>LOAD_TIMEOUT)return;
                    MediaController candidate=sessions.current(true,null);
                    if(sessions.attributable(candidate) && isPlaying(candidate)){pause(candidate);return;}
                    h.postDelayed(this,350);
                }
            };
            h.postDelayed(cancelLate,350);
        }
        volume.restore();
        if(resolver!=null)resolver.close();
        if(browser!=null)try{browser.disconnect();}catch(RuntimeException ignored){}
    }
}

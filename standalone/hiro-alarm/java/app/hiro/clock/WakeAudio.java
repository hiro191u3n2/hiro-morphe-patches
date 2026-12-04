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
    WakeAudio(RingService owner,String playlist){
        this.owner=owner;this.playlist=playlist;sessions=new AppleSessions(owner);audio=owner.getSystemService(AudioManager.class);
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
        if(request.resolveActivity(owner.getPackageManager())==null){fallback("Apple Musicを開けませんでした");return;}
        sessions.access=hasAccess(owner);
        musicActiveAtStart=audio.isMusicActive();
        controller=sessions.current(false,null);
        Intent service=new Intent(MediaBrowserService.SERVICE_INTERFACE).setPackage(AppleMusicRequest.PLAYER);
        List<android.content.pm.ResolveInfo> candidates=owner.getPackageManager().queryIntentServices(service,0);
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
                                playFromSession();
                            }catch(RuntimeException ignored){}
                        }
                        @Override public void onConnectionSuspended(){sessions.browserPlayer=null;}
                        @Override public void onConnectionFailed(){sessions.browserPlayer=null;}
                    },null);
                browser.connect();break;
            }catch(RuntimeException ignored){browser=null;}
        }
        playFromSession();
        inspect();
    }
    private static boolean isPlaying(MediaController c){
        return AppleSessions.state(c)==PlaybackState.STATE_PLAYING;
    }
    private void sent(){
        if(!requestSent)sentAt=SystemClock.elapsedRealtime();
        requestSent=true;
    }
    private void playFromSession(){
        if(state!=Result.WAITING||controller==null||requestSent)return;
        try{
            PlaybackState s=controller.getPlaybackState();
            if(s!=null && (s.getActions() & PlaybackState.ACTION_PLAY_FROM_SEARCH)!=0){
                controller.getTransportControls().playFromSearch(playlist,AppleMusicRequest.playlist(playlist).getExtras());
                sent();
            }
        }catch(RuntimeException ignored){}
    }
    void launch(Context context,boolean visible){
        if(state!=Result.WAITING || playlist.isEmpty())return;
        if(visible && context instanceof android.app.Activity)
            alarmScreen=new java.lang.ref.WeakReference<>((android.app.Activity)context);
        if((!sessions.access && controller==null) || launchedFromUi)return;
        controller=sessions.current(requestSent,owned);
        if(requestSent){
            if(!visible || SystemClock.elapsedRealtime()-sentAt<VISIBLE_RETRY_DELAY || loading
                || AppleSessions.transitioning(AppleSessions.state(controller))
                || (isPlaying(controller) && sessions.attributable(controller))
                || (!musicActiveAtStart && audio.isMusicActive()))return;
        }
        try{
            Intent i=AppleMusicRequest.playlist(playlist);
            if(!visible)i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(i);
            sent();launchedFromUi=visible;
        }catch(RuntimeException ignored){}
    }
    private void inspect(){
        if(state==Result.ENDED)return;
        long now=SystemClock.elapsedRealtime();
        controller=sessions.current(requestSent,owned);
        int playerState=AppleSessions.state(controller);
        boolean playing=playerState==PlaybackState.STATE_PLAYING && sessions.attributable(controller);
        boolean muted=audio.getStreamVolume(AudioManager.STREAM_MUSIC)==0 || audio.isStreamMute(AudioManager.STREAM_MUSIC);
        if(state==Result.TONE){
            if(now-started>LOAD_TIMEOUT+STOP_TIMEOUT)return;
            if(requestSent && playing){pause(controller);return;}
        }else{
            if(!muted)mutedAt=-1;
            else if(mutedAt<0)mutedAt=now;
            else if(now-mutedAt>=MUTE_TIMEOUT){fallback("メディア音量がゼロまたは消音");return;}
            boolean transition=AppleSessions.transitioning(playerState);
            if(requestSent && playing && !muted){
                lostAt=0;loading=false;owned=controller;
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
                }
            }else if(state==Result.MUSIC){
                if(lostAt==0)lostAt=now;
                if(transition)loading=true;
                if(now-lostAt>=(loading||audio.isMusicActive()?LOAD_TIMEOUT:STOP_TIMEOUT)){
                    fallback("Apple Musicの再生が中断しました");return;
                }
            }
        }
        h.removeCallbacks(poll);h.postDelayed(poll,state==Result.WAITING?300:700);
    }
    private void pause(MediaController c){
        if(c!=null && AppleMusicRequest.PLAYER.equals(c.getPackageName())){
            try{c.getTransportControls().pause();}catch(RuntimeException ignored){}
        }
    }
    void fallback(String reason){
        if(state==Result.ENDED || state==Result.TONE)return;
        if(requestSent && sessions.attributable(controller) && isPlaying(controller))pause(controller);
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
        if(browser!=null)try{browser.disconnect();}catch(RuntimeException ignored){}
    }
}

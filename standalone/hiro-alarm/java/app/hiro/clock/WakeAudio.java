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
    Result state=Result.WAITING;
    MediaBrowser browser;
    MediaController controller,owned;
    MediaPlayer tone;
    AudioFocusRequest toneFocus;
    private static int generation;
    final int run=++generation;
    boolean requestSent, launchedFromUi, listenerAllowed, bundled, fallbackArmed;
    long started, lostAt;
    final Runnable poll=this::inspect;
    WakeAudio(RingService owner,String playlist){
        this.owner=owner;this.playlist=playlist;audio=owner.getSystemService(AudioManager.class);
    }
    static void userPreview(){generation++;}
    static boolean hasAccess(Context c){
        return c.getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(
            new ComponentName(c,PlaybackAccess.class));
    }
    void start(){
        started=SystemClock.elapsedRealtime();
        if(playlist.isEmpty() || !owner.getSystemService(UserManager.class).isUserUnlocked()){fallback();return;}
        Intent request=AppleMusicRequest.playlist(playlist);
        if(request.resolveActivity(owner.getPackageManager())==null){fallback();return;}
        listenerAllowed=hasAccess(owner);
        controller=fromSessions();
        if(isPlaying(controller)){fallback();return;}
        Intent service=new Intent(MediaBrowserService.SERVICE_INTERFACE).setPackage(AppleMusicRequest.PLAYER);
        List<android.content.pm.ResolveInfo> candidates=owner.getPackageManager().queryIntentServices(service,0);
        for(android.content.pm.ResolveInfo info:candidates){
            if(info.serviceInfo==null||!info.serviceInfo.exported)continue;
            try {
                browser=new MediaBrowser(owner,new ComponentName(info.serviceInfo.packageName,info.serviceInfo.name),
                    new MediaBrowser.ConnectionCallback(){
                        @Override public void onConnected(){
                            if(state!=Result.WAITING)return;
                            try {
                                controller=new MediaController(owner,browser.getSessionToken());
                                if(!requestSent && isPlaying(controller)){fallback();return;}
                                playFromSession();
                            }catch(RuntimeException ignored){}
                        }
                    },null);
                browser.connect();break;
            }catch(RuntimeException ignored){browser=null;}
        }
        playFromSession();
        inspect();
    }
    private MediaController fromSessions(){
        if(!listenerAllowed)return null;
        try {
            List<MediaController> sessions=owner.getSystemService(MediaSessionManager.class)
                .getActiveSessions(new ComponentName(owner,PlaybackAccess.class));
            for(MediaController c:sessions)if(AppleMusicRequest.PLAYER.equals(c.getPackageName()))return c;
        }catch(SecurityException ignored){listenerAllowed=false;}
        return null;
    }
    private static boolean isPlaying(MediaController c){
        if(c==null)return false;
        try{PlaybackState s=c.getPlaybackState();return s!=null && s.getState()==PlaybackState.STATE_PLAYING;}
        catch(RuntimeException e){return false;}
    }
    private void playFromSession(){
        if(state!=Result.WAITING||controller==null||requestSent)return;
        try{
            PlaybackState s=controller.getPlaybackState();
            if(s!=null && (s.getActions() & PlaybackState.ACTION_PLAY_FROM_SEARCH)!=0){
                controller.getTransportControls().playFromSearch(playlist,AppleMusicRequest.playlist(playlist).getExtras());
                requestSent=true;
            }
        }catch(RuntimeException ignored){}
    }
    void launch(Context context,boolean visible){
        if(state!=Result.WAITING || playlist.isEmpty() || (!listenerAllowed&&controller==null) || launchedFromUi)return;
        if(requestSent && !visible)return;
        MediaController active=fromSessions();
        if(active!=null)controller=active;
        if(isPlaying(controller))return;
        try{
            Intent i=AppleMusicRequest.playlist(playlist);
            if(!visible)i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(i);
            requestSent=true;launchedFromUi=visible;
        }catch(RuntimeException ignored){}
    }
    private void inspect(){
        if(state==Result.ENDED)return;
        long now=SystemClock.elapsedRealtime();
        MediaController active=fromSessions();
        if(active!=null)controller=active;
        boolean playing=isPlaying(controller);
        boolean audible=playing && audio.getStreamVolume(AudioManager.STREAM_MUSIC)>0
            && !audio.isStreamMute(AudioManager.STREAM_MUSIC);
        if(state==Result.WAITING){
            if(requestSent && audible){owned=controller;state=Result.MUSIC;owner.refreshNotification();}
            else if(now-started>=6500){fallback();return;}
            else if(!requestSent && now-started>=700){launch(owner,false);}
        }else if(state==Result.MUSIC){
            if(audible)lostAt=0;
            else if(lostAt==0)lostAt=now;
            else if(now-lostAt>=2200){fallback();return;}
        }else if(state==Result.TONE){
            if(now-started>20000)return;
            if(requestSent && playing){pause(controller);return;}
        }
        h.removeCallbacks(poll);h.postDelayed(poll,state==Result.WAITING?300:700);
    }
    private void pause(MediaController c){
        if(c!=null && AppleMusicRequest.PLAYER.equals(c.getPackageName())){
            try{c.getTransportControls().pause();}catch(RuntimeException ignored){}
        }
    }
    void fallback(){
        if(state==Result.ENDED || state==Result.TONE)return;
        if(requestSent && isPlaying(controller))pause(controller);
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
        boolean pending=requestSent && owned==null && SystemClock.elapsedRealtime()-started<8000;
        state=Result.ENDED;h.removeCallbacksAndMessages(null);
        if(requestSent){
            MediaController target=owned!=null?owned:fromSessions();
            if(target==null)target=controller;
            pause(target);
        }
        releaseTone();
        if(toneFocus!=null)try{audio.abandonAudioFocusRequest(toneFocus);}catch(RuntimeException ignored){}
        // Apple may publish a session just after the user stops a still-pending search.
        if(pending && listenerAllowed){
            Runnable cancelLate=new Runnable(){
                public void run(){
                    if(run!=generation || SystemClock.elapsedRealtime()-started>8000)return;
                    MediaController candidate=fromSessions();
                    if(isPlaying(candidate)){pause(candidate);return;}
                    h.postDelayed(this,350);
                }
            };
            h.postDelayed(cancelLate,350);
        }
        if(browser!=null)try{browser.disconnect();}catch(RuntimeException ignored){}
    }
}

package app.hiro.clocknext;

import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;

/** Keep an Apple Music handoff silent while its metadata can lead the actual audio. */
final class MusicStartGate {
    private static final long SETTLE_PLAYING_MS=1600;
    private static final long QUEUE_RECHECK_MS=2500;
    private static final long STALLED_START_MS=3000;
    private static final long SEEK_ACK_MS=850;
    private MediaSession.Token session;
    private static final int MAX_PRIOR_PLAYERS=8;
    private static final class PriorPosition{
        final long position,time;
        final float speed;
        PriorPosition(long position,long time,float speed){this.position=position;this.time=time;this.speed=speed;}
    }
    private final java.util.Map<MediaSession.Token,PriorPosition> priorPositions=new java.util.HashMap<>();
    private boolean untrackedHistory;
    private int track, state;
    private MediaController watchedPlayer;
    private final MediaController.Callback queueChanges=new MediaController.Callback(){
        @Override public void onQueueChanged(java.util.List<MediaSession.QueueItem> queue){verifiedQueueSession=null;}
        @Override public void onSessionDestroyed(){verifiedQueueSession=null;}
    };
    private MediaSession.Token verifiedQueueSession;
    private long verifiedQueueItem,verifiedQueueAt;
    private int verifiedQueueTrack;
    private MusicChoice.Track verifiedMetadata;
    private long since, seekAt=-1, previousAnchor;
    private boolean seekUsed;
    private final java.util.Set<MediaSession.Token> audibleRetryPlayers=new java.util.HashSet<>();
    boolean open, audibleStart;

    void rememberForeignPosition(MediaController player,long now){
        if(player==null)return;
        try{
            PlaybackState playback=player.getPlaybackState();
            if(playback==null || playback.getPosition()<0)return;
            int previousState=playback.getState();
            if(previousState==PlaybackState.STATE_PAUSED || previousState==PlaybackState.STATE_PLAYING){
                long position=playback.getPosition(),anchor=playback.getLastPositionUpdateTime();
                // Some players publish position zero once and leave the clock running for the entire song.
                if(position<5000){
                    position=positionAt(playback,now);
                    if(position<5000)return;
                    anchor=now;
                }
                MediaSession.Token token=player.getSessionToken();
                if(priorPositions.size()>=MAX_PRIOR_PLAYERS && !priorPositions.containsKey(token)){
                    untrackedHistory=true;
                    return;
                }
                long time=previousState==PlaybackState.STATE_PLAYING && anchor>0 && anchor<=now?anchor:now;
                priorPositions.put(token,new PriorPosition(position,time,Math.max(1,forwardSpeed(playback))));
            }
        }catch(RuntimeException disconnected){/* No reliable position from this player. */}
    }

    private static float forwardSpeed(PlaybackState playback){
        float speed=playback.getPlaybackSpeed();
        return playback.getState()==PlaybackState.STATE_PLAYING && Float.isFinite(speed) && speed>0?speed:0;
    }

    private static long positionAt(PlaybackState playback,long now){
        long position=playback.getPosition(),anchor=playback.getLastPositionUpdateTime();
        if(position<0 || anchor<=0 || anchor>now)return position;
        return (long)(position+(double)(now-anchor)*forwardSpeed(playback));
    }

    private boolean stillAtForeignPosition(PlaybackState playback,long now){
        if(playback==null)return false;
        long raw=playback.getPosition(),estimated=positionAt(playback,now);
        PriorPosition prior=priorPositions.get(session);
        // If an unusual number of players appeared, require a fresh start for a
        // player whose old clock could not be kept. All history is per occurrence.
        if(prior==null)return untrackedHistory && (raw<0 || estimated>=5000);
        long low=prior.position-1200;
        double high=prior.position+(double)(now-prior.time)*prior.speed+1500;
        return (raw>=low && raw<=high) || (estimated>=low && estimated<=high);
    }

    void prepareNewPlayer(){
        reset();seekUsed=false;
    }

    void reset(){
        open=false;audibleStart=false;session=null;verifiedQueueSession=null;seekAt=-1;
    }

    void stopWatchingQueue(){
        verifiedQueueSession=null;
        if(watchedPlayer!=null)try{watchedPlayer.unregisterCallback(queueChanges);}
        catch(RuntimeException disconnected){/* The player may already be gone. */}
        watchedPlayer=null;
    }

    boolean sameVerifiedQueue(MediaController player,long item,int selected,MusicChoice.Track playing){
        MediaSession.Token token=player.getSessionToken();
        if(watchedPlayer==null || !token.equals(watchedPlayer.getSessionToken())){
            stopWatchingQueue();
            try{
                player.registerCallback(queueChanges,new android.os.Handler(android.os.Looper.getMainLooper()));
                watchedPlayer=player;
            }catch(RuntimeException unavailable){return false;}
        }
        // A replacement queue can be readable before Apple delivers its change callback.
        return open && token.equals(verifiedQueueSession) && item==verifiedQueueItem && selected==verifiedQueueTrack &&
            android.os.SystemClock.elapsedRealtime()-verifiedQueueAt<QUEUE_RECHECK_MS &&
            playing.id.equals(verifiedMetadata.id) && playing.title.equals(verifiedMetadata.title) &&
            playing.artist.equals(verifiedMetadata.artist);
    }

    void rememberVerifiedQueue(MediaSession.Token token,long item,int selected,MusicChoice.Track playing){
        // An Apple queue can reuse the same item ID after being replaced.
        // If its updates cannot be observed, always inspect the active entry again.
        if(watchedPlayer!=null && token.equals(watchedPlayer.getSessionToken())){
            verifiedQueueSession=token;verifiedQueueItem=item;verifiedQueueTrack=selected;verifiedMetadata=playing;
            verifiedQueueAt=android.os.SystemClock.elapsedRealtime();
        }
    }

    void observe(MediaController player,int selected,int playback,long now){
        if(open){
            if(player!=null && selected>=0 && playback==PlaybackState.STATE_PLAYING && player.getSessionToken().equals(session)){
                track=selected;return;
            }
            reset();
        }
        if(player==null || selected<0){
            reset();return;
        }
        MediaSession.Token token=player.getSessionToken();
        if(!token.equals(session) || selected!=track){
            session=token;track=selected;state=playback;since=now;seekAt=-1;audibleStart=false;
        }else if(playback!=state){
            state=playback;since=now;audibleStart=false;
        }
    }

    // Some players will not leave PAUSED or BUFFERING with the media stream at zero.
    boolean needsAudibleStart(MediaController player,long now){
        if(open || session==null || audibleRetryPlayers.contains(session) || now-since<STALLED_START_MS ||
            (state!=PlaybackState.STATE_PAUSED && state!=PlaybackState.STATE_BUFFERING))return false;
        try{
            if(stillAtForeignPosition(player.getPlaybackState(),now))return false;
        }catch(RuntimeException disconnected){return false;}
        audibleRetryPlayers.add(session);audibleStart=true;
        return true;
    }

    boolean canFade(MediaController player,boolean knownSong,long now){
        if(open)return true;
        if(session==null || state!=PlaybackState.STATE_PLAYING)return false;
        try{
            PlaybackState playback=player.getPlaybackState();
            if(playback==null || playback.getState()!=PlaybackState.STATE_PLAYING)return false;
            if(seekAt>=0){
                long anchor=playback.getLastPositionUpdateTime();
                boolean atBeginning=anchor>previousAnchor && anchor>=seekAt &&
                    playback.getPosition()>=0 && playback.getPosition()<=400;
                if(!atBeginning && now-seekAt<SEEK_ACK_MS)return false;
            }else{
                if(now-since<SETTLE_PLAYING_MS)return false;
                if(knownSong && !seekUsed && (playback.getActions() & PlaybackState.ACTION_SEEK_TO)!=0){
                    seekUsed=true;seekAt=now;previousAnchor=playback.getLastPositionUpdateTime();
                    player.getTransportControls().seekTo(0);
                    return false;
                }
            }
            if(stillAtForeignPosition(playback,now))return false;
        }catch(RuntimeException disconnected){return false;}
        open=true;
        return true;
    }
}

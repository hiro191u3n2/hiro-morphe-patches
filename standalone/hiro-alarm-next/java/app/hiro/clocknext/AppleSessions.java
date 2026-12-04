package app.hiro.clocknext;

import android.content.ComponentName;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Map;
import android.os.SystemClock;

/** Locate the session actually producing Apple Music playback across a player handoff. */
final class AppleSessions {
    private final RingService service;
    private final Map<MediaSession.Token, Track> alreadyPlaying = new HashMap<>();
    private final Set<MediaSession.Token> playingBeforeRequest=new HashSet<>();
    private List<MediaController> lastPlayers=Collections.emptyList();
    MediaController browserPlayer;
    MediaSession.Token alternateSelection;
    private MediaController keyPlayer;
    boolean access, remotePlayerPresent;
    private long nextAccessCheck, nextKeyCheck;

    AppleSessions(RingService service) { this.service = service; }

    private static final class Track {
        final String id;
        final String title;
        final String artist;
        final long queueItem, position, updateTime;
        final float speed;

        Track(MediaController player, PlaybackState state) {
            MediaMetadata m = player.getMetadata();
            id = m == null ? null : m.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
            title = m == null ? null : m.getString(MediaMetadata.METADATA_KEY_TITLE);
            artist = m == null ? null : m.getString(MediaMetadata.METADATA_KEY_ARTIST);
            queueItem = state.getActiveQueueItemId();
            position = state.getPosition();
            updateTime = state.getLastPositionUpdateTime();
            speed = state.getPlaybackSpeed();
        }

        boolean changed(Track next) {
            long now = SystemClock.elapsedRealtime();
            return changed(id, next.id) || changed(title, next.title) || changed(artist, next.artist)
                || (queueItem >= 0 && next.queueItem >= 0 && queueItem != next.queueItem)
                || (next.position >= 0 && position >= 0 && positionAt(now) - next.positionAt(now) > 1500);
        }
        private long positionAt(long now) {
            return updateTime > 0 ? position + (long)(Math.max(0, now - updateTime) * speed) : position;
        }
        private static boolean changed(String a, String b) { return a != null && b != null && !a.equals(b); }
    }

    static boolean transitioning(int state) {
        return state == PlaybackState.STATE_BUFFERING || state == PlaybackState.STATE_CONNECTING
            || state == PlaybackState.STATE_SKIPPING_TO_NEXT || state == PlaybackState.STATE_SKIPPING_TO_PREVIOUS
            || state == PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM;
    }

    private static boolean sameAppleSession(MediaSession.Token token,MediaController player){
        try{return player!=null && token.equals(player.getSessionToken()) && AppleMusicRequest.PLAYER.equals(player.getPackageName());}
        catch(RuntimeException inaccessible){return false;}
    }

    private void addMediaKeyPlayer(MediaSessionManager manager,List<MediaController> players,long now){
        // Android may list the previous handset or a cast while media keys already target a new local player.
        if(now>=nextKeyCheck){
            nextKeyCheck=now+1000;
            try{
                MediaSession.Token token=manager.getMediaKeyEventSession();
                if(token==null)keyPlayer=null;
                else if(keyPlayer==null || !token.equals(keyPlayer.getSessionToken())){
                    MediaController candidate=new MediaController(service,token);
                    keyPlayer=AppleMusicRequest.PLAYER.equals(candidate.getPackageName())?candidate:null;
                }
            }catch(RuntimeException unavailable){keyPlayer=null;}
        }
        if(keyPlayer==null)return;
        MediaSession.Token token=keyPlayer.getSessionToken();
        if(sameAppleSession(token,browserPlayer))return;
        for(MediaController player:players)if(sameAppleSession(token,player))return;
        players.add(keyPlayer);
    }

    static boolean remote(MediaController player){
        MediaController.PlaybackInfo route=player.getPlaybackInfo();
        return route!=null && route.getPlaybackType()==MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE;
    }

    static int state(MediaController c) {
        try {
            PlaybackState s = c == null ? null : c.getPlaybackState();
            return s == null ? PlaybackState.STATE_NONE : s.getState();
        } catch (RuntimeException e) { return PlaybackState.STATE_NONE; }
    }

    boolean attributable(MediaController c) {
        return c != null && !alreadyPlaying.containsKey(c.getSessionToken());
    }

    void acceptSelection(MediaController player){
        alreadyPlaying.remove(player.getSessionToken());
    }

    MediaController otherPlaying(MediaController selected,java.util.function.Predicate<MediaController> eligible){
        for(MediaController player:lastPlayers)try{
            if(!selected.getSessionToken().equals(player.getSessionToken()) && AppleMusicRequest.PLAYER.equals(player.getPackageName()) &&
                    !remote(player) && state(player)==PlaybackState.STATE_PLAYING && eligible.test(player))return player;
        }catch(RuntimeException disconnected){/* Continue with the remaining local sessions. */}
        return null;
    }

    boolean startedOrAdvanced(MediaController player,long since){
        Track before=alreadyPlaying.get(player.getSessionToken());
        if(before==null)return true;
        PlaybackState s=player.getPlaybackState();
        // An unchanged pre-alarm PLAYING snapshot does not establish a second live renderer.
        return s!=null && before.position>=0 && s.getPosition()-before.position>=250 &&
            s.getLastPositionUpdateTime()>before.updateTime && s.getLastPositionUpdateTime()>=since;
    }

    boolean wasPlayingBeforeRequest(MediaController player){return playingBeforeRequest.contains(player.getSessionToken());}

    MediaController current(boolean requested, MediaController preferred) {
        return current(requested,preferred,null);
    }

    MediaController current(boolean requested, MediaController preferred, java.util.function.Predicate<MediaController> eligible) {
        ArrayList<MediaController> players = new ArrayList<>();
        long now=SystemClock.elapsedRealtime();
        if(!access && now>=nextAccessCheck){
            access=WakeAudio.hasAccess(service);
            nextAccessCheck=now+1000;
        }
        if (access) {
            MediaSessionManager manager=service.getSystemService(MediaSessionManager.class);
            try {
                players.addAll(manager.getActiveSessions(new ComponentName(service, PlaybackAccess.class)));
            } catch (SecurityException denied) { access=false;nextAccessCheck=now+1000; }
            catch (RuntimeException unavailable) { /* The media service can restart. Retry on the next sample. */ }
            if(access)addMediaKeyPlayer(manager,players,now);
        }
        if (browserPlayer != null) players.add(browserPlayer);
        // A playing cast notification and a paused handset can coexist when active sessions are unavailable.
        java.util.List<MediaController> posted=PlaybackAccess.players();
        if(!posted.isEmpty() && WakeAudio.hasAccess(service))players.addAll(posted);
        if(eligible==null)lastPlayers=players;
        remotePlayerPresent=false;
        int bestRank = -1;
        MediaController best = null;
        for (MediaController player : players) {
            try {
                if (!AppleMusicRequest.PLAYER.equals(player.getPackageName())) continue;
                if(remote(player)){
                    remotePlayerPresent=true;
                    continue;
                }
                MediaSession.Token token = player.getSessionToken();
                PlaybackState s = player.getPlaybackState();
                int state = s == null ? PlaybackState.STATE_NONE : s.getState();
                if (!requested && state == PlaybackState.STATE_PLAYING) {
                    alreadyPlaying.put(token, new Track(player, s));
                    playingBeforeRequest.add(token);
                } else if (alreadyPlaying.containsKey(token) && s != null) {
                    if (state != PlaybackState.STATE_PLAYING || alreadyPlaying.get(token).changed(new Track(player, s)))
                        alreadyPlaying.remove(token);
                }
                if(eligible!=null && !eligible.test(player))continue;
                // A failed token can still accept a new selection if it is the only
                // local session, but must not consume a short snooze on a ready phone.
                int rank = state==PlaybackState.STATE_ERROR?-2:0;
                if (state == PlaybackState.STATE_PLAYING) rank = attributable(player) ? 6 : 2;
                else if (transitioning(state)) rank = 4;
                if (preferred != null && token.equals(preferred.getSessionToken())) rank++;
                // Let the replacement finish selecting even while the original stays buffering.
                // An active player that has actually started playback still outranks it.
                if(requested && state!=PlaybackState.STATE_ERROR && token.equals(alternateSelection))rank=Math.max(rank,5);
                if (best==null || rank>bestRank) { bestRank = rank; best = player; }
            } catch (RuntimeException disconnected) { /* Another active session may already be available. */ }
        }
        return best;
    }
}

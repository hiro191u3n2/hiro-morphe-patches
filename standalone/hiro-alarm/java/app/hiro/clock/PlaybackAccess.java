package app.hiro.clock;

import android.app.Notification;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.os.Process;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.LinkedHashMap;

/** Use only the session token from Apple's media notification. Never read notification text. */
public final class PlaybackAccess extends NotificationListenerService {
    private static PlaybackAccess listener;
    private final LinkedHashMap<String,MediaController> players=new LinkedHashMap<>();

    @Override public void onListenerConnected(){
        super.onListenerConnected();
        listener=this;
        players.clear();
        try{
            StatusBarNotification[] posted=getActiveNotifications();
            if(posted!=null)for(StatusBarNotification item:posted)onNotificationPosted(item);
        }catch(RuntimeException unavailable){/* Subsequent posts may still supply the session. */}
    }

    @Override public void onNotificationPosted(StatusBarNotification item){
        if(item==null || !Process.myUserHandle().equals(item.getUser()) ||
                !AppleMusicRequest.PLAYER.equals(item.getPackageName()))return;
        players.remove(item.getKey());
        try{
            MediaSession.Token token=item.getNotification().extras.getParcelable(Notification.EXTRA_MEDIA_SESSION,MediaSession.Token.class);
            if(token==null)return;
            MediaController player=new MediaController(this,token);
            if(AppleMusicRequest.PLAYER.equals(player.getPackageName()))players.put(item.getKey(),player);
        }catch(RuntimeException stale){/* A player can disappear while updating its notification. */}
    }

    @Override public void onNotificationRemoved(StatusBarNotification item){
        if(item!=null)players.remove(item.getKey());
    }
    @Override public void onListenerDisconnected(){clear();super.onListenerDisconnected();}
    @Override public void onDestroy(){clear();super.onDestroy();}
    private void clear(){if(listener==this)listener=null;players.clear();}

    // Check only this app's alarm notification when a focus mode may suppress its visual alert.
    static boolean allowsAlarmScreen(String key){
        if(listener==null)return false;
        try{
            Ranking ranking=new Ranking();
            return listener.getCurrentRanking().getRanking(key,ranking) && ranking.matchesInterruptionFilter() &&
                    ranking.getImportance()>=android.app.NotificationManager.IMPORTANCE_HIGH &&
                    (ranking.getSuppressedVisualEffects() &
                    (android.app.NotificationManager.Policy.SUPPRESSED_EFFECT_FULL_SCREEN_INTENT |
                     android.app.NotificationManager.Policy.SUPPRESSED_EFFECT_SCREEN_OFF))==0;
        }catch(RuntimeException unavailable){return false;}
    }

    static MediaController player(){
        if(listener==null)return null;
        MediaController selected=null;
        for(MediaController player:listener.players.values()){
            if(AppleSessions.state(player)==android.media.session.PlaybackState.STATE_PLAYING)return player;
            selected=player;
        }
        return selected;
    }
}

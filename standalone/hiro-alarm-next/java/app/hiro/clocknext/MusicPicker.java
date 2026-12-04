package app.hiro.clocknext;

import android.app.AlertDialog;
import android.content.*;
import android.content.pm.ResolveInfo;
import android.media.browse.MediaBrowser;
import android.media.browse.MediaBrowser.MediaItem;
import android.media.session.*;
import android.os.Handler;
import android.os.Looper;
import android.service.media.MediaBrowserService;
import java.util.*;

final class MusicPicker {
    final Editor editor;
    MediaBrowser browser;
    AlertDialog dialog;
    final Handler handler=new Handler(Looper.getMainLooper());
    final ArrayList<MediaItem> path=new ArrayList<>();
    private final ArrayDeque<ComponentName> candidates=new ArrayDeque<>();
    private MediaBrowser.SubscriptionCallback activeRead;
    String subscription;
    boolean closed;
    MusicPicker(Editor editor){this.editor=editor;}

    static List<ResolveInfo> services(Context c){
        try{return c.getPackageManager().queryIntentServices(new Intent(MediaBrowserService.SERVICE_INTERFACE)
            .setPackage(AppleMusicRequest.PLAYER),0);}
        catch(RuntimeException unavailable){return Collections.emptyList();}
    }
    void open(){
        for(ResolveInfo result:services(editor)){
            if(result.serviceInfo==null || !result.serviceInfo.exported ||
                    !AppleMusicRequest.PLAYER.equals(result.serviceInfo.packageName))continue;
            ComponentName service=new ComponentName(result.serviceInfo.packageName,result.serviceInfo.name);
            if(!candidates.contains(service))candidates.add(service);
        }
        tryNextService();
    }

    private void disconnect(){
        MediaBrowser previous=browser;
        browser=null;subscription=null;activeRead=null;
        if(previous!=null)try{previous.disconnect();}catch(RuntimeException ignored){}
    }

    private void tryNextService(){
        if(closed)return;
        handler.removeCallbacksAndMessages(null);
        disconnect();
        path.clear();
        while(!candidates.isEmpty()){
            BrowserConnection connection=new BrowserConnection();
            try{
                connection.client=new MediaBrowser(editor,candidates.remove(),connection,null);
                browser=connection.client;
                waiting("Apple Musicのリストを読み込み中…");
                browser.connect();
                return;
            }catch(RuntimeException unavailable){disconnect();}
        }
        unavailable();
    }

    private final class BrowserConnection extends MediaBrowser.ConnectionCallback {
        MediaBrowser client;
        @Override public void onConnected(){if(!closed && client==browser)load();}
        @Override public void onConnectionFailed(){if(client==browser)tryNextService();}
        @Override public void onConnectionSuspended(){if(client==browser)tryNextService();}
    }
    void replace(AlertDialog next){
        if(closed)return;
        if(dialog!=null){dialog.setOnDismissListener(null);dialog.dismiss();}
        dialog=next;next.setOnDismissListener(d->{if(dialog==next)close();});next.show();
    }
    void waiting(String title){
        replace(new AlertDialog.Builder(editor).setMessage(title).setNegativeButton("閉じる",null).create());
        handler.removeCallbacksAndMessages(null);handler.postDelayed(this::tryNextService,7000);
    }
    void unavailable(){
        if(closed)return;
        handler.removeCallbacksAndMessages(null);
        for(MediaController player:applePlayers(editor,true))if(offerQueue(player))return;
        replace(new AlertDialog.Builder(editor).setTitle("Apple Musicのリストを取得できません")
            .setMessage("Apple Musicで使いたい曲を再生し、編集画面の「再生中の曲を登録」を押してください。")
            .setPositiveButton("閉じる",null).create());
    }
    boolean offerQueue(MediaController player){
        List<MediaSession.QueueItem> queue;
        String name;
        try{queue=player.getQueue();name=MusicChoice.text(player.getQueueTitle());}
        catch(RuntimeException disconnected){return false;}
        if(queue==null || queue.isEmpty())return false;
        List<MusicChoice.Track> tracks=new ArrayList<>();
        List<String> labels=new ArrayList<>();
        for(MediaSession.QueueItem item:queue){
            if(item==null)continue;
            MusicChoice.Track t=MusicChoice.Track.from(item.getDescription());
            if(t.title.isEmpty() || (t.id.isEmpty() && t.artist.isEmpty()))continue;
            tracks.add(t);labels.add(t.displayLabel());
        }
        if(tracks.isEmpty())return false;
        String savedName=name.isEmpty()?"Apple Musicの選択曲":name;
        boolean[] chosen=new boolean[tracks.size()];
        AlertDialog next=new AlertDialog.Builder(editor).setTitle("再生キューから使う曲を選択")
            .setMultiChoiceItems(labels.toArray(new String[0]),chosen,(d,i,on)->chosen[i]=on)
            .setNegativeButton("閉じる",null).setPositiveButton("選んだ曲を登録",null).create();
        replace(next);
        next.getButton(-1).setOnClickListener(v->{
            List<MusicChoice.Track> selected=new ArrayList<>();
            for(int i=0;i<chosen.length;i++)if(chosen[i])selected.add(tracks.get(i));
            if(selected.isEmpty()){editor.message("使いたい曲にチェックしてください");return;}
            choose(new MusicChoice(savedName,"",selected));
        });
        return true;
    }
    void load(){
        if(closed || browser==null)return;
        try{subscribe();}catch(RuntimeException disconnected){tryNextService();}
    }
    private void subscribe(){
        if(!browser.isConnected()){tryNextService();return;}
        if(subscription!=null)browser.unsubscribe(subscription);
        String id=path.isEmpty()?browser.getRoot():path.get(path.size()-1).getMediaId();
        subscription=id;waiting("曲を読み込み中…");
        activeRead=new MediaBrowser.SubscriptionCallback(){
            @Override public void onChildrenLoaded(String parent,List<MediaItem> items){
                if(!closed && this==activeRead && parent.equals(subscription))show(items);
            }
            @Override public void onError(String parent){if(this==activeRead && parent.equals(subscription))tryNextService();}
        };
        browser.subscribe(id,activeRead);
    }
    void show(List<MediaItem> items){
        handler.removeCallbacksAndMessages(null);
        List<MediaItem> choices=new ArrayList<>();List<String> labels=new ArrayList<>();
        List<MusicChoice.Track> songs=new ArrayList<>();
        for(MediaItem item:items){
            if(item==null || item.getMediaId()==null || MusicChoice.text(item.getDescription().getTitle()).isEmpty() || (!item.isBrowsable()&&!item.isPlayable()))continue;
            choices.add(item);
            if(item.isBrowsable())labels.add(item.getDescription().getTitle()+"  ›");
            else{
                MusicChoice.Track track=MusicChoice.Track.from(item);
                songs.add(track);labels.add(track.displayLabel());
            }
        }
        if(choices.isEmpty() && path.isEmpty()){
            tryNextService();
            return;
        }
        MediaItem current=path.isEmpty()?null:path.get(path.size()-1);
        String title=current==null?"Apple Musicから選ぶ":MusicChoice.text(current.getDescription().getTitle());
        AlertDialog.Builder b=new AlertDialog.Builder(editor).setTitle(title)
            .setItems(labels.toArray(new String[0]),null).setNegativeButton("閉じる",null);
        if(current!=null)b.setNeutralButton("戻る",null);
        if(current!=null&&!songs.isEmpty())b.setPositiveButton("このリストを登録",null);
        if(choices.isEmpty())b.setMessage("選択できる曲がありません。");
        AlertDialog next=b.create();replace(next);
        if(next.getListView()!=null)next.getListView().setOnItemClickListener((parent,view,pos,row)->{
            MediaItem item=choices.get(pos);
            if(item.isBrowsable()){path.add(item);load();}
            else {MusicChoice.Track t=MusicChoice.Track.from(item);choose(new MusicChoice(t.displayLabel(),"",List.of(t)));}
        });
        if(current!=null)next.getButton(-3).setOnClickListener(v->{path.remove(path.size()-1);load();});
        if(current!=null&&!songs.isEmpty())next.getButton(-1).setOnClickListener(v->
            choose(new MusicChoice(title,current.isPlayable()?current.getMediaId():"",songs)));
    }
    void choose(MusicChoice choice){editor.selected(choice);close();}
    void close(){
        if(closed)return;closed=true;handler.removeCallbacksAndMessages(null);
        if(dialog!=null){dialog.setOnDismissListener(null);dialog.dismiss();}
        disconnect();
    }
    private static List<MediaController> applePlayers(Context c,boolean allowPausedQueue){
        if(!WakeAudio.hasAccess(c))return Collections.emptyList();
        List<MediaController> players=new ArrayList<>();
        try{
            players.addAll(c.getSystemService(MediaSessionManager.class).getActiveSessions(new ComponentName(c,PlaybackAccess.class)));
        }catch(RuntimeException disconnected){/* A notification can still expose the handset player. */}
        players.addAll(PlaybackAccess.players());
        List<MediaController> local=new ArrayList<>(),paused=new ArrayList<>(),cast=new ArrayList<>();
        for(MediaController player:players){
            try{
                if(!AppleMusicRequest.PLAYER.equals(player.getPackageName()))continue;
                int state=AppleSessions.state(player);
                if(state==PlaybackState.STATE_PLAYING){
                    if(AppleSessions.remote(player))cast.add(player);else local.add(player);
                }else if(allowPausedQueue && state==PlaybackState.STATE_PAUSED && !AppleSessions.remote(player))paused.add(player);
            }catch(RuntimeException disconnected){/* The next session may still be connected. */}
        }
        local.addAll(paused);local.addAll(cast);
        return local;
    }
    static MediaController playingApple(Context c){
        List<MediaController> players=applePlayers(c,false);
        return players.isEmpty()?null:players.get(0);
    }
    static MusicChoice currentTrack(Context c){
        MediaController player=playingApple(c);
        if(player!=null)try{
            MusicChoice.Track track=MusicChoice.Track.from(player.getMetadata());
            if(!track.title.isEmpty() && (!track.artist.isEmpty()||!track.id.isEmpty())){
                MusicChoice song=new MusicChoice(track.displayLabel(),"",List.of(track));
                if(song.startIndex(player,null)==0 && AppleSessions.state(player)==PlaybackState.STATE_PLAYING)return song;
            }
        }catch(RuntimeException disconnected){}
        return null;
    }
}

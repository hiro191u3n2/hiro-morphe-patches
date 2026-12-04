package app.hiro.clocknext;

import android.media.browse.MediaBrowser;
import android.media.browse.MediaBrowser.MediaItem;
import java.util.*;
import java.util.function.Consumer;

/** Resolve legacy alarm names against the player's own library when it exposes its browse tree. */
final class NamedPlaylist {
    private final MediaBrowser browser;
    private final String name;
    private final Consumer<MusicChoice> done;
    private String subscribed;
    private boolean ended;
    NamedPlaylist(MediaBrowser browser,String name,Consumer<MusicChoice> done){
        this.browser=browser;this.name=name;this.done=done;
    }
    static String key(CharSequence s){return java.text.Normalizer.normalize(MusicChoice.text(s),java.text.Normalizer.Form.NFC).toLowerCase(Locale.ROOT);}
    static MediaItem unique(List<MediaItem> items,String label){
        MediaItem found=null;
        for(MediaItem item:items)if(item!=null && item.isBrowsable() && key(item.getDescription().getTitle()).equals(key(label))){
            if(found!=null)return null;found=item;
        }
        return found;
    }
    private MediaItem group(List<MediaItem> items,String... labels){
        for(String label:labels){MediaItem item=unique(items,label);if(item!=null)return item;}return null;
    }
    void start(){read(browser.getRoot(),0,null);}
    private void read(String id,int level,MediaItem list){
        if(ended)return;
        if(subscribed!=null)browser.unsubscribe(subscribed);
        subscribed=id;
        browser.subscribe(id,new MediaBrowser.SubscriptionCallback(){
            @Override public void onChildrenLoaded(String parent,List<MediaItem> items){
                if(ended||!id.equals(subscribed))return;
                if(level==3){
                    List<MusicChoice.Track> tracks=new ArrayList<>();
                    for(MediaItem item:items){
                        if(item==null || !item.isPlayable() || item.isBrowsable())continue;
                        MusicChoice.Track track=MusicChoice.Track.from(item);
                        if(!track.title.isEmpty() && (!track.id.isEmpty() || !track.artist.isEmpty()))tracks.add(track);
                    }
                    finish(tracks.isEmpty()?null:new MusicChoice(name,list.isPlayable()?list.getMediaId():"",tracks));return;
                }
                MediaItem next;
                if(level==2){
                    next=unique(items,name);
                    if(next!=null){read(next.getMediaId(),3,next);return;}
                }else{
                    next=group(items,"プレイリスト","マイプレイリスト","Playlists","My Playlists","Library Playlists");
                    if(next!=null){read(next.getMediaId(),2,null);return;}
                    if(level==0){
                        next=group(items,"ライブラリ","マイライブラリ","Library","Your Library");
                        if(next!=null){read(next.getMediaId(),1,null);return;}
                    }
                }
                finish(null);
            }
            @Override public void onError(String parent){if(!ended&&id.equals(subscribed))finish(null);}
        });
    }
    private void finish(MusicChoice choice){close();done.accept(choice);}
    void close(){
        ended=true;
        String previous=subscribed;subscribed=null;
        if(previous!=null)try{
            if(browser.isConnected())browser.unsubscribe(previous);
        }catch(RuntimeException disconnected){/* The player can disappear during a handoff. */}
    }
}

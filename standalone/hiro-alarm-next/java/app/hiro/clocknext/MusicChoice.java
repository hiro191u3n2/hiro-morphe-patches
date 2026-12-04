package app.hiro.clocknext;

import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.browse.MediaBrowser.MediaItem;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.media.session.MediaSession.QueueItem;
import java.util.ArrayList;
import java.util.List;
import org.json.*;

final class MusicChoice {
    final String label, listId;
    final List<Track> tracks;
    MusicChoice(String label,String listId,List<Track> tracks){
        this.label=label;this.listId=listId;this.tracks=new ArrayList<>(tracks);
        if(label.trim().isEmpty() || tracks.isEmpty())throw new IllegalArgumentException("曲を選んでください");
    }
    static String text(CharSequence text){return text==null?"":text.toString().trim();}
    static boolean sameLabel(String first,String second){
        return first.equalsIgnoreCase(second) ||
            java.text.Normalizer.normalize(first,java.text.Normalizer.Form.NFC).equalsIgnoreCase(
                java.text.Normalizer.normalize(second,java.text.Normalizer.Form.NFC));
    }
    static final class Track {
        final String id,title,artist;
        Track(String id,String title,String artist){this.id=text(id);this.title=text(title);this.artist=text(artist);}
        static Track from(MediaItem item){
            return from(item.getDescription());
        }
        static String explicitArtist(MediaDescription d){
            android.os.Bundle extras=d.getExtras();
            return extras==null?"":text(extras.getCharSequence(MediaMetadata.METADATA_KEY_ARTIST));
        }
        static Track from(MediaDescription d){
            String artist=explicitArtist(d);
            if(artist.isEmpty())artist=text(d.getSubtitle());
            return new Track(d.getMediaId(),text(d.getTitle()),artist);
        }
        static Track from(MediaMetadata m){
            if(m==null)return new Track("","","");
            String title=text(m.getText(MediaMetadata.METADATA_KEY_TITLE));
            if(title.isEmpty())title=text(m.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE));
            return new Track(m.getString(MediaMetadata.METADATA_KEY_MEDIA_ID),title,
                text(m.getText(MediaMetadata.METADATA_KEY_ARTIST)));
        }
        String displayLabel(){return artist.isEmpty()?title:title+" · "+artist;}
        boolean agreesWithQueueDetails(MediaDescription description){
            String listedTitle=text(description.getTitle());
            String listedArtist=explicitArtist(description);
            return (listedTitle.isEmpty() || sameLabel(title,listedTitle)) &&
                (listedArtist.isEmpty() || artist.isEmpty() || sameLabel(artist,listedArtist));
        }
        boolean matches(Track playing){
            if(!id.isEmpty() && id.equals(playing.id)){
                if(!title.isEmpty() && !sameLabel(title,playing.title))return false;
                return artist.isEmpty() || playing.artist.isEmpty() || sameLabel(artist,playing.artist);
            }
            if(title.isEmpty() || !sameLabel(title,playing.title))return false;
            // Browser IDs may be contextual. Use title with artist when available.
            return !artist.isEmpty() && sameLabel(artist,playing.artist);
        }
    }
    static final int DIFFERENT=-1, PENDING=-2;
    int index(MediaController c){
        if(c==null)return PENDING;
        try{return index(Track.from(c.getMetadata()));}
        catch(RuntimeException disconnected){return PENDING;}
    }
    private boolean hasTrackId(String id){
        if(!id.isEmpty())for(Track track:tracks)if(id.equals(track.id))return true;
        return false;
    }
    private int index(Track playing){
        boolean incomplete=playing.title.isEmpty(), familiarId=false, ambiguous=false;
        int byLabel=DIFFERENT;
        for(int n=0;n<tracks.size();n++){
            Track candidate=tracks.get(n);
            boolean exact=!playing.id.isEmpty() && playing.id.equals(candidate.id);
            if(candidate.matches(playing)){
                if(exact)return n;
                if(byLabel<0)byLabel=n;
                else if(!tracks.get(byLabel).id.equals(candidate.id))ambiguous=true;
            }
            if(exact)familiarId=true;
            if(sameLabel(candidate.title,playing.title) && playing.artist.isEmpty())incomplete=true;
        }
        if(byLabel>=0)return ambiguous || familiarId?PENDING:byLabel;
        return incomplete?PENDING:DIFFERENT;
    }
    private boolean agreesWithoutActiveNumber(Track selected,Track playing,List<QueueItem> queue){
        boolean exact=!selected.id.isEmpty() && selected.id.equals(playing.id);
        boolean playbackIdListed=false,selectedIdListed=false;
        String matchingId=null;
        for(QueueItem item:queue){
            if(item==null)continue;
            MediaDescription description=item.getDescription();
            Track row=Track.from(description);
            if(!playing.id.isEmpty() && playing.id.equals(row.id)){
                playbackIdListed=true;
                if(!selected.agreesWithQueueDetails(description))return false;
            }
            if(!selected.id.isEmpty() && selected.id.equals(row.id))selectedIdListed=true;
            if(!exact && selected.matches(row)){
                if(matchingId!=null && (row.id.isEmpty() || !row.id.equals(matchingId)))return false;
                matchingId=row.id;
            }
        }
        // Separate entries establish that these IDs are different recordings, rather than aliases.
        return exact || !playbackIdListed || !selectedIdListed;
    }
    int startIndex(MediaController player,MusicStartGate gate){
        if(player==null)return PENDING;
        try{
            Track playing=Track.from(player.getMetadata());
            int matched=index(playing);
            if(matched==DIFFERENT)return DIFFERENT;
            PlaybackState state=player.getPlaybackState();
            if(state==null)return matched;
            long activeItem=state.getActiveQueueItemId();
            if(activeItem==QueueItem.UNKNOWN_ID){
                if(matched<0)return matched;
                Track selected=tracks.get(matched);
                if(!selected.id.isEmpty() && selected.id.equals(playing.id) &&
                        (selected.artist.isEmpty() || !playing.artist.isEmpty()))return matched;
            }
            android.media.session.MediaSession.Token token=player.getSessionToken();
            if(matched>=0 && gate!=null && gate.sameVerifiedQueue(player,activeItem,matched,playing))return matched;
            List<QueueItem> queue;
            try{queue=player.getQueue();}
            catch(RuntimeException unavailable){return activeItem==QueueItem.UNKNOWN_ID?matched:PENDING;}
            if(activeItem==QueueItem.UNKNOWN_ID){
                if(queue==null || queue.isEmpty())return matched;
                if(!agreesWithoutActiveNumber(tracks.get(matched),playing,queue))return PENDING;
                if(gate!=null)gate.rememberVerifiedQueue(token,activeItem,matched,playing);
                return matched;
            }
            if(queue!=null)for(QueueItem item:queue){
                if(item==null || item.getQueueId()!=activeItem)continue;
                MediaDescription description=item.getDescription();
                Track queued=Track.from(description);
                if(matched==PENDING && !queued.id.isEmpty()){
                    // A contextual playback ID can leave two registered versions tied.
                    if(hasTrackId(playing.id))return PENDING;
                    for(int n=0;n<tracks.size();n++){
                        Track candidate=tracks.get(n);
                        if(queued.id.equals(candidate.id) && candidate.matches(playing)){matched=n;break;}
                    }
                }
                if(matched<0)return matched;
                Track selected=tracks.get(matched);
                if(selected.id.isEmpty() || !selected.id.equals(queued.id)){
                    if(hasTrackId(queued.id))return PENDING;
                    for(QueueItem other:queue){
                        if(other==null || other.getQueueId()==activeItem)continue;
                        MediaDescription alternative=other.getDescription();
                        if(!selected.id.isEmpty() && selected.id.equals(alternative.getMediaId()))return PENDING;
                        if((queued.id.isEmpty() || !queued.id.equals(alternative.getMediaId())) &&
                                selected.matches(Track.from(alternative)))return PENDING;
                    }
                }
                if(!queued.title.isEmpty() && !sameLabel(selected.title,queued.title))return PENDING;
                // A subtitle can be an album. Prefer an explicit artist when the item has the same ID.
                String artist=Track.explicitArtist(description);
                if(artist.isEmpty() && (selected.id.isEmpty() || !selected.id.equals(queued.id)))artist=queued.artist;
                if(!artist.isEmpty() && !selected.artist.isEmpty() && !sameLabel(selected.artist,artist))return PENDING;
                if(gate!=null)gate.rememberVerifiedQueue(token,activeItem,matched,playing);
                return matched;
            }
            if(queue!=null && matched>=0){
                String expected=tracks.get(matched).id;
                if(!expected.isEmpty())for(QueueItem item:queue){
                    if(item!=null && expected.equals(item.getDescription().getMediaId()))return PENDING;
                }
            }
            return matched;
        }catch(RuntimeException disconnected){return PENDING;}
    }
    String requestedId(int index,boolean useList){
        return useList&&!listId.isEmpty()?listId:tracks.get(index).id;
    }
    long queueId(MediaController player,int index){
        try{
            List<QueueItem> queue=player.getQueue();
            Track selected=tracks.get(index);
            long fallback=QueueItem.UNKNOWN_ID;
            String fallbackId="";
            boolean ambiguous=false;
            if(queue!=null)for(QueueItem item:queue){
                if(item==null)continue;
                MediaDescription description=item.getDescription();
                Track queued=Track.from(description);
                boolean exact=!selected.id.isEmpty() && selected.id.equals(queued.id);
                if(exact){
                    // A queue subtitle may identify the album. The exact media ID can
                    // select under mute even when the queue omits the track's labels.
                    if(selected.agreesWithQueueDetails(description))return item.getQueueId();
                    ambiguous=true;
                    continue;
                }
                if(!selected.matches(queued) || hasTrackId(queued.id))continue;
                if(fallback==QueueItem.UNKNOWN_ID){fallback=item.getQueueId();fallbackId=queued.id;}
                else if(queued.id.isEmpty() || !fallbackId.equals(queued.id))ambiguous=true;
            }
            if(!ambiguous)return fallback;
        }catch(RuntimeException unavailable){/* The queue can disappear when the player reconnects. */}
        return QueueItem.UNKNOWN_ID;
    }
    boolean sendId(MediaController player,int index,boolean useList,java.util.function.BooleanSupplier beforePlay){
        if(player==null)return false;
        String id=requestedId(index,useList);
        if(id.isEmpty())return false;
        try{
            PlaybackState s=player.getPlaybackState();
            if(s!=null && s.getActions()!=0 && (s.getActions() & PlaybackState.ACTION_PLAY_FROM_MEDIA_ID)==0)return false;
            if(!beforePlay.getAsBoolean())return false;
            player.getTransportControls().playFromMediaId(id,null);return true;
        }catch(RuntimeException ignored){return false;}
    }
    JSONObject json() throws JSONException {
        JSONArray rows=new JSONArray();
        for(Track t:tracks)rows.put(new JSONArray().put(t.id).put(t.title).put(t.artist));
        return new JSONObject().put("label",label).put("list",listId).put("tracks",rows);
    }
    static MusicChoice parse(JSONObject j) throws JSONException {
        if(j==null)return null;
        JSONArray rows=j.getJSONArray("tracks");List<Track> tracks=new ArrayList<>();
        for(int n=0;n<rows.length();n++){JSONArray r=rows.getJSONArray(n);tracks.add(new Track(r.getString(0),r.getString(1),r.getString(2)));}
        return tracks.isEmpty()?null:new MusicChoice(j.getString("label"),j.optString("list"),tracks);
    }
}

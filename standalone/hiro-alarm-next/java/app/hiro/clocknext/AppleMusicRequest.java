package app.hiro.clocknext;

import android.app.SearchManager;
import android.content.Intent;
import android.provider.MediaStore;

/** A user-selected playlist is resolved and played by the installed Apple Music app. */
public final class AppleMusicRequest {
    public static final String PLAYER = "com.apple.android.music";

    private AppleMusicRequest() {}
    static Intent song(MusicChoice.Track track){
        String query=(track.title+" "+track.artist).trim();
        if(query.isEmpty())throw new IllegalArgumentException("曲名がありません");
        return new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).setPackage(PLAYER)
            .putExtra(SearchManager.QUERY,query)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS,"vnd.android.cursor.item/audio")
            .putExtra(MediaStore.EXTRA_MEDIA_TITLE,track.title)
            .putExtra(MediaStore.EXTRA_MEDIA_ARTIST,track.artist);
    }

    public static Intent playlist(String name) {
        String query = name == null ? "" : name.trim();
        if (query.isEmpty()) throw new IllegalArgumentException("プレイリスト名を入力してください");
        return new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
                .setPackage(PLAYER)
                .putExtra(SearchManager.QUERY, query)
                .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Playlists.ENTRY_CONTENT_TYPE)
                .putExtra(MediaStore.EXTRA_MEDIA_PLAYLIST, query);
    }
}

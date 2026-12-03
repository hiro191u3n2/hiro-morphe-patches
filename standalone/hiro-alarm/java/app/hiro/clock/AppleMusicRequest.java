package app.hiro.clock;

import android.app.SearchManager;
import android.content.Intent;
import android.provider.MediaStore;

/** A user-selected playlist is resolved and played by the installed Apple Music app. */
public final class AppleMusicRequest {
    public static final String PLAYER = "com.apple.android.music";

    private AppleMusicRequest() {}

    public static Intent playlist(String name) {
        String query = name == null ? "" : name.trim();
        if (query.isEmpty()) throw new IllegalArgumentException("プレイリスト名を入力してください");
        return new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
                .setPackage(PLAYER)
                .putExtra(SearchManager.QUERY, query)
                .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "android.media.intent.focus.PLAYLIST")
                .putExtra("android.intent.extra.playlist", query);
    }
}

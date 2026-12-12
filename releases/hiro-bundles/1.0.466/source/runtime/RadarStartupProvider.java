package app.hiro.yradar;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

/** Reconnect the screen listener when Android recreates the host app's main process. */
public final class RadarStartupProvider extends ContentProvider {
    @Override public boolean onCreate() {
        new Handler(Looper.getMainLooper()).post(() -> {
            if (getContext() != null) RadarSchedule.get(getContext()).reconcile(false);
        });
        return true;
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) { return null; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { throw new UnsupportedOperationException(); }
}

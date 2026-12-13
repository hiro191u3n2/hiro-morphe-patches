package app.hiro.mxplay;
import android.net.Uri;
import android.os.Handler;
import android.os.Message;

public final class OpenVideo {
    // Local to FFPlayer.<clinit>. Never retain component capabilities or decoder instances.
    public static java.util.HashMap<String, Long> codecScan() {
        return new java.util.HashMap<>(48);
    }

    public static long codecId(java.util.HashMap<String, Long> scan, String mime) {
        Long cached = scan.get(mime);
        if (cached != null) return cached;
        long id = com.mxtech.media.FFPlayer.getCodec(mime);
        if (id != 0) scan.put(mime,id);
        return id;
    }
    public static boolean eligible(Uri uri) {
        if (uri == null) return false;
        String scheme = uri.getScheme();
        if (!("http".equals(scheme) || "https".equals(scheme))) return false;
        String p = uri.getPath();
        return p != null && (p.contains("mp4") || p.contains("mkv") || p.contains("m3u8") || p.contains("mpd"));
    }

    // Player-private Handler event 3 updates only the secondary progress bar.
    public static boolean post(Handler h, Message msg) {
        if (msg.what == 3 && msg.arg1 >= 0 && msg.arg1 <= 100 && msg.obj == null)
            h.removeMessages(3);
        return h.sendMessage(msg);
    }
}

package app.hiro.volumeace;

import android.app.NotificationManager;
import android.content.Context;
import android.media.AudioManager;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;
import it.braincrash.volumeace.LockServicePro;

/** Distinguishes the user's in-app widget edit from an automatic background lock restore. */
public final class LockWrites {
    private static final int MODE=0, RING=1, MEDIA=2;
    private static final long RETRY_MS=15000;
    private static final long[] retryAt=new long[3];
    private static final int[] deniedTarget=new int[3];

    private static final int RINGER_MODE=-1, UNKNOWN=-1;
    private static int read(AudioManager audio,int stream) {
        try {
            return stream==RINGER_MODE ? audio.getRingerMode() : audio.getStreamVolume(stream);
        } catch (RuntimeException unavailable) {
            // An optional snapshot must never prevent the user's actual volume write.
            return UNKNOWN;
        }
    }
    public static void setFromKnob(AudioManager audio,int stream,int level,int flags) {
        boolean ring=VolumeMonitor.running() && VolumeMonitor.ringLock(true);
        boolean media=VolumeMonitor.running() && VolumeMonitor.mediaLock(true);
        int oldRing=ring ? read(audio,AudioManager.STREAM_RING) : UNKNOWN;
        int oldMode=ring ? read(audio,RINGER_MODE) : UNKNOWN;
        int oldMedia=media ? read(audio,AudioManager.STREAM_MUSIC) : UNKNOWN;
        try {
            audio.setStreamVolume(stream,level,flags);
        } catch (SecurityException | IllegalStateException unavailable) {
            Log.w("VolumeAceWidget","Volume edit unavailable",unavailable);
            return;
        }
        // Capture the accepted level (including device-specific rounding). A linked stream
        // may also change. A preceding external edit to an unrelated stream is not adopted.
        if (ring) {
            int current=read(audio,AudioManager.STREAM_RING);
            int mode=read(audio,RINGER_MODE);
            if (current!=UNKNOWN && (stream==AudioManager.STREAM_RING || oldRing!=UNKNOWN && current!=oldRing)) LockServicePro.r=current;
            if (mode!=UNKNOWN && (stream==AudioManager.STREAM_RING || oldMode!=UNKNOWN && mode!=oldMode)) LockServicePro.t=mode;
        }
        if (media) {
            int current=read(audio,AudioManager.STREAM_MUSIC);
            if (current!=UNKNOWN && (stream==AudioManager.STREAM_MUSIC || oldMedia!=UNKNOWN && current!=oldMedia)) LockServicePro.s=current;
        }
    }

    private static boolean canTry(int key,int target) {
        return deniedTarget[key]!=target || SystemClock.uptimeMillis()>=retryAt[key];
    }
    private static void denied(int key,int target,RuntimeException cause) {
        deniedTarget[key]=target;
        retryAt[key]=SystemClock.uptimeMillis()+RETRY_MS;
        Log.w("VolumeAceWidget","Audio policy deferred a volume lock",cause);
    }
    public static void restoreStream(AudioManager audio,int stream,int level,int flags) {
        int key=stream==AudioManager.STREAM_RING ? RING : MEDIA;
        if (!canTry(key,level)) return;
        try {
            audio.setStreamVolume(stream,level,flags);
            retryAt[key]=0;
        } catch (SecurityException | IllegalStateException unavailable) {
            denied(key,level,unavailable);
        }
    }
    public static void restoreRingerMode(Context context,int mode,AudioManager audio) {
        if (!canTry(MODE,mode)) return;
        try {
            if (mode==AudioManager.RINGER_MODE_SILENT && Build.VERSION.SDK_INT>=23) {
                NotificationManager notifications=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);
                if (notifications==null || !notifications.isNotificationPolicyAccessGranted()) {
                    // Match the stock policy check without opening its permission dialog from a service.
                    deniedTarget[MODE]=mode;
                    retryAt[MODE]=SystemClock.uptimeMillis()+RETRY_MS;
                    return;
                }
            }
            audio.setRingerMode(mode);
            retryAt[MODE]=0;
        } catch (SecurityException | IllegalStateException unavailable) {
            denied(MODE,mode,unavailable);
        }
    }
}

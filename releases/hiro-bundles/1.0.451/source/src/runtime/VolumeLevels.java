package app.hiro.volumeace;

import android.content.Context;
import android.media.AudioManager;
import android.os.Build;

/** One coherent sample shared by the widgets during a monitor update. */
final class VolumeLevels {
    static final int[] STREAMS = {2, 5, 3, 4, 0, 1};
    static final int ALL = (1 << STREAMS.length) - 1;
    static final int RINGER_ROWS = 3;
    final int[] percent = new int[STREAMS.length];
    private final int[] volumes = new int[STREAMS.length];
    private final int[] maxima = new int[STREAMS.length];
    private int ringerMode;
    boolean initialized;

    static int maskForStream(int stream) {
        for (int i=0;i<STREAMS.length;i++) {
            if (STREAMS[i]==stream) return i<2 ? RINGER_ROWS : 1<<i;
        }
        return 0;
    }

    boolean read(Context c,int mask) {
        AudioManager audio=(AudioManager)c.getSystemService(Context.AUDIO_SERVICE);
        boolean changed=!initialized;
        if (!initialized) mask=ALL;
        if ((mask & RINGER_ROWS)!=0) {
            int mode=audio.getRingerMode();
            changed |= mode!=ringerMode;
            ringerMode=mode;
        }
        for (int i=0;i<STREAMS.length;i++) {
            if ((mask & (1<<i))==0) continue;
            int stream=STREAMS[i], volume=audio.getStreamVolume(stream), max=audio.getStreamMaxVolume(stream);
            // Android can apply ringer and Do Not Disturb policies to different streams.
            boolean muted=volume==0 || (Build.VERSION.SDK_INT>=23
                    ? audio.isStreamMute(stream)
                    : i<2 && ringerMode!=AudioManager.RINGER_MODE_NORMAL);
            int min=0;
            if (Build.VERSION.SDK_INT>=28 && (stream==AudioManager.STREAM_VOICE_CALL || stream==AudioManager.STREAM_ALARM))
                min=audio.getStreamMinVolume(stream);
            // The stock editor displays (current - minimum) / (maximum - minimum) for these sliders.
            int value=muted ? -1 : max<=min ? 0 : Math.min(100,Math.round(100f*Math.max(0,volume-min)/(max-min)));
            changed |= volumes[i]!=volume || maxima[i]!=max || percent[i]!=value;
            volumes[i]=volume;
            maxima[i]=max;
            percent[i]=value;
        }
        initialized=true;
        return changed;
    }
}

package app.hiro.clock;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import java.util.function.BooleanSupplier;

/** Keep the pre-alarm volume across retries and process restarts. */
final class AlarmVolume {
    private static final int MUSIC = AudioManager.STREAM_MUSIC;
    private static final int QUIET_FLAGS = AudioManager.FLAG_REMOVE_SOUND_AND_VIBRATE;
    private static final int FADE_STEPS = 5;
    private final SharedPreferences prefs;
    private final AudioManager audio;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean mediaHeld;
    private Runnable fade;

    AlarmVolume(Context c){
        prefs=c.createDeviceProtectedStorageContext().getSharedPreferences("ring_volume",Context.MODE_PRIVATE);
        audio=c.getSystemService(AudioManager.class);
    }

    private boolean remember(int stream){
        String key=Integer.toString(stream);
        if(prefs.contains(key))return true;
        return prefs.edit().putInt(key,audio.getStreamVolume(stream))
            .putBoolean(key+"mute",audio.isStreamMute(stream)).commit();
    }

    void holdMusic(){
        cancelFade();
        if(audio.isVolumeFixed())return;
        try{
            if(!remember(MUSIC))return;
            if(!mediaHeld || audio.getStreamVolume(MUSIC)>0)
                audio.setStreamVolume(MUSIC,0,QUIET_FLAGS);
            mediaHeld=true;
        }catch(SecurityException denied){}
    }

    void fadeInMusic(BooleanSupplier stillSelected){
        if(!mediaHeld || fade!=null || audio.isVolumeFixed())return;
        fade=new Runnable(){
            int step;
            @Override public void run(){
                if(!stillSelected.getAsBoolean()){holdMusic();return;}
                int max=audio.getStreamMaxVolume(MUSIC);
                int level=Math.max(1,Math.round(max*(++step/(float)FADE_STEPS)));
                try{
                    setAudibleLevel(MUSIC,level);
                }catch(SecurityException denied){fade=null;return;}
                if(step==FADE_STEPS){mediaHeld=false;fade=null;}
                else handler.postDelayed(this,55);
            }
        };
        // Let the player switch its output buffer, then recheck the selection at each step.
        handler.postDelayed(fade,120);
    }

    private void cancelFade(){
        if(fade!=null){handler.removeCallbacks(fade);fade=null;}
    }

    private void setAudibleLevel(int stream,int level){
        audio.setStreamVolume(stream,level,QUIET_FLAGS);
        if(level>0 && audio.isStreamMute(stream))
            audio.adjustStreamVolume(stream,AudioManager.ADJUST_UNMUTE,QUIET_FLAGS);
    }

    void maximum(int stream){
        if(audio.isVolumeFixed() || (prefs.contains(Integer.toString(stream)) && !(stream==MUSIC && mediaHeld)))return;
        try{
            if(!remember(stream))return;
            setAudibleLevel(stream,audio.getStreamMaxVolume(stream));
            if(stream==MUSIC)mediaHeld=false;
        }catch(SecurityException denied){}
    }

    void restore(int stream){
        if(stream==MUSIC){cancelFade();mediaHeld=false;}
        String key=Integer.toString(stream);
        if(!prefs.contains(key))return;
        int level=prefs.getInt(key,0);
        boolean mute=prefs.getBoolean(key+"mute",false);
        try{
            audio.setStreamVolume(stream,level,QUIET_FLAGS);
            if(mute && !audio.isStreamMute(stream))
                audio.adjustStreamVolume(stream,AudioManager.ADJUST_MUTE,QUIET_FLAGS);
        }catch(SecurityException denied){return;}
        prefs.edit().remove(key).remove(key+"mute").commit();
    }
    void restore(){restore(MUSIC);restore(AudioManager.STREAM_ALARM);}
}

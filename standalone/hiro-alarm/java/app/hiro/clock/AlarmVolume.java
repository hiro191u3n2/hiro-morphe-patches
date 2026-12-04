package app.hiro.clock;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;

/** Keep the pre-alarm volume across retries and process restarts. */
final class AlarmVolume {
    private static final int MUSIC = AudioManager.STREAM_MUSIC;
    private static final int QUIET_FLAGS = AudioManager.FLAG_REMOVE_SOUND_AND_VIBRATE;
    private static final int FADE_STEPS = 5;
    private final SharedPreferences prefs;
    private final AudioManager audio;
    private int musicStep;

    AlarmVolume(Context c){
        prefs=c.createDeviceProtectedStorageContext().getSharedPreferences("ring_volume",Context.MODE_PRIVATE);
        audio=c.getSystemService(AudioManager.class);
    }

    private boolean remember(int stream){
        String key=Integer.toString(stream);
        if(prefs.contains(key))return true;
        if(prefs.edit().putInt(key,audio.getStreamVolume(stream))
                .putBoolean(key+"mute",audio.isStreamMute(stream)).commit())return true;
        prefs.edit().remove(key).remove(key+"mute").commit();
        return false;
    }

    void prepareMusic(){
        musicStep=0;
        try{
            if(audio.isVolumeFixed())return;
            if(!remember(MUSIC))return;
            int start=Math.max(1,audio.getStreamMinVolume(MUSIC));
            setAudibleLevel(MUSIC,start);
        }catch(RuntimeException unavailable){}
    }

    boolean silenceUnverifiedMusic(){
        musicStep=0;
        try{
            boolean muted=audio.isStreamMute(MUSIC);
            int level=audio.getStreamVolume(MUSIC);
            if(muted && level==0)return true;
            if(audio.isVolumeFixed() || !remember(MUSIC))return muted;
            if(level!=0)audio.setStreamVolume(MUSIC,0,QUIET_FLAGS);
            // The rounded media index can already be zero on a fine-volume output route.
            if(!audio.isStreamMute(MUSIC))audio.adjustStreamVolume(MUSIC,AudioManager.ADJUST_MUTE,QUIET_FLAGS);
            return audio.isStreamMute(MUSIC) || audio.getStreamVolume(MUSIC)==0;
        }catch(RuntimeException unavailable){return false;}
    }

    /** Advance on a verified playback sample. Missing samples leave the last audible level intact. */
    boolean raiseSelectedMusic(){
        try{
            if(audio.isVolumeFixed())return false;
            if(!remember(MUSIC))return false;
            if(musicStep==FADE_STEPS && audio.getStreamVolume(MUSIC)>0 && !audio.isStreamMute(MUSIC))return false;
            int next=Math.min(FADE_STEPS,musicStep+1);
            int max=audio.getStreamMaxVolume(MUSIC);
            int level=Math.max(1,Math.round(max*(next/(float)FADE_STEPS)));
            setAudibleLevel(MUSIC,level);
            musicStep=next;
            return musicStep<FADE_STEPS;
        }catch(RuntimeException unavailable){return false;}
    }

    private void setAudibleLevel(int stream,int level){
        audio.setStreamVolume(stream,level,QUIET_FLAGS);
        if(level>0 && audio.isStreamMute(stream))
            audio.adjustStreamVolume(stream,AudioManager.ADJUST_UNMUTE,QUIET_FLAGS);
    }

    boolean maximum(int stream){
        try{
            if(audio.isVolumeFixed())return true;
            if(!remember(stream))return false;
            setAudibleLevel(stream,audio.getStreamMaxVolume(stream));
            return audio.getStreamVolume(stream)>0 && !audio.isStreamMute(stream);
        }catch(RuntimeException unavailable){return false;}
    }

    void restore(int stream){
        if(stream==MUSIC)musicStep=0;
        String key=Integer.toString(stream);
        if(!prefs.contains(key))return;
        int level;
        boolean mute;
        try{
            level=prefs.getInt(key,0);
            mute=prefs.getBoolean(key+"mute",false);
        }catch(ClassCastException invalidBackup){
            prefs.edit().remove(key).remove(key+"mute").commit();
            return;
        }
        try{
            audio.setStreamVolume(stream,level,QUIET_FLAGS);
            if(mute!=audio.isStreamMute(stream)){
                audio.adjustStreamVolume(stream,mute?AudioManager.ADJUST_MUTE:AudioManager.ADJUST_UNMUTE,QUIET_FLAGS);
                if(!mute && audio.getStreamVolume(stream)!=level)audio.setStreamVolume(stream,level,QUIET_FLAGS);
            }
        }catch(RuntimeException unavailable){return;}
        prefs.edit().remove(key).remove(key+"mute").commit();
    }
    void restore(){restore(MUSIC);restore(AudioManager.STREAM_ALARM);}
}

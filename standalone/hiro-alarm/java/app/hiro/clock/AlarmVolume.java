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
        return prefs.edit().putInt(key,audio.getStreamVolume(stream))
            .putBoolean(key+"mute",audio.isStreamMute(stream)).commit();
    }

    void prepareMusic(){
        musicStep=0;
        if(audio.isVolumeFixed())return;
        try{
            if(!remember(MUSIC))return;
            int start=Math.max(1,audio.getStreamMinVolume(MUSIC));
            setAudibleLevel(MUSIC,start);
        }catch(SecurityException denied){}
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
        }catch(SecurityException denied){return false;}
    }

    /** Advance on a verified playback sample. Missing samples leave the last audible level intact. */
    boolean raiseSelectedMusic(){
        if(audio.isVolumeFixed())return false;
        try{
            if(!remember(MUSIC))return false;
            if(musicStep==FADE_STEPS && audio.getStreamVolume(MUSIC)>0 && !audio.isStreamMute(MUSIC))return false;
            int next=Math.min(FADE_STEPS,musicStep+1);
            int max=audio.getStreamMaxVolume(MUSIC);
            int level=Math.max(1,Math.round(max*(next/(float)FADE_STEPS)));
            setAudibleLevel(MUSIC,level);
            musicStep=next;
            return musicStep<FADE_STEPS;
        }catch(SecurityException denied){return false;}
    }

    private void setAudibleLevel(int stream,int level){
        audio.setStreamVolume(stream,level,QUIET_FLAGS);
        if(level>0 && audio.isStreamMute(stream))
            audio.adjustStreamVolume(stream,AudioManager.ADJUST_UNMUTE,QUIET_FLAGS);
    }

    void maximum(int stream){
        if(audio.isVolumeFixed())return;
        try{
            if(!remember(stream))return;
            setAudibleLevel(stream,audio.getStreamMaxVolume(stream));
        }catch(SecurityException denied){}
    }

    void restore(int stream){
        if(stream==MUSIC)musicStep=0;
        String key=Integer.toString(stream);
        if(!prefs.contains(key))return;
        int level=prefs.getInt(key,0);
        boolean mute=prefs.getBoolean(key+"mute",false);
        try{
            audio.setStreamVolume(stream,level,QUIET_FLAGS);
            if(mute!=audio.isStreamMute(stream)){
                audio.adjustStreamVolume(stream,mute?AudioManager.ADJUST_MUTE:AudioManager.ADJUST_UNMUTE,QUIET_FLAGS);
                if(!mute && audio.getStreamVolume(stream)!=level)audio.setStreamVolume(stream,level,QUIET_FLAGS);
            }
        }catch(SecurityException denied){return;}
        prefs.edit().remove(key).remove(key+"mute").commit();
    }
    void restore(){restore(MUSIC);restore(AudioManager.STREAM_ALARM);}
}

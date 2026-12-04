package app.hiro.clock;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;

/** Only alter the stream the alarm uses. A process restart must not lose its previous level. */
final class AlarmVolume {
    private final SharedPreferences prefs;
    private final AudioManager audio;
    private boolean mediaHeld;
    AlarmVolume(Context c){
        prefs=c.createDeviceProtectedStorageContext().getSharedPreferences("ring_volume",Context.MODE_PRIVATE);
        audio=c.getSystemService(AudioManager.class);
    }
    private boolean remember(int stream){
        String key=Integer.toString(stream);
        if(prefs.contains(key))return true;
        int original=audio.getStreamVolume(stream);
        boolean muted=audio.isStreamMute(stream);
        if(!prefs.edit().putInt(key,original).putBoolean(key+"mute",muted).commit())return false;
        if(muted){
            audio.adjustStreamVolume(stream,AudioManager.ADJUST_UNMUTE,0);
            int unmuted=audio.getStreamVolume(stream);
            if(unmuted>0)prefs.edit().putInt(key,unmuted).commit();
        }
        return true;
    }
    void holdMusic(){
        if(mediaHeld || audio.isVolumeFixed())return;
        try{
            if(!remember(AudioManager.STREAM_MUSIC))return;
            audio.setStreamVolume(AudioManager.STREAM_MUSIC,0,0);mediaHeld=true;
        }catch(SecurityException denied){}
    }
    void maximum(int stream){
        if(audio.isVolumeFixed() || (prefs.contains(Integer.toString(stream)) && !(stream==AudioManager.STREAM_MUSIC && mediaHeld)))return;
        try{
            if(!remember(stream))return;
            audio.setStreamVolume(stream,audio.getStreamMaxVolume(stream),0);
            if(stream==AudioManager.STREAM_MUSIC)mediaHeld=false;
        }catch(SecurityException denied){/* System volume policy takes precedence. */}
    }
    void restore(int stream){
        String key=Integer.toString(stream);
        if(!prefs.contains(key))return;
        int level=prefs.getInt(key,0);boolean mute=prefs.getBoolean(key+"mute",false);
        try{
            audio.setStreamVolume(stream,level,0);
            if(mute && !audio.isStreamMute(stream))audio.adjustStreamVolume(stream,AudioManager.ADJUST_MUTE,0);
        }catch(SecurityException denied){return;}
        prefs.edit().remove(key).remove(key+"mute").commit();
        if(stream==AudioManager.STREAM_MUSIC)mediaHeld=false;
    }
    void restore(){restore(AudioManager.STREAM_MUSIC);restore(AudioManager.STREAM_ALARM);}
}

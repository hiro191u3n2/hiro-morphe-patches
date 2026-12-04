package app.hiro.clock;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.util.SparseArray;
import android.util.SparseIntArray;

/** Keep the pre-alarm volume across retries and process restarts. */
final class AlarmVolume {
    private static final int MUSIC = AudioManager.STREAM_MUSIC;
    private static final int QUIET_FLAGS = AudioManager.FLAG_REMOVE_SOUND_AND_VIBRATE;
    private static final int FADE_STEPS = 5;
    private static final Handler handler=new Handler(Looper.getMainLooper());
    private static final SparseArray<Runnable> pendingRestores=new SparseArray<>(2);
    private final SharedPreferences prefs, recoveryPrefs;
    private final AudioManager audio;
    private final SparseIntArray partialMaximumWrites=new SparseIntArray(2);
    private int musicStep;

    AlarmVolume(Context c){
        Context storage=c.createDeviceProtectedStorageContext();
        prefs=storage.getSharedPreferences("ring_volume",Context.MODE_PRIVATE);
        recoveryPrefs=storage.getSharedPreferences("ring_volume_recovery",Context.MODE_PRIVATE);
        audio=c.getSystemService(AudioManager.class);
    }

    private static void cancelRestore(int stream){
        Runnable previous=pendingRestores.get(stream);
        if(previous!=null){
            handler.removeCallbacks(previous);
            pendingRestores.remove(stream);
        }
    }

    private boolean remember(int stream){
        cancelRestore(stream);
        String key=Integer.toString(stream);
        if(prefs.contains(key) || recoveryPrefs.contains(key))return true;
        int original=audio.getStreamVolume(stream);
        boolean muted=audio.isStreamMute(stream);
        if(prefs.edit().putInt(key,original).putBoolean(key+"mute",muted).commit())return true;
        // A failed commit can still change the in-process map. Keep a durable
        // original in a separate file before raising a silent alarm stream.
        prefs.edit().remove(key).remove(key+"mute").commit();
        if(recoveryPrefs.edit().putInt(key,original).putBoolean(key+"mute",muted).commit())return true;
        recoveryPrefs.edit().remove(key).remove(key+"mute").commit();
        return false;
    }

    void prepareMusic(){
        musicStep=0;
        partialMaximumWrites.delete(MUSIC);
        try{
            if(audio.isVolumeFixed())return;
            if(!remember(MUSIC))return;
            int start=Math.max(1,audio.getStreamMinVolume(MUSIC));
            setAudibleLevel(MUSIC,start);
        }catch(RuntimeException unavailable){}
    }

    boolean silenceUnverifiedMusic(){
        musicStep=0;
        partialMaximumWrites.delete(MUSIC);
        try{
            boolean muted=audio.isStreamMute(MUSIC);
            int level=audio.getStreamVolume(MUSIC);
            if(muted && level==0){cancelRestore(MUSIC);return true;}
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
            if(next==FADE_STEPS){
                if(applyMaximum(MUSIC,max))musicStep=next;
                else musicStep=FADE_STEPS-1;
                return false;
            }
            int level=Math.max(1,Math.round(max*(next/(float)FADE_STEPS)));
            setAudibleLevel(MUSIC,level);
            musicStep=next;
            return true;
        }catch(RuntimeException unavailable){return false;}
    }

    private void setAudibleLevel(int stream,int level){
        audio.setStreamVolume(stream,level,QUIET_FLAGS);
        if(level>0 && audio.isStreamMute(stream))
            audio.adjustStreamVolume(stream,AudioManager.ADJUST_UNMUTE,QUIET_FLAGS);
    }

    boolean audible(int stream){
        try{return audio.getStreamVolume(stream)>0 && !audio.isStreamMute(stream);}
        catch(RuntimeException unavailable){return false;}
    }

    private boolean applyMaximum(int stream,int max){
        setAudibleLevel(stream,max);
        int level=audio.getStreamVolume(stream);
        if(level<=0 || audio.isStreamMute(stream))return false;
        // A route change can discard a write. Give a persistent hardware ceiling precedence.
        if(level>=max || partialMaximumWrites.get(stream)>=3){
            partialMaximumWrites.delete(stream);
            return true;
        }
        partialMaximumWrites.put(stream,partialMaximumWrites.get(stream)+1);
        return false;
    }

    boolean maximum(int stream){
        try{
            if(audio.isVolumeFixed())return true;
            if(!remember(stream))return false;
            return applyMaximum(stream,audio.getStreamMaxVolume(stream));
        }catch(RuntimeException unavailable){return false;}
    }

    void restore(int stream){restore(stream,0);}

    private void restore(int stream,int attempt){
        cancelRestore(stream);
        if(stream==MUSIC)musicStep=0;
        String key=Integer.toString(stream);
        SharedPreferences backup=recoveryPrefs.contains(key)?recoveryPrefs:prefs;
        if(!backup.contains(key))return;
        int level;
        boolean mute;
        try{
            level=backup.getInt(key,0);
            mute=backup.getBoolean(key+"mute",false);
        }catch(ClassCastException invalidBackup){
            backup.edit().remove(key).remove(key+"mute").commit();
            return;
        }
        try{
            audio.setStreamVolume(stream,level,QUIET_FLAGS);
            if(mute!=audio.isStreamMute(stream)){
                audio.adjustStreamVolume(stream,mute?AudioManager.ADJUST_MUTE:AudioManager.ADJUST_UNMUTE,QUIET_FLAGS);
                if(!mute && audio.getStreamVolume(stream)!=level)audio.setStreamVolume(stream,level,QUIET_FLAGS);
            }
            int actual=audio.getStreamVolume(stream);
            if(mute==audio.isStreamMute(stream) && (actual==level || (mute && actual==0))){
                backup.edit().remove(key).remove(key+"mute").commit();
                return;
            }
        }catch(RuntimeException unavailable){/* Keep the pre-alarm value until Android applies it. */}
        if(attempt<3){
            Runnable retry=()->restore(stream,attempt+1);
            pendingRestores.put(stream,retry);
            handler.postDelayed(retry,250L<<attempt);
        }
    }
    void restore(){restore(MUSIC);restore(AudioManager.STREAM_ALARM);}
}

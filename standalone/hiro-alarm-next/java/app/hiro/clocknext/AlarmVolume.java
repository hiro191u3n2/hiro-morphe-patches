package app.hiro.clocknext;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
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
    private static final String PORT_SESSION=java.util.UUID.randomUUID().toString();
    private static final SparseArray<Runnable> pendingRestores=new SparseArray<>(2);
    private final SharedPreferences prefs, recoveryPrefs;
    private final AudioManager audio;
    private final SparseIntArray partialMaximumWrites=new SparseIntArray(2);
    private final SparseArray<String> activeOutputs=new SparseArray<>(2);
    private String mutedMusicOutput;
    private int musicStep;

    AlarmVolume(Context c){
        Context storage=c.createDeviceProtectedStorageContext();
        prefs=storage.getSharedPreferences("ring_volume",Context.MODE_PRIVATE);
        recoveryPrefs=storage.getSharedPreferences("ring_volume_recovery",Context.MODE_PRIVATE);
        audio=c.getApplicationContext().getSystemService(AudioManager.class);
        discardOldPorts(prefs);discardOldPorts(recoveryPrefs);
    }
    private static void discardOldPorts(SharedPreferences storage){
        SharedPreferences.Editor removed=null;
        for(String key:storage.getAll().keySet()){
            if(key.contains(".port.") && !key.contains(".port."+PORT_SESSION+".")){
                if(removed==null)removed=storage.edit();
                removed.remove(key);
            }
        }
        if(removed!=null)removed.apply();
    }

    private static void cancelRestore(int stream){
        Runnable previous=pendingRestores.get(stream);
        if(previous!=null){
            handler.removeCallbacks(previous);
            pendingRestores.remove(stream);
        }
    }

    // Android's public stream APIs read/write the currently routed output.
    private String outputKey(int stream){
        String prefix=Integer.toString(stream);
        try{
            AudioAttributes attributes=new AudioAttributes.Builder().setLegacyStreamType(stream).build();
            java.util.TreeSet<String> routes=new java.util.TreeSet<>();
            boolean temporary=false;
            for(AudioDeviceInfo device:audio.getAudioDevicesForAttributes(attributes)){
                int type=device.getType();
                String address=device.getAddress();
                boolean radio=type==AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || type==AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    type==AudioDeviceInfo.TYPE_BLE_HEADSET || type==AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                    type==AudioDeviceInfo.TYPE_BLE_BROADCAST || type==AudioDeviceInfo.TYPE_HEARING_AID;
                if(radio && (address==null || address.isEmpty() || address.contains("X") || address.equals("02:00:00:00:00:00"))){
                    int port=device.getId();
                    if(port<=0)return prefix+"?";
                    temporary=true;address=port+":"+address;
                }
                routes.add(type+":"+address);
            }
            if(!routes.isEmpty()){
                String signature=android.text.TextUtils.join("|",routes);
                return prefix+(temporary?".port."+PORT_SESSION+".":".")+
                    java.util.UUID.nameUUIDFromBytes(signature.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        }catch(RuntimeException unavailable){/* Some devices do not report routing. */}
        return prefix;
    }
    private boolean hasOutputBackup(int stream){
        String prefix=stream+".";
        for(String key:prefs.getAll().keySet())if(key.startsWith(prefix))return true;
        for(String key:recoveryPrefs.getAll().keySet())if(key.startsWith(prefix))return true;
        return false;
    }
    private String backupKey(int stream,String output){
        String legacy=Integer.toString(stream);
        if(output.endsWith("?"))return null;
        if(legacy.equals(output) && hasOutputBackup(stream))return null;
        if(prefs.contains(legacy) || recoveryPrefs.contains(legacy)){
            if(output.equals(legacy) || (!prefs.contains(legacy+"unrouted") && !recoveryPrefs.contains(legacy+"unrouted")))return legacy;
        }
        return output;
    }
    private boolean remember(int stream){
        cancelRestore(stream);
        String output=outputKey(stream);
        boolean changed=!output.equals(activeOutputs.get(stream));
        if(changed){
            activeOutputs.put(stream,output);
            partialMaximumWrites.delete(stream);
            if(stream==MUSIC)musicStep=0;
        }
        String key=backupKey(stream,output);
        if(key==null)return false;
        if(changed && key.equals(output) && key.contains(".")){
            SharedPreferences backup=recoveryPrefs.contains(key)?recoveryPrefs:prefs;
            if(backup.contains(key) && !unchangedSinceWrite(backup,key,stream))forget(backup,key);
        }
        if(prefs.contains(key) || recoveryPrefs.contains(key))return true;
        int original=audio.getStreamVolume(stream);
        boolean muted=audio.isStreamMute(stream);
        if(saveOriginal(prefs,key,original,muted))return true;
        // A failed commit can still change the in-process map. Keep a durable
        // original in a separate file before raising a silent alarm stream.
        forget(prefs,key);
        if(saveOriginal(recoveryPrefs,key,original,muted))return true;
        forget(recoveryPrefs,key);
        return false;
    }
    private static boolean saveOriginal(SharedPreferences storage,String key,int level,boolean mute){
        SharedPreferences.Editor e=storage.edit().putInt(key,level).putBoolean(key+"mute",mute);
        if(!key.contains("."))e.putBoolean(key+"unrouted",true);
        return e.commit();
    }
    private static void forget(SharedPreferences backup,String key){
        backup.edit().remove(key).remove(key+"mute").remove(key+"last").remove(key+"lastMute")
            .remove(key+"wanted").remove(key+"unrouted").commit();
    }
    private boolean newlyRoutedMuteIsAmbiguous(){
        // An app-induced stream mute and a previously muted headset look the same.
        return mutedMusicOutput!=null && !mutedMusicOutput.equals(outputKey(MUSIC)) && audio.isStreamMute(MUSIC);
    }
    private boolean unchangedSinceWrite(SharedPreferences backup,String key,int stream){
        int level=audio.getStreamVolume(stream);
        boolean mute=audio.isStreamMute(stream);
        return (backup.getInt(key+"wanted",-1)==level && (level==0 || !mute)) ||
            (backup.getInt(key+"last",-1)==level && backup.getBoolean(key+"lastMute",!mute)==mute);
    }
    private boolean prepareWrite(int stream,int wanted){
        String output=activeOutputs.get(stream);
        if(output==null || !output.equals(outputKey(stream)))return false;
        String key=backupKey(stream,output);
        if(key==null)return false;
        SharedPreferences backup=recoveryPrefs.contains(key)?recoveryPrefs:prefs;
        return saveRequest(backup,key,wanted);
    }
    private static boolean saveRequest(SharedPreferences backup,String key,int wanted){
        // Keep the requested index across process death between the write and its readback.
        String field=key+"wanted";
        int previous=backup.getInt(field,-1);
        if(backup.edit().putInt(field,wanted).commit())return true;
        SharedPreferences.Editor undo=backup.edit();
        if(previous<0)undo.remove(field);else undo.putInt(field,previous);
        undo.commit();return false;
    }
    private void recordWrite(int stream,String output,String key){
        if(key==null)return;
        SharedPreferences backup=recoveryPrefs.contains(key)?recoveryPrefs:prefs;
        try{
            int level=audio.getStreamVolume(stream);
            boolean muted=audio.isStreamMute(stream);
            if(output.equals(outputKey(stream)) && backup.contains(key)){
                SharedPreferences.Editor state=backup.edit().putInt(key+"last",level).putBoolean(key+"lastMute",muted);
                if(level==backup.getInt(key+"wanted",-1) && muted==(level==0))state.remove(key+"wanted");
                state.apply();
            }
        }catch(RuntimeException unavailable){/* The pending request can still be recognized on recovery. */}
    }
    private void recordActiveWrite(int stream){
        String output=activeOutputs.get(stream);
        recordWrite(stream,output,backupKey(stream,output));
    }

    void prepareMusic(){
        musicStep=0;
        partialMaximumWrites.delete(MUSIC);
        try{
            if(audio.isVolumeFixed())return;
            if(newlyRoutedMuteIsAmbiguous())return;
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
            if(!prepareWrite(MUSIC,0))return muted;
            try{
                if(level!=0)audio.setStreamVolume(MUSIC,0,QUIET_FLAGS);
                // The rounded media index can already be zero on a fine-volume output route.
                if(!muted && activeOutputs.get(MUSIC).contains("."))mutedMusicOutput=activeOutputs.get(MUSIC);
                if(!audio.isStreamMute(MUSIC))audio.adjustStreamVolume(MUSIC,AudioManager.ADJUST_MUTE,QUIET_FLAGS);
                return audio.isStreamMute(MUSIC) || audio.getStreamVolume(MUSIC)==0;
            }finally{recordActiveWrite(MUSIC);}
        }catch(RuntimeException unavailable){return false;}
    }

    /** Advance on a verified playback sample. Missing samples leave the last audible level intact. */
    boolean raiseSelectedMusic(){
        try{
            if(audio.isVolumeFixed())return false;
            if(newlyRoutedMuteIsAmbiguous())return false;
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
            if(!setAudibleLevel(MUSIC,level))return false;
            musicStep=next;
            return true;
        }catch(RuntimeException unavailable){return false;}
    }

    private boolean setAudibleLevel(int stream,int level){
        if(!prepareWrite(stream,level))return false;
        try{
            audio.setStreamVolume(stream,level,QUIET_FLAGS);
            if(level>0 && audio.isStreamMute(stream))
                audio.adjustStreamVolume(stream,AudioManager.ADJUST_UNMUTE,QUIET_FLAGS);
            if(stream==MUSIC && !audio.isStreamMute(MUSIC))mutedMusicOutput=null;
            return true;
        }finally{recordActiveWrite(stream);}
    }

    boolean audible(int stream){
        try{
            String previous=activeOutputs.get(stream);
            return (previous==null || previous.equals(outputKey(stream))) &&
                audio.getStreamVolume(stream)>0 && !audio.isStreamMute(stream);
        }
        catch(RuntimeException unavailable){return false;}
    }

    private boolean applyMaximum(int stream,int max){
        if(!setAudibleLevel(stream,max))return false;
        int level=audio.getStreamVolume(stream);
        if(level<=0 || audio.isStreamMute(stream))return false;
        // A route change can discard a write. Give a persistent hardware ceiling precedence.
        if(level>=max || partialMaximumWrites.get(stream)>=3){
            partialMaximumWrites.delete(stream);
            if(level<max){
                String output=activeOutputs.get(stream),key=backupKey(stream,output);
                if(key!=null && output.equals(outputKey(stream))){
                    SharedPreferences backup=recoveryPrefs.contains(key)?recoveryPrefs:prefs;
                    backup.edit().remove(key+"wanted").apply();
                }
            }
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
        String output=outputKey(stream);
        String key=backupKey(stream,output);
        String previous=activeOutputs.get(stream);
        activeOutputs.remove(stream);
        SharedPreferences backup=key!=null && recoveryPrefs.contains(key)?recoveryPrefs:prefs;
        if(key==null || !backup.contains(key)){retryOtherOutputs(stream,attempt);return;}
        int level;
        boolean mute;
        try{
            level=backup.getInt(key,0);
            mute=backup.getBoolean(key+"mute",false);
        }catch(ClassCastException invalidBackup){
            forget(backup,key);
            retryOtherOutputs(stream,attempt);return;
        }
        boolean attempted=false;
        try{
            boolean observed=key.contains(".") || backup.contains(key+"last") || backup.contains(key+"wanted");
            if(observed && !output.equals(previous) && !unchangedSinceWrite(backup,key,stream)){
                // A user or the returning device chose a different setting while disconnected.
                forget(backup,key);retryOtherOutputs(stream,attempt);return;
            }
            if(!output.equals(outputKey(stream))){retry(stream,attempt);return;}
            saveRequest(backup,key,level);
            attempted=true;
            audio.setStreamVolume(stream,level,QUIET_FLAGS);
            if(mute!=audio.isStreamMute(stream)){
                audio.adjustStreamVolume(stream,mute?AudioManager.ADJUST_MUTE:AudioManager.ADJUST_UNMUTE,QUIET_FLAGS);
                if(!mute && audio.getStreamVolume(stream)!=level)audio.setStreamVolume(stream,level,QUIET_FLAGS);
            }
            int actual=audio.getStreamVolume(stream);
            if(mute==audio.isStreamMute(stream) && (actual==level || (mute && actual==0))){
                forget(backup,key);
                retryOtherOutputs(stream,attempt);return;
            }
        }catch(RuntimeException unavailable){/* Keep the pre-alarm value until Android applies it. */}
        if(attempted)recordWrite(stream,output,key);
        retry(stream,attempt);
    }
    private void retryOtherOutputs(int stream,int attempt){
        if(hasOutputBackup(stream))retry(stream,attempt);
    }
    private void retry(int stream,int attempt){
        if(attempt>=3)return;
        // Later reconnects are also checked on the next app open or alarm.
        Runnable retry=()->restore(stream,attempt+1);
        pendingRestores.put(stream,retry);
        handler.postDelayed(retry,250L<<attempt);
    }
    void restore(){restore(MUSIC);restore(AudioManager.STREAM_ALARM);}
}

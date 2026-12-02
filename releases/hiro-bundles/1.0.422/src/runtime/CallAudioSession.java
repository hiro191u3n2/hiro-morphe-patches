package app.zipper.knot;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioRouting;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;

final class CallAudioSession {
    static final Handler MAIN = new Handler(Looper.getMainLooper());
    final Object owner;
    final CallProfile profile;
    final AudioManager manager;
    volatile VoiceEndpoint mic, playback;
    volatile boolean hardwareNoise, hardwareEcho, unavailable, alive=true;
    private final VoiceEffects ns=new VoiceEffects(false), aec=new VoiceEffects(true);
    private AudioTrack observed;
    private final AudioRouting.OnRoutingChangedListener listener=router->refresh();
    private final Runnable refreshTask=this::refresh;
    Runnable updateUi;

    CallAudioSession(Context context,Object owner,String peer) {
        this.owner=owner;
        manager=(AudioManager)context.getSystemService(Context.AUDIO_SERVICE);
        profile=new CallProfile(context.getSharedPreferences("knot_call_audio_v1",0),peer);
        schedule();
    }
    void schedule(){ MAIN.removeCallbacks(refreshTask); MAIN.post(refreshTask); }
    synchronized void attach(Object device) {
        if (!alive) return;
        VoiceEndpoint ep=VoiceEndpoint.from(device);
        if (device instanceof AudioTrack) playback=ep;
        else {
            if (mic!=null) mic.configureNoise(false,false,this::schedule);
            mic=ep;
        }
        schedule();
    }
    synchronized void detached(Object device) {
        VoiceEndpoint p=playback, m=mic;
        if (p!=null && p.device==device) playback=null;
        if (m!=null && m.device==device) {
            m.configureNoise(false,false,this::schedule);
            mic=null;
        }
        schedule();
    }
    synchronized void close() {
        alive=false;
        if (mic!=null) mic.configureNoise(false,false,this::schedule);
        mic=null; playback=null; schedule();
    }

    void refresh() {
        VoiceEndpoint p=playback, m=mic;
        AudioTrack track=p==null ? null : (AudioTrack)p.device;
        if (track!=observed) {
            if (observed!=null) try { observed.removeOnRoutingChangedListener(listener); } catch (RuntimeException ignored) {}
            observed=track;
            if (track!=null) try { track.addOnRoutingChangedListener(listener,MAIN); } catch (RuntimeException ignored) {}
        }
        if (!alive) {
            hardwareEcho=false; hardwareNoise=false; ns.release(); aec.release();
            if (updateUi!=null) updateUi.run();
            updateUi=null;
            return;
        }
        boolean routeChanged=false;
        try {
            AudioDeviceInfo routed=track==null ? null : track.getRoutedDevice();
            routeChanged=profile.route(manager,routed);
        } catch (RuntimeException ignored) {}
        int session=0;
        if (m!=null) try { session=((AudioRecord)m.device).getAudioSessionId(); } catch (RuntimeException ignored) {}
        CallProfile.NoiseMode mode = profile.tuning.noiseMode;
        boolean preferNeural = mode == CallProfile.NoiseMode.RNNOISE;
        boolean useDevice = mode == CallProfile.NoiseMode.DEVICE || (preferNeural && m!=null && !m.supportsNeural());
        hardwareNoise=ns.configure(session,useDevice);
        if (m!=null) m.configureNoise(preferNeural,routeChanged,this::schedule);
        hardwareEcho=aec.configure(session,profile.tuning.cancel);
        if (updateUi!=null) updateUi.run();
    }
    void changed(){profile.save(); refresh();}
}

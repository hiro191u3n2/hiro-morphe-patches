package app.zipper.knot;

import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.NoiseSuppressor;

/** Only touches the recording session owned by the matched call. Accessed on the main looper. */
final class VoiceEffects {
    private AudioEffect effect;
    private boolean previouslyEnabled, changed;
    private int session;
    private final boolean echo;
    VoiceEffects(boolean echo){this.echo=echo;}

    boolean configure(int id, boolean requested) {
        if (!requested || id<=0 || session!=id) release();
        if (!requested || id<=0) return false;
        try {
            if (effect==null) {
                if (echo ? !AcousticEchoCanceler.isAvailable() : !NoiseSuppressor.isAvailable()) return false;
                effect=echo ? AcousticEchoCanceler.create(id) : NoiseSuppressor.create(id);
                if (effect==null) return false;
                session=id; previouslyEnabled=effect.getEnabled();
            }
            if (!effect.getEnabled() && effect.hasControl()) {
                if (effect.setEnabled(true)==AudioEffect.SUCCESS) changed=true;
            }
            return effect.getEnabled();
        } catch (RuntimeException error) { release(); return false; }
    }
    void release() {
        if (effect!=null) {
            try { if (changed && effect.hasControl()) effect.setEnabled(previouslyEnabled); }
            catch (RuntimeException ignored) {}
            try { effect.release(); } catch (RuntimeException ignored) {}
        }
        effect=null; session=0; changed=false;
    }
}

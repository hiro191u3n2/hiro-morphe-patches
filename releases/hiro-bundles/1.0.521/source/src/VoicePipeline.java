package app.zipper.knot;

import java.util.Arrays;
import static app.zipper.knot.StudioFlags.*;

/** One direction. PCM16 in and out, with a single final quantizer. */
final class VoicePipeline {
    final int channels;
    private final boolean tx;
    private final VoicePcm pre;
    private final VoiceStudio nativeStudio;
    // Bounded workspace only for paths without the neural 480-sample block.
    private final float[] work = new float[480];

    VoicePipeline(int rate, int channels, boolean tx) {
        this.channels=channels;
        this.tx=tx;
        pre=new VoicePcm(rate,channels);
        nativeStudio=new VoiceStudio(rate,channels,tx);
    }
    void reset() {
        pre.reset();
        nativeStudio.reset();
        Arrays.fill(work,0f);
    }
    void copyState(VoicePipeline other) {
        pre.copyState(other.pre);
        nativeStudio.copyState(other.nativeStudio);
    }

    void process(byte[] src, int offset, byte[] dst, int dest, int bytes, MicNoiseFilter ai,
                 int flags, int strength, float gain, boolean clear, boolean gate) {
        final boolean soft=clear || gain>1f || (flags&PEAK)!=0;
        final boolean legacy=tx && (flags&~TXAI)==0;
        final int end=offset+bytes;
        if (ai!=null) {
            // Legacy TX with only RNNoise selected uses the unblended network.
            for(int i=offset,j=dest;i<end;i+=2,j+=2) {
                float x=(src[i]&255)|(src[i+1]<<8);
                if(clear) x=pre.filter(x,true,false);
                float y=ai.push(x,flags,legacy?0:strength,true);
                VoicePcm.store(dst,j,y*gain,soft);
            }
            return;
        }
        // AI off, still loading, low latency, or unsupported layout. Never
        // make this path wait for a frame and never mix interleaved channels.
        for(int i=offset,j=dest;i<end;) {
            int n=Math.min(work.length,(end-i)/2);
            for(int k=0;k<n;k++,i+=2) {
                float x=(src[i]&255)|(src[i+1]<<8);
                work[k]=(clear||gate)?pre.filter(x,clear,gate):x;
            }
            nativeStudio.processFloat(work,n,flags,strength);
            for(int k=0;k<n;k++,j+=2) VoicePcm.store(dst,j,work[k]*gain,soft);
            Arrays.fill(work,0,n,0f);
        }
    }
}

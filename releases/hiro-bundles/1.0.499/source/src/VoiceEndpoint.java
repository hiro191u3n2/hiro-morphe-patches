package app.zipper.knot;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTrack;
import io.github.libxposed.api.XposedInterface.Chain;
import java.util.Arrays;
import java.util.Locale;
import static app.zipper.knot.StudioFlags.*;

/** One endpoint per live matching LINE call. No file I/O or shared audio history. */
final class VoiceEndpoint {
    final Object device;
    final int sampleRate;
    private final boolean tx;
    private final VoicePcm pcm, pending;
    private final VoiceStudio studio, draft;
    private byte[] scratch=new byte[4096];
    private final Object writes=new Object();
    private volatile boolean didDsp;
    private volatile long lastFrame, avgNanos;
    volatile boolean used, neuralActive;
    private MicNoiseFilter neural, staging;
    private volatile boolean cannotPrepare, preparing, requested;
    private long generation;
    private boolean closed;
    private static final int PROCESS = AUTO_EQ|MUD|LEVEL|SIBILANCE|PEAK|ROOM|AIR|WIND|BREATH;
    private static final java.util.concurrent.ExecutorService SETUP = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "Knot audio initialization");
        thread.setDaemon(true);
        return thread;
    });

    private VoiceEndpoint(Object device,int rate,int channels) {
        this.device=device; sampleRate=rate; tx=device instanceof AudioRecord;
        pcm=new VoicePcm(rate,channels); pending=new VoicePcm(rate,channels);
        studio=new VoiceStudio(rate,channels,tx); draft=tx?null:new VoiceStudio(rate,channels,false);
    }
    static VoiceEndpoint from(Object device) {
        int rate, channels, encoding;
        if (device instanceof AudioRecord) {
            AudioRecord r=(AudioRecord)device;
            rate=r.getSampleRate(); channels=r.getChannelCount(); encoding=r.getAudioFormat();
        } else {
            AudioTrack t=(AudioTrack)device;
            rate=t.getSampleRate(); channels=t.getChannelCount(); encoding=t.getAudioFormat();
        }
        return encoding==AudioFormat.ENCODING_PCM_16BIT && rate>=8000 && rate<=192000 && channels>=1 && channels<=8 ?
                new VoiceEndpoint(device,rate,channels) : null;
    }
    static boolean valid(byte[] data,int offset,int count) {
        return data!=null && count>0 && offset>=0 && count<=data.length-offset && count<=1024*1024;
    }
    boolean supportsNeural() {
        return !cannotPrepare && MicNoiseFilter.supports(sampleRate, pcm.channels);
    }
    synchronized void close() {
        closed=true; reset();
    }
    private void reset() {
        generation++;
        neural=staging=null;
        preparing=neuralActive=used=didDsp=false;
        lastFrame=avgNanos=0;
        studio.reset(); pcm.reset();
    }
    synchronized void configureNoise(boolean enable, boolean routeChanged, Runnable refresh) {
        if (closed) return;
        if (routeChanged || requested != enable) {
            reset();
            requested = enable;
            cannotPrepare=false;
        }
        if (!enable || neural != null || preparing || !supportsNeural()) return;
        preparing=true;
        long token=generation;
        SETUP.execute(() -> {
            synchronized (VoiceEndpoint.this) {
                if (generation!=token) return;
            }
            MicNoiseFilter ready=null, second=null;
            try {
                ready=new MicNoiseFilter(sampleRate);
                if (!tx) second=new MicNoiseFilter(sampleRate);
            } catch (RuntimeException | LinkageError failure) {
                ready=null; Knot.log("Knot: RNNoise setup unavailable",failure);
            }
            synchronized (VoiceEndpoint.this) {
                if (generation!=token) return;
                preparing=false;
                neural=ready; staging=second;
                cannotPrepare=ready==null;
            }
            refresh.run();
        });
    }
    // Only the time executing the audio effects, never AudioTrack.write blocking time.
    private void measure(long elapsed, boolean ai, boolean dsp) {
        avgNanos=avgNanos==0?elapsed:(avgNanos*7+elapsed)/8;
        didDsp=dsp; neuralActive=ai; used=true; lastFrame=System.nanoTime();
    }
    String describe() {
        long stamp=lastFrame;
        boolean live=used && System.nanoTime()-stamp<1_500_000_000L;
        String status=!requested?"オフ":!supportsNeural()?"非対応":preparing?"準備中":
            live && neuralActive?"動作中":"待機中";
        return (tx?"マイク入力":"受話出力")+"　"+sampleRate+" Hz / "+pcm.channels+" ch"
                +"\nAI　"+status+"　声質補正　"+(!live?"待機中":didDsp?"動作中":"オフ")
                +"\n処理時間（1回平均）　"+(live?String.format(Locale.JAPAN,"%.2f ms",avgNanos/1e6):"—");
    }
    synchronized void captured(byte[] data,int start,int count,CallProfile.Tuning t,boolean nativeNoise) {
        if (closed || !valid(data,start,count) || count%(pcm.channels*2)!=0) return;
        final long begin=System.nanoTime();
        int flags=t.txFlags;
        boolean useModel=t.noiseMode==CallProfile.NoiseMode.RNNOISE && neural!=null && (flags&LITE)==0;
        boolean gate=!nativeNoise && (t.noiseMode==CallProfile.NoiseMode.DEVICE ||
                (t.noiseMode==CallProfile.NoiseMode.RNNOISE && !supportsNeural()));
        boolean dsp=(flags&PROCESS)!=0;
        if (useModel) {
            if ((flags&~TXAI)==0) neural.process(data,start,count);
            else neural.process(data,start,count,flags,t.strength);
        }
        if (gate) pcm.process(data,start,data,start,count,1f,false,true);
        if (dsp || t.send!=1f) studio.process(data,start,count,flags,t.strength,t.send);
        measure(System.nanoTime()-begin,useModel && neural.processed,dsp||gate);
    }
    private void render(byte[] input,int offset,int count,CallProfile.Tuning t,boolean ai,boolean dsp) {
        // Advance only the speculative states. On a short write the accepted prefix
        // is replayed exactly once from the committed states, including the AI window.
        if (t.clear) {
            pending.copyState(pcm);
            pending.process(input,offset,scratch,0,count,dsp?1f:t.receive,true,false);
        } else System.arraycopy(input,offset,scratch,0,count);
        if (ai) {
            staging.copyState(neural);
            staging.process(scratch,0,count,t.rxFlags,t.strength);
        }
        if (dsp || (!t.clear && t.receive!=1f)) {
            draft.copyState(studio);
            draft.process(scratch,0,count,t.rxFlags,t.strength,t.receive);
        }
    }
    Object playback(Chain chain,CallProfile.Tuning t) throws Throwable {
        byte[] data=(byte[])chain.getArg(0);
        int start=(int)chain.getArg(1), count=(int)chain.getArg(2);
        if (!valid(data,start,count) || count%(pcm.channels*2)!=0) return chain.proceed();
        // Do not hold a lock needed by the main looper across blocking hardware writes.
        synchronized (writes) {
            final boolean ai, dsp, direct;
            final long token;
            long elapsed;
            synchronized (this) {
                token=generation;
                ai=(t.rxFlags&(RXAI|LITE))==RXAI && neural!=null;
                dsp=(t.rxFlags&PROCESS&(sampleRate<16000?~AIR:-1))!=0;
                direct=closed || (!ai && !dsp && !t.clear && t.receive==1f);
                final long begin=System.nanoTime();
                if (!direct) {
                    if (scratch.length<count) scratch=new byte[count];
                    render(data,start,count,t,ai,dsp);
                }
                elapsed=System.nanoTime()-begin;
            }
            try {
                Object result=direct?chain.proceed():chain.proceed(new Object[]{scratch,0,count});
                int written=(int)result;
                synchronized(this) {
                    if (generation!=token || closed || written<=0 || written>count) return result;
                    if (written%(pcm.channels*2)!=0) {
                        if (neural!=null) neural.reset();
                        pcm.reset(); studio.reset(); used=neuralActive=false;
                        return result;
                    }
                    if (!direct) {
                        long begin=System.nanoTime();
                        if (written<count) render(data,start,written,t,ai,dsp);
                        if (ai) {MicNoiseFilter swap=neural; neural=staging; staging=swap;}
                        if (t.clear) pcm.copyState(pending);
                        if (dsp || (!t.clear && t.receive!=1f)) studio.copyState(draft);
                        elapsed+=System.nanoTime()-begin;
                    }
                    measure(elapsed,ai && neural.processed,dsp||t.clear);
                }
                return result;
            } finally { if (!direct) Arrays.fill(scratch,0,count,(byte)0); }
        }
    }
}

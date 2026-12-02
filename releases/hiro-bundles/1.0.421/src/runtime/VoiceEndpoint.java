package app.zipper.knot;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTrack;
import io.github.libxposed.api.XposedInterface.Chain;
import java.util.Arrays;

final class VoiceEndpoint {
    final Object device;
    final VoicePcm pcm, pending;
    private byte[] scratch=new byte[0];
    volatile boolean used;

    private VoiceEndpoint(Object device,int rate,int channels) {
        this.device=device; pcm=new VoicePcm(rate,channels); pending=new VoicePcm(rate,channels);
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
        return encoding==AudioFormat.ENCODING_PCM_16BIT && rate>=8000 && channels>=1 && channels<=8 ?
                new VoiceEndpoint(device,rate,channels) : null;
    }
    static boolean valid(byte[] data,int offset,int count) {
        return data!=null && count>0 && offset>=0 && count<=data.length-offset && count<=1024*1024;
    }

    synchronized void captured(byte[] data,int start,int count,CallProfile.Tuning t,boolean nativeNoise) {
        if (!valid(data,start,count)) return;
        used=true;
        if (t.send!=1f || (t.suppress && !nativeNoise)) pcm.process(data,start,data,start,count,t.send,false,t.suppress && !nativeNoise);
    }
    synchronized Object playback(Chain chain,CallProfile.Tuning t) throws Throwable {
        byte[] data=(byte[])chain.getArg(0);
        int start=(int)chain.getArg(1), count=(int)chain.getArg(2);
        if (!valid(data,start,count)) return chain.proceed();
        if (t.receive==1f && !t.clear) {
            Object result=chain.proceed();
            if ((int)result>0) used=true;
            return result;
        }
        if (scratch.length<count) scratch=new byte[count];
        pending.copyState(pcm);
        pending.process(data,start,scratch,0,count,t.receive,t.clear,false);
        try {
            Object result=chain.proceed(new Object[]{scratch,0,count});
            int written=(int)result;
            if (written>0) {
                used=true;
                if (written==count) pcm.copyState(pending);
                else if (written<count) pcm.process(data,start,scratch,0,written,t.receive,t.clear,false);
            }
            return result;
        } finally { Arrays.fill(scratch,0,count,(byte)0); }
    }
}

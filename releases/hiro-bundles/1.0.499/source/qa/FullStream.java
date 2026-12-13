package app.zipper.knot;
import java.nio.file.*;
import static app.zipper.knot.StudioFlags.*;
/** Replays the High preset, without Android's vendor processing, one 10 ms block at a time. */
public final class FullStream {
    public static void main(String[] args) throws Exception {
        for (String path:args) {
            int rate=path.contains("16000.pcm") ? 16000:48000;
            for(boolean tx:new boolean[]{false,true}) {
                int mask=PEAK|EDGES|NATURAL|ENV|AUTO_EQ|MUD|LEVEL|SIBILANCE|(tx?TXAI|WIND:RXAI);
                byte[] data=Files.readAllBytes(Paths.get(path));
                MicNoiseFilter f=new MicNoiseFilter(rate);
                VoiceStudio ds=new VoiceStudio(rate,1,tx);
                int step=rate/50;
                for(int pos=0;pos<data.length;pos+=step) {
                    int n=Math.min(step,data.length-pos);
                    f.process(data,pos,n,mask,2);
                    ds.process(data,pos,n,mask,2,1f);
                }
                Files.write(Paths.get(path+(tx?".tx":".rx")),data);
            }
        }
    }
}

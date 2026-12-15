package app.zipper.knot;
import java.nio.file.*;
import static app.zipper.knot.StudioFlags.*;

public class Previous {
    public static void main(String[] args) throws Exception {
        int last = Integer.parseInt(args[1]);
        for (int k=2; k<args.length; k++) {
            Path source = Path.of(args[k]);
            String name=source.getFileName().toString();
            int rate=Integer.parseInt(name.split("_")[0]);
            boolean probe=name.contains("_probe_");
            byte[] input=Files.readAllBytes(source);
            for(boolean tx:new boolean[]{false,true}) for(int strength=1;strength<=last;strength++){
                int flags=PEAK|EDGES|NATURAL|ENV|AUTO_EQ|MUD|LEVEL|SIBILANCE|ROOM|
                        (tx?TXAI|WIND|BREATH:RXAI | (strength==4?AIR:0));
                float gain=name.contains("stress") ? VoicePcm.gain(tx?6:3) : 1f;
                byte[] data=input.clone();
                MicNoiseFilter f=probe?null:new MicNoiseFilter(rate);
                VoiceStudio ds=new VoiceStudio(rate,1,tx);
                int step=rate/50;
                for(int pos=0;pos<data.length;pos+=step){
                    int n=Math.min(step,data.length-pos);
                    if (!probe) f.process(data,pos,n,flags,strength);
                    ds.process(data,pos,n,flags,strength,gain);
                }
                Files.write(Path.of(args[0],name+(tx?".tx":".rx")+strength),data);
            }
        }
    }
}

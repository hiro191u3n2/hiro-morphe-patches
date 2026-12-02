package app.zipper.knot;

import java.nio.file.Files;
import java.nio.file.Path;

public class Candidate {
    public static void main(String[] args) throws Exception {
        int rate=Integer.parseInt(args[0]);
        byte[] signal=Files.readAllBytes(Path.of(args[1]));
        int[] chunks={798,2,1302,256,1920};
        MicNoiseFilter denoiser=new MicNoiseFilter(rate);
        long begin=System.nanoTime(), worst=0;
        int pos=0;
        for(int i=0;pos<signal.length;i++) {
            int size=Math.min(chunks[i%chunks.length],signal.length-pos);
            long before=System.nanoTime();
            denoiser.process(signal,pos,size);
            worst=Math.max(worst,System.nanoTime()-before);
            pos+=size;
        }
        System.out.printf("rate=%d duration=%.2fs CPU-wall=%.3fs worst-callback-ms=%.2f%n",rate,signal.length/(2.*rate),(System.nanoTime()-begin)*1e-9,worst*1e-6);
        Files.write(Path.of(args[2]), signal);
    }
}

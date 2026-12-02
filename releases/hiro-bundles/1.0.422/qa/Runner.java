package app.zipper.knot;

import java.nio.*;
import java.nio.file.*;

public class Runner {
  public static void main(String[] args) throws Exception {
    float[] frame = new float[480];
    ByteBuffer in =
        ByteBuffer.wrap(Files.readAllBytes(Path.of(args[0]))).order(ByteOrder.LITTLE_ENDIAN);
    ByteBuffer out = ByteBuffer.allocate(in.capacity()).order(ByteOrder.LITTLE_ENDIAN);
    RnNoise filter = new RnNoise();
    long elapsed = 0;
    int count = 0;
    while (in.remaining() >= 1920) {
      for (int i = 0; i < 480; i++) frame[i] = in.getFloat();
      long t = System.nanoTime();
      filter.process(frame);
      elapsed += System.nanoTime() - t;
      count++;
      for (float v : frame) out.putFloat(v);
    }
    Files.write(Path.of(args[1]), java.util.Arrays.copyOf(out.array(), out.position()));
    System.out.println(
        count
            + " frames, average "
            + elapsed / (double) count / 1e6
            + " ms/frame on this host JVM");
  }
}

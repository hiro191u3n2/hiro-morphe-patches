package app.zipper.knot;

import java.util.Arrays;
import java.util.Random;
import java.nio.file.Files;
import java.nio.file.Paths;

/** Run as a plain Java program, without an Android device. */
public final class NeuralStream {
    static final int AUTO = StudioFlags.ENV | StudioFlags.NATURAL | StudioFlags.EDGES;
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static void feed(MicNoiseFilter f, byte[] x, int offset, int count, int strength) {
        f.process(x, offset, count, AUTO, strength);
    }
    static void test(int rate) {
        byte[] all = new byte[rate / 2], silence = new byte[rate / 2];
        Random random = new Random(481021 + rate);
        random.nextBytes(all);
        byte[] raw = all.clone(), chunked = all.clone(), strength1 = all.clone(), strength3 = all.clone();
        MicNoiseFilter normal = new MicNoiseFilter(rate), current = new MicNoiseFilter(rate),
                       pending = new MicNoiseFilter(rate);
        feed(normal, all, 0, all.length, 2);
        feed(current, strength1, 0, all.length, 1);
        feed(pending, strength3, 0, all.length, 3);
        check(!Arrays.equals(strength1, all) && !Arrays.equals(strength3, all));
        current.reset();
        // Advance pending well beyond a short write, retry zero-byte writes and
        // commit only the consumed prefix, including resampler and pitch state.
        for (int pos = 0; pos < all.length;) {
            int request = Math.min(2 + 2 * random.nextInt(1321), all.length - pos);
            int actual = random.nextBoolean() ? request : 2 * random.nextInt(1 + request / 2);
            byte[] slice = new byte[request + 8];
            Arrays.fill(slice, (byte)17);
            System.arraycopy(raw, pos, slice, 4, request);
            pending.copyState(current);
            feed(pending, slice, 4, request, 2);
            check(slice[3] == 17 && slice[4 + request] == 17);
            System.arraycopy(slice, 4, chunked, pos, actual);
            if (actual == request) current.copyState(pending);
            else if (actual > 0) feed(current, raw, pos, actual, 2);
            pos += actual;
        }
        check(Arrays.equals(all, chunked));
        current.reset();
        check(!current.processed);
        feed(current, silence, 0, silence.length, 2);
        check(Arrays.equals(silence, new byte[silence.length]));
        current.reset();
        random = new Random(481021 + rate);
        random.nextBytes(raw);
        feed(current, raw, 0, all.length, 2);
        check(Arrays.equals(raw, all));
        System.out.println("PASS " + rate + " Hz partial, guard, reset, silence, strengths");
    }
    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            for (int rate : new int[]{8000,16000,24000,32000,44100,48000,96000}) test(rate);
        } else {
            for (int j = 0; j < args.length; j += 2) {
                byte[] x = Files.readAllBytes(Paths.get(args[j]));
                MicNoiseFilter f = new MicNoiseFilter(Integer.parseInt(args[j+1]));
                for (int strength : new int[]{0,2}) {
                    f.reset();
                    byte[] y = x.clone();
                    if (strength == 0) f.process(y, 0, y.length);
                    else feed(f, y, 0, y.length, strength);
                    Files.write(Paths.get(args[j] + "." + strength), y);
                }
            }
        }
    }
}

package app.zipper.knot;

/** Streams call-sized reads through RNNoise's 10 ms, 48 kHz mono frames. */
final class MicNoiseFilter {
    private final RnNoise network = new RnNoise();
    private final float[] input, output;
    private final float[] modelFrame = new float[480];
    private final RateConverter toModel, fromModel;
    private int position;
    boolean processed;

    static boolean supports(int rate, int channels) {
        return channels == 1 && rate >= 8000 && rate <= 96000 && rate % 100 == 0;
    }

    MicNoiseFilter(int rate) {
        if (!supports(rate, 1)) throw new IllegalArgumentException("Unsupported recording rate");
        int count = rate / 100;
        input = new float[count];
        output = new float[count];
        toModel = count == 480 ? null : new RateConverter(count, 480);
        fromModel = count == 480 ? null : new RateConverter(480, count);
    }

    void process(byte[] pcm, int offset, int length) {
        for (int i = offset, end = offset + length; i + 1 < end; i += 2) {
            input[position] = (pcm[i] & 255) | (pcm[i + 1] << 8);
            int value = Math.max(-32768, Math.min(32767, Math.round(output[position])));
            pcm[i] = (byte) value;
            pcm[i + 1] = (byte) (value >> 8);
            if (++position == input.length) {
                if (toModel == null) {
                    System.arraycopy(input, 0, modelFrame, 0, 480);
                } else {
                    toModel.convert(input, modelFrame);
                }
                network.process(modelFrame);
                if (fromModel == null) {
                    System.arraycopy(modelFrame, 0, output, 0, 480);
                } else {
                    fromModel.convert(modelFrame, output);
                }
                position = 0;
                processed = true;
            }
        }
    }

    /** Windowed-sinc FIR with continuous history between frames and unity DC gain. */
    static final class RateConverter {
        private final int[] endAt, phaseAt;
        private final float[][] weights;
        private final float[] history;
        private final int taps;

        RateConverter(int from, int to) {
            double ratio = (double) from / to;
            int half = (int) Math.ceil(12 * Math.max(1, ratio));
            taps = 2 * half + 1;
            int gcd = gcd(from, to);
            int phases = to / gcd;
            weights = new float[phases][taps];
            double cutoff = 0.47 * Math.min(1, 1 / ratio);
            for (int p = 0; p < phases; p++) {
                double fraction = (double) p / phases;
                double sum = 0;
                for (int j = 0; j < taps; j++) {
                    double distance = j - half - fraction;
                    double x = Math.PI * 2 * cutoff * distance;
                    double w = 0.42 + 0.5*Math.cos(Math.PI*distance/(half+1))
                            + 0.08*Math.cos(2*Math.PI*distance/(half+1));
                    double coefficient = 2 * cutoff * (x == 0 ? 1 : Math.sin(x) / x) * w;
                    weights[p][j] = (float) coefficient;
                    sum += coefficient;
                }
                for (int j = 0; j < taps; j++) weights[p][j] /= sum;
            }
            endAt = new int[to]; phaseAt = new int[to];
            for (int i = 0; i < to; i++) {
                int numerator = i * from;
                endAt[i] = numerator / to;
                phaseAt[i] = (numerator % to) / gcd;
            }
            // Scratch = previous samples followed by the new input frame.
            history = new float[taps - 1 + from];
        }
        void convert(float[] src, float[] dst) {
            System.arraycopy(src, 0, history, taps - 1, src.length);
            for (int i = 0; i < dst.length; i++) {
                float value = 0;
                float[] row = weights[phaseAt[i]];
                int first = endAt[i];
                for (int j = 0; j < taps; j++) value += history[first + j] * row[j];
                dst[i] = value;
            }
            System.arraycopy(history, src.length, history, 0, taps - 1);
        }
        private static int gcd(int a, int b) {
            while (b != 0) { int remainder = a % b; a = b; b = remainder; }
            return a;
        }
    }
}

package app.zipper.knot;

/** Per-endpoint PCM16 processor. LINE's JNI voice output is interleaved, little endian. */
final class VoicePcm {
    final int channels;
    private final float lowCoefficient, highCoefficient, attack, release;
    private final float[] low, high, envelope;
    private int channel;

    VoicePcm(int rate, int channels) {
        this.channels = channels;
        low = new float[channels]; high = new float[channels]; envelope = new float[channels];
        lowCoefficient = coefficient(850, rate);
        highCoefficient = coefficient(3400, rate);
        attack = coefficient(110, rate); release = coefficient(2, rate);
    }

    private static float coefficient(double hz, int rate) {
        return (float) (1 - Math.exp(-2 * Math.PI * hz / rate));
    }

    static int bound(int db) { return Math.max(-12, Math.min(6, db)); }
    static float gain(int db) { return (float)Math.pow(10, bound(db) / 20.0); }

    // A continuous soft knee preserves quieter samples and prevents signed integer overflow.
    static int limited(float value) {
        float level = Math.abs(value);
        if (level <= 26000) return Math.round(value);
        float excess = level - 26000;
        return Math.round(Math.copySign(26000 + 6767 * excess / (6767 + excess), value));
    }

    void reset() {
        channel=0;
        java.util.Arrays.fill(low,0); java.util.Arrays.fill(high,0); java.util.Arrays.fill(envelope,0);
    }
    void copyState(VoicePcm source) {
        channel = source.channel;
        System.arraycopy(source.low, 0, low, 0, channels);
        System.arraycopy(source.high, 0, high, 0, channels);
        System.arraycopy(source.envelope, 0, envelope, 0, channels);
    }

    float filter(float sample, boolean clarity, boolean reduceNoise) {
        float value = sample;
        if (clarity) {
            low[channel] += lowCoefficient * (value - low[channel]);
            high[channel] += highCoefficient * (value - high[channel]);
            // A modest presence lift, with less low-frequency masking.
            value += 0.45f * (high[channel] - low[channel]) - 0.12f * low[channel];
        }
        if (reduceNoise) {
            float magnitude = Math.abs(value);
            envelope[channel] += (magnitude > envelope[channel] ? attack : release) * (magnitude - envelope[channel]);
            value *= 0.35f + 0.65f * Math.min(1f, envelope[channel] / 260f);
        }
        if (++channel == channels) channel = 0;
        return value;
    }

    static void store(byte[] dst, int i, float value, boolean soft) {
        int v = soft ? limited(value) : Math.max(-32768, Math.min(32767, Math.round(value)));
        dst[i] = (byte)v;
        dst[i+1] = (byte)(v >> 8);
    }

    void process(byte[] input, int start, byte[] output, int dest, int length,
                 float gain, boolean clarity, boolean reduceNoise) {
        for (int i = 0; i + 1 < length; i += 2) {
            int sample = (input[start+i] & 255) | (input[start+i+1] << 8);
            float value = filter(sample,clarity,reduceNoise);
            float scaled = value * gain;
            int result = gain > 1f || clarity ? limited(scaled) : Math.round(scaled);
            output[dest+i] = (byte)result;
            output[dest+i+1] = (byte)(result >> 8);

        }
        if ((length & 1) != 0) output[dest+length-1] = input[start+length-1];
    }
}

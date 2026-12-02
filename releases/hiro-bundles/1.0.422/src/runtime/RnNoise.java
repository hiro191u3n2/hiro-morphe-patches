// Java adaptation of Xiph RNNoise v0.1 denoise.c, tag cdf196b1e9de2f8ff1003328ebf9a4316477429d.
// Copyright (c) 2017 Mozilla and Jean-Marc Valin. See LICENSE.rnnoise.
package app.zipper.knot;

import java.util.Arrays;

/**
 * One mono 48 kHz stream. Frames contain 480 floating point samples in PCM16 amplitude units.
 * Analysis/synthesis uses a 960-sample window with 480 samples of algorithmic delay.
 */
final class RnNoise {
  static final int FRAME = 480;
  private static final int BANDS = 22, FFT = 2 * FRAME, BINS = FRAME + 1;
  private static final int[] EDGES = {
    0, 1, 2, 3, 4, 5, 6, 7, 8, 10, 12, 14, 16, 20, 24, 28, 34, 40, 48, 60, 78, 100
  };
  private static final float[] WINDOW = new float[FRAME], COSINE = new float[BANDS * BANDS];

  static {
    for (int i = 0; i < FRAME; i++) {
      double v = Math.sin(0.5 * Math.PI * (i + 0.5) / FRAME);
      WINDOW[i] = (float) Math.sin(0.5 * Math.PI * v * v);
    }
    for (int i = 0; i < BANDS; i++)
      for (int k = 0; k < BANDS; k++)
        COSINE[i * BANDS + k] =
            (float) (Math.cos((i + 0.5) * k * Math.PI / BANDS) * (k == 0 ? Math.sqrt(0.5) : 1));
  }

  private final RnTransform fft = new RnTransform();
  private final RnPitch pitch = new RnPitch();
  private final RnNetwork net = new RnNetwork();
  private final float[] past = new float[1728],
      overlap = new float[FRAME],
      x = new float[FFT],
      tempI = new float[FFT];
  private final float[] re = new float[BINS],
      im = new float[BINS],
      pitchR = new float[BINS],
      pitchI = new float[BINS];
  private final float[] energy = new float[BANDS],
      pitchEnergy = new float[BANDS],
      correlation = new float[BANDS];
  private final float[] band = new float[BANDS],
      work = new float[BANDS],
      gain = new float[BANDS],
      curve = new float[BINS];
  private final float[] features = new float[42];
  private final float[][] cepstrum = new float[8][BANDS];
  private float hp0, hp1;
  private int index;

  RnNoise() {
    RnWeights
        .prepare(); // Decode shared model weights when creating a session, before processing its
                    // first frame.
  }

  private void transform(int start, float[] outR, float[] outI) {
    for (int i = 0; i < FRAME; i++) {
      x[i] = past[start + i] * WINDOW[i];
      x[FFT - i - 1] = past[start + FFT - i - 1] * WINDOW[i];
    }
    fft.forward(x, outR, outI);
  }

  private static void bands(float[] result, float[] ar, float[] ai, float[] br, float[] bi) {
    Arrays.fill(result, 0);
    for (int i = 0; i < BANDS - 1; i++) {
      int begin = 4 * EDGES[i], width = 4 * (EDGES[i + 1] - EDGES[i]);
      for (int j = 0; j < width; j++) {
        float f = (float) j / width;
        int k = begin + j;
        float value = ar[k] * br[k] + ai[k] * bi[k];
        result[i] += (1 - f) * value;
        result[i + 1] += f * value;
      }
    }
    result[0] *= 2;
    result[BANDS - 1] *= 2;
  }

  private static void interpolate(float[] src, float[] dest) {
    // Bins at 20 kHz and above have zero gain in the official inference path.
    for (int i = 0; i < BANDS - 1; i++) {
      int begin = 4 * EDGES[i], width = 4 * (EDGES[i + 1] - EDGES[i]);
      for (int j = 0; j < width; j++) {
        float f = (float) j / width;
        dest[begin + j] = (1 - f) * src[i] + f * src[i + 1];
      }
    }
  }

  private static void dct(float[] input, float[] output, int count) {
    for (int i = 0; i < count; i++) {
      float sum = 0;
      for (int j = 0; j < BANDS; j++) sum += input[j] * COSINE[j * BANDS + i];
      output[i] = (float) (sum * Math.sqrt(2.0 / BANDS));
    }
  }

  private boolean features(int period) {
    bands(energy, re, im, re, im);
    bands(pitchEnergy, pitchR, pitchI, pitchR, pitchI);
    bands(correlation, re, im, pitchR, pitchI);
    float total = 0, maximum = -2, follow = -2;
    for (int i = 0; i < BANDS; i++) {
      correlation[i] = (float) (correlation[i] / Math.sqrt(0.001 + energy[i] * pitchEnergy[i]));
      float log = (float) Math.log10(0.01 + energy[i]);
      band[i] = Math.max(maximum - 7, Math.max(follow - 1.5f, log));
      maximum = Math.max(maximum, band[i]);
      follow = Math.max(follow - 1.5f, band[i]);
      total += energy[i];
    }
    if (total < 0.04f) return false;
    dct(correlation, work, 6);
    System.arraycopy(work, 0, features, 34, 6);
    features[34] -= 1.3f;
    features[35] -= 0.9f;
    features[40] = 0.01f * (period - 300);
    dct(band, features, BANDS);
    features[0] -= 12;
    features[1] -= 4;
    float[] current = cepstrum[index],
        last = cepstrum[(index + 7) & 7],
        earlier = cepstrum[(index + 6) & 7];
    System.arraycopy(features, 0, current, 0, BANDS);
    index = (index + 1) & 7;
    for (int j = 0; j < 6; j++) {
      features[j] = current[j] + last[j] + earlier[j];
      features[22 + j] = current[j] - earlier[j];
      features[28 + j] = current[j] - 2 * last[j] + earlier[j];
    }
    float variability = 0;
    for (int i = 0; i < 8; i++) {
      float min = 1e15f;
      for (int j = 0; j < 8; j++)
        if (j != i) {
          float distance = 0;
          for (int k = 0; k < BANDS; k++) {
            float v = cepstrum[i][k] - cepstrum[j][k];
            distance += v * v;
          }
          min = Math.min(min, distance);
        }
      variability += min;
    }
    features[41] = variability / 8 - 2.1f;
    return true;
  }

  private void applyGains() {
    net.gains(features, gain);
    for (int i = 0; i < BANDS; i++) {
      float c = correlation[i], g = gain[i], r = 1;
      if (c <= g) {
        float c2 = c * c, g2 = g * g;
        r = (float) Math.sqrt(Math.max(0, Math.min(1, c2 * (1 - g2) / (0.001 + g2 * (1 - c2)))));
      }
      band[i] = (float) (r * Math.sqrt(energy[i] / (1e-8 + pitchEnergy[i])));
    }
    interpolate(band, curve);
    for (int i = 0; i < BINS; i++) {
      re[i] += curve[i] * pitchR[i];
      im[i] += curve[i] * pitchI[i];
    }
    bands(work, re, im, re, im);
    for (int i = 0; i < BANDS; i++) band[i] = (float) Math.sqrt(energy[i] / (1e-8 + work[i]));
    interpolate(band, curve);
    for (int i = 0; i < BINS; i++) {
      re[i] *= curve[i];
      im[i] *= curve[i];
    }
    interpolate(gain, curve);
    for (int i = 0; i < BINS; i++) {
      re[i] *= curve[i];
      im[i] *= curve[i];
    }
  }

  void process(float[] frame) {
    if (frame.length != FRAME) throw new IllegalArgumentException("RNNoise requires 480 samples");
    System.arraycopy(past, FRAME, past, 0, past.length - FRAME);
    for (int i = 0; i < FRAME; i++) {
      float sample = frame[i], filtered = sample + hp0;
      hp0 = (float) (hp1 + (-2.0 * sample - ((double) -1.99599f) * filtered));
      hp1 = (float) (sample - ((double) 0.99600f) * filtered);
      past[past.length - FRAME + i] = filtered;
    }
    transform(past.length - FFT, re, im);
    int period = pitch.period(past);
    transform(past.length - FFT - period, pitchR, pitchI);
    if (features(period)) applyGains();
    fft.inverse(re, im, x, tempI);
    for (int i = 0; i < FRAME; i++) {
      frame[i] = x[i] * WINDOW[i] + overlap[i];
      overlap[i] = x[FRAME + i] * WINDOW[FRAME - 1 - i];
    }
  }
}

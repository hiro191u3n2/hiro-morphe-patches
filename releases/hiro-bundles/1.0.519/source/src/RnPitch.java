// Floating-point CELT pitch estimator used by Xiph RNNoise v0.1, ported from pitch.c and
// celt_lpc.c.
// Copyright Jean-Marc Valin and Xiph.Org Foundation. See LICENSE.rnnoise.
package app.zipper.knot;

import java.util.Arrays;

final class RnPitch {
  private static final int[] SECOND = {0, 0, 3, 2, 3, 2, 5, 2, 3, 2, 3, 2, 5, 2, 3, 2};
  private final float[] half = new float[864],
      coarse = new float[387],
      corr = new float[294],
      energy = new float[385];
  private final float[] ac = new float[5], lpc = new float[4], fir = new float[5];
  private int first, second, lastPeriod;
  private float lastGain;

  void copyState(RnPitch source) {
    lastPeriod = source.lastPeriod;
    lastGain = source.lastGain;
  }

  void reset() { lastPeriod = 0; lastGain = 0; }

  private static float dot(float[] a, int x, int y, int n) {
    float sum = 0;
    for (int i = 0; i < n; i++) sum += a[x + i] * a[y + i];
    return sum;
  }

  private void downsample(float[] x) {
    half[0] = 0.5f * (0.5f * x[1] + x[0]);
    for (int i = 1; i < 864; i++)
      half[i] = 0.5f * (0.5f * (x[2 * i - 1] + x[2 * i + 1]) + x[2 * i]);
    for (int k = 0; k < 5; k++) {
      float head = dot(half, 0, k, 860), tail = 0;
      for (int i = k + 860; i < 864; i++) tail += half[i] * half[i - k];
      ac[k] = head + tail;
    }
    ac[0] *= 1.0001f;
    for (int i = 1; i <= 4; i++) ac[i] -= ac[i] * (0.008f * i) * (0.008f * i);
    Arrays.fill(lpc, 0);
    float error = ac[0];
    if (error != 0)
      for (int i = 0; i < 4; i++) {
        float sum = 0;
        for (int j = 0; j < i; j++) sum += lpc[j] * ac[i - j];
        float r = -(sum + ac[i + 1]) / error;
        lpc[i] = r;
        for (int j = 0; j < (i + 1) / 2; j++) {
          float a = lpc[j], b = lpc[i - 1 - j];
          lpc[j] = a + r * b;
          lpc[i - 1 - j] = b + r * a;
        }
        error -= r * r * error;
        if (error < 0.001f * ac[0]) break;
      }
    float factor = 1;
    for (int i = 0; i < 4; i++) {
      factor *= 0.9f;
      lpc[i] *= factor;
    }
    fir[0] = lpc[0] + 0.8f;
    for (int i = 1; i < 4; i++) fir[i] = lpc[i] + 0.8f * lpc[i - 1];
    fir[4] = 0.8f * lpc[3];
    // Backwards order keeps the five preceding original samples available in place.
    for (int i = half.length - 1; i >= 0; i--) {
      float sum = half[i];
      for (int j = 0; j < Math.min(i, 5); j++) sum += fir[j] * half[i - j - 1];
      half[i] = sum;
    }
  }

  private void best(float[] y, int len, int count) {
    first = 0;
    second = 1;
    float num0 = -1, num1 = -1, den0 = 0, den1 = 0, yy = 1;
    for (int i = 0; i < len; i++) yy += y[i] * y[i];
    for (int i = 0; i < count; i++) {
      if (corr[i] > 0) {
        float v = corr[i] * 1e-12f, num = v * v;
        if (num * den1 > num1 * yy) {
          if (num * den0 > num0 * yy) {
            num1 = num0;
            den1 = den0;
            second = first;
            num0 = num;
            den0 = yy;
            first = i;
          } else {
            num1 = num;
            den1 = yy;
            second = i;
          }
        }
      }
      yy = Math.max(1, yy + (y[i + len] * y[i + len] - y[i] * y[i]));
    }
  }

  private static int refine(float a, float b, float c) {
    if (c - a > 0.7f * (b - a)) return 1;
    if (a - c > 0.7f * (b - c)) return -1;
    return 0;
  }

  private int search() {
    for (int i = 0; i < coarse.length; i++) coarse[i] = half[2 * i];
    for (int i = 0; i < 147; i++) {
      float sum = 0;
      for (int j = 0; j < 240; j++) sum += half[384 + 2 * j] * coarse[i + j];
      corr[i] = sum;
    }
    best(coarse, 240, 147);
    int p = 2 * first, q = 2 * second;
    for (int i = 0; i < 294; i++)
      corr[i] =
          Math.abs(i - p) <= 2 || Math.abs(i - q) <= 2 ? Math.max(-1, dot(half, 384, i, 480)) : 0;
    best(half, 480, 294);
    int offset =
        first > 0 && first < 293 ? refine(corr[first - 1], corr[first], corr[first + 1]) : 0;
    return 768 - (2 * first - offset);
  }

  private static float correlation(float xy, float xx, float yy) {
    return (float) (xy / Math.sqrt(1f + xx * yy));
  }

  int period(float[] signal) {
    downsample(signal);
    int initial = Math.min(383, search() / 2), t = initial;
    float xx = dot(half, 384, 384, 480), xy = dot(half, 384, 384 - t, 480), yy = xx;
    energy[0] = xx;
    for (int i = 1; i <= 384; i++) {
      float a = half[384 - i], b = half[864 - i];
      yy = yy + a * a - b * b;
      energy[i] = Math.max(0, yy);
    }
    float bestXy = xy, bestYy = energy[t];
    float gain = correlation(xy, xx, bestYy), initialGain = gain;
    for (int k = 2; k <= 15; k++) {
      int t1 = (2 * initial + k) / (2 * k);
      if (t1 < 30) break;
      int t2 =
          k == 2
              ? (t1 + initial > 384 ? initial : initial + t1)
              : (2 * SECOND[k] * initial + k) / (2 * k);
      xy = 0.5f * (dot(half, 384, 384 - t1, 480) + dot(half, 384, 384 - t2, 480));
      yy = 0.5f * (energy[t1] + energy[t2]);
      float proposed = correlation(xy, xx, yy);
      int delta = Math.abs(t1 - lastPeriod / 2);
      float continuity =
          delta <= 1 ? lastGain : delta <= 2 && 5 * k * k < initial ? 0.5f * lastGain : 0;
      float threshold =
          t1 < 90
              ? Math.max(0.4f, 0.85f * initialGain - continuity)
              : Math.max(0.3f, 0.7f * initialGain - continuity);
      if (proposed > threshold) {
        bestXy = xy;
        bestYy = yy;
        t = t1;
        gain = proposed;
      }
    }
    bestXy = Math.max(0, bestXy);
    lastGain = Math.min(gain, bestYy <= bestXy ? 1 : bestXy / (bestYy + 1));
    int offset =
        refine(
            dot(half, 384, 385 - t, 480),
            dot(half, 384, 384 - t, 480),
            dot(half, 384, 383 - t, 480));
    lastPeriod = Math.max(60, 2 * t + offset);
    return lastPeriod;
  }
}

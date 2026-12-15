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
  private float dryMix, ambient, lastRms, heldSpeech, lastSpeech, lastBurst;

  void copyState(RnNoise source) {
    System.arraycopy(source.past, 0, past, 0, past.length);
    System.arraycopy(source.overlap, 0, overlap, 0, FRAME);
    for (int i = 0; i < cepstrum.length; i++)
      System.arraycopy(source.cepstrum[i], 0, cepstrum[i], 0, BANDS);
    hp0 = source.hp0; hp1 = source.hp1; index = source.index;
    dryMix = source.dryMix; ambient = source.ambient; lastRms = source.lastRms;
    heldSpeech = source.heldSpeech; lastSpeech = source.lastSpeech; lastBurst = source.lastBurst;
    pitch.copyState(source.pitch);
    net.copyState(source.net);
  }

  void reset() {
    Arrays.fill(past, 0);
    Arrays.fill(overlap, 0);
    for (float[] row : cepstrum) Arrays.fill(row, 0);
    hp0 = hp1 = dryMix = ambient = lastRms = heldSpeech = lastSpeech = lastBurst = 0;
    index = 0;
    pitch.reset();
    net.reset();
  }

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

  private void applyGains(boolean focus) {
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
    // A smooth, frequency-selective second pass on RNNoise's mask. Preserve
    // confident speech bins, and leave headroom for unvoiced consonants.
    if (focus) {
      for (int i = 0; i < BANDS; i++) {
        float doubtful = unit((.82f-gain[i]) * 1.48f);
        float voiced = unit((correlation[i]-.18f)*1.8f);
        float depth = i < 15 ? .50f : .34f;
        gain[i] *= 1f-depth*doubtful*doubtful*(1f-.75f*voiced);
      }
    }
    interpolate(gain, curve);
    for (int i = 0; i < BINS; i++) {
      re[i] *= curve[i];
      im[i] *= curve[i];
    }
  }

  void process(float[] frame) {
    process(frame, 0, 0);
  }

  void process(float[] frame, int flags, int strength) {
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
    if (features(period)) applyGains(strength==4);
    fft.inverse(re, im, x, tempI);
    for (int i = 0; i < FRAME; i++) {
      frame[i] = x[i] * WINDOW[i] + overlap[i];
      overlap[i] = x[FRAME + i] * WINDOW[FRAME - 1 - i];
    }
    if (strength > 0) blend(frame, flags, strength);
  }

  private static float unit(float value) { return Math.max(0, Math.min(1, value)); }

  /** Blend only the time-aligned dry signal. The previous high-passed frame
   * shares both converter delays and the analysis delay of the wet signal.
   * No extra look-ahead, second network or user audio outside this stream. */
  private void blend(float[] frame, int flags, int strength) {
    int start = past.length - FFT;
    float raw = 0, wet = 0, high = 0, next = 0;
    for (int i = 0; i < FRAME; i++) {
      float d = past[start + i];
      raw += d * d;
      float delta = d - past[start + i - 1];
      high += delta * delta;
      next += past[start + i + FRAME] * past[start + i + FRAME];
      wet += frame[i] * frame[i];
    }
    float rms = (float) Math.sqrt(raw / FRAME);
    // The fraction retained by the recurrent mask is a soft hint, not a
    // binary VAD. Never hard-mute a low-confidence syllable.
    float speech = unit(((float) Math.sqrt(wet / (raw + FRAME)) - .15f) / .68f)
                   * unit(rms / 80f);
    float residue = (float) Math.sqrt(Math.max(0, raw - wet) / FRAME);
    if (speech < .4f) {
      // Track background during gaps, with a bounded rise for isolated clicks.
      float target = Math.min(residue, 2 * ambient + 160);
      ambient += (target - ambient) * (target > ambient ? .14f : .04f);
    }
    boolean auto = (flags & StudioFlags.ENV) != 0;
    float quiet = auto ? 1f / (1f + ambient / 135f) : .45f;
    boolean focus = strength == 4;
    float amount = strength == 1 ? .44f : strength == 2 ? .25f : focus ? .035f : .11f;
    float target = amount * speech;
    if ((flags & StudioFlags.NATURAL) != 0)
      target += (focus ? .11f : .22f) * speech * quiet;
    if (auto) target *= .55f + .85f * quiet;
    if ((flags & StudioFlags.EDGES) != 0) {
      // Add a short, decaying floor during possible unvoiced consonants.
      float onset = unit((rms - 1.45f * lastRms) / (rms + 80f)) *
                    unit(speech * 2 + .15f);
      float edge = Math.max(onset, Math.max(heldSpeech - speech, speech - lastSpeech));
      target += .30f * edge * (.25f + .75f * quiet) * unit(rms / (ambient + 60));
    }
    // Avoid reintroducing percussive noise when the neural mask rejects
    // a burst. A single loud click is a poor reason to increase dry mix.
    float harmonic = 0, weight = 0;
    for (int i = 1; i < 15; i++) {
      harmonic += energy[i] * Math.max(0f, correlation[i]);
      weight += energy[i];
    }
    float voiced = unit((harmonic / (1f + weight) - .15f) * 2.0f);
    float transientNoise = unit((rms - 1.8f * lastRms - 180f) / (rms + 100)) * (1 - voiced);
    // A short, unusually bright, rapidly fading spike is more likely to be
    // a click than a vowel. Use only the existing overlap, and limit attenuation.
    float burst = auto ? unit((high / (raw + FRAME) - .078f) * 11f)
        * unit((rms - 1050f) / 1100f) * unit((1f - next / (1f + raw)) * 1.4f)
        * (1f - .70f * voiced) : 0;
    target *= (.12f + .88f * voiced) * (1 - transientNoise);
    heldSpeech = Math.max(heldSpeech * .90f, speech);
    lastSpeech = speech;
    lastRms = rms;
    target = Math.min(.83f, target);
    // Interpolate through each frame to suppress clicks when conditions change.
    float end = dryMix + (target - dryMix) * (target > dryMix ? .80f : .40f);
    float step = (end - dryMix) / FRAME;
    float scale = strength == 1 ? .24f : strength == 2 ? .44f : focus ? .64f : .53f;
    float duck = lastBurst;
    lastBurst = Math.max(burst, lastBurst * .20f);
    float duckStep = (lastBurst - duck) / 96;
    for (int i = 0; i < FRAME; i++) {
      dryMix += step;
      if (i < 96) duck += duckStep;
      float mix = dryMix * (1 - duck);
      frame[i] = (frame[i] + mix * (past[start + i] - frame[i])) * (1f - scale * duck);
    }
    dryMix = end;
  }
}

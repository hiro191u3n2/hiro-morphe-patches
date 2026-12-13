// Java adaptation of Xiph RNNoise v0.1 rnn.c. See LICENSE.rnnoise.
package app.zipper.knot;

import static app.zipper.knot.RnWeights.*;

/**
 * The trained 42-feature model with three recurrent layers. State belongs to one microphone stream.
 */
final class RnNetwork {
  private final float[] dense = new float[24],
      vad = new float[24],
      noise = new float[48],
      denoise = new float[96];
  private final float[] combined = new float[114],
      reset = new float[96],
      update = new float[96],
      next = new float[96];
  private static final float[] TANH = new float[201];

  // All other arrays are fully overwritten scratch. Weights are immutable and shared.
  void copyState(RnNetwork from) {
    System.arraycopy(from.vad, 0, vad, 0, vad.length);
    System.arraycopy(from.noise, 0, noise, 0, noise.length);
    System.arraycopy(from.denoise, 0, denoise, 0, denoise.length);
  }

  void reset() {
    java.util.Arrays.fill(vad, 0);
    java.util.Arrays.fill(noise, 0);
    java.util.Arrays.fill(denoise, 0);
  }

  static {
    for (int i = 0; i < TANH.length; i++) TANH[i] = (float) Math.tanh(i / 25.0);
  }

  private static float tanh(float value) {
    float x = Math.abs(value);
    if (x >= 8) return Math.copySign(1f, value);
    int i = (int) (0.5f + 25 * x);
    x -= 0.04f * i;
    float y = TANH[i];
    return Math.copySign(y + x * (1 - y * y) * (1 - y * x), value);
  }

  private static float sigmoid(float x) {
    return 0.5f + 0.5f * tanh(0.5f * x);
  }

  private static float dot(float start, float[] w, int offset, float[] in, int count) {
    float sum = start;
    for (int i = 0; i < count; i++) sum += w[offset + i] * in[i];
    return sum;
  }

  private static void dense(float[] in, float[] out, float[] w, float[] bias, boolean sigmoid) {
    for (int i = 0; i < out.length; i++) {
      float sum = dot(bias[i], w, i * in.length, in, in.length) * (1f / 256f);
      out[i] = sigmoid ? sigmoid(sum) : tanh(sum);
    }
  }

  private void gru(
      float[] input, int inputs, float[] state, float[] w, float[] recurrent, float[] bias) {
    int n = state.length;
    for (int i = 0; i < 2 * n; i++) {
      float sum = dot(bias[i], w, i * inputs, input, inputs);
      float gate = sigmoid(dot(sum, recurrent, i * n, state, n) * (1f / 256f));
      if (i < n) update[i] = gate;
      else reset[i - n] = gate;
    }
    for (int i = 0; i < n; i++) {
      int row = 2 * n + i;
      float sum = dot(bias[row], w, row * inputs, input, inputs);
      for (int j = 0; j < n; j++) sum += recurrent[row * n + j] * state[j] * reset[j];
      next[i] = update[i] * state[i] + (1 - update[i]) * Math.max(0, sum * (1f / 256f));
    }
    System.arraycopy(next, 0, state, 0, n);
  }

  void gains(float[] features, float[] out) {
    dense(features, dense, input_dense_weights, input_dense_bias, false);
    gru(dense, 24, vad, vad_gru_weights, vad_gru_recurrent_weights, vad_gru_bias);
    System.arraycopy(dense, 0, combined, 0, 24);
    System.arraycopy(vad, 0, combined, 24, 24);
    System.arraycopy(features, 0, combined, 48, 42);
    gru(combined, 90, noise, noise_gru_weights, noise_gru_recurrent_weights, noise_gru_bias);
    System.arraycopy(vad, 0, combined, 0, 24);
    System.arraycopy(noise, 0, combined, 24, 48);
    System.arraycopy(features, 0, combined, 72, 42);
    gru(
        combined,
        114,
        denoise,
        denoise_gru_weights,
        denoise_gru_recurrent_weights,
        denoise_gru_bias);
    dense(denoise, out, denoise_output_weights, denoise_output_bias, true);
  }
}

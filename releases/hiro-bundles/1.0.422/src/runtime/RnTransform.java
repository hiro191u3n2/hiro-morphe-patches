package app.zipper.knot;

/**
 * Mixed-radix complex FFT. A direct Cooley–Tukey factorization of the 960-point analysis window.
 */
final class RnTransform {
  private static final int N = 960;
  private static final float[] COS = new float[N], SIN = new float[N];

  static {
    for (int i = 0; i < N; i++) {
      COS[i] = (float) Math.cos(-2 * Math.PI * i / N);
      SIN[i] = (float) Math.sin(-2 * Math.PI * i / N);
    }
  }

  private final float[] real = new float[N],
      imag = new float[N],
      laneR = new float[5],
      laneI = new float[5];

  void forward(float[] signal, float[] outR, float[] outI) {
    recurse(signal, null, 0, 1, 0, N);
    for (int i = 0; i < outR.length; i++) {
      outR[i] = real[i] * (1f / N);
      outI[i] = imag[i] * (1f / N);
    }
  }

  void inverse(float[] spectrumR, float[] spectrumI, float[] x, float[] tmpI) {
    for (int i = 0; i <= N / 2; i++) {
      x[i] = spectrumR[i];
      tmpI[i] = -spectrumI[i];
    }
    for (int i = N / 2 + 1; i < N; i++) {
      x[i] = spectrumR[N - i];
      tmpI[i] = spectrumI[N - i];
    }
    recurse(x, tmpI, 0, 1, 0, N);
    System.arraycopy(real, 0, x, 0, N);
  }

  private void recurse(float[] x, float[] y, int src, int stride, int out, int n) {
    if (n == 1) {
      real[out] = x[src];
      imag[out] = y == null ? 0 : y[src];
      return;
    }
    int radix = n % 4 == 0 ? 4 : n % 3 == 0 ? 3 : 5, m = n / radix;
    for (int r = 0; r < radix; r++) recurse(x, y, src + r * stride, stride * radix, out + r * m, m);
    int phaseStep = N / n;
    for (int k = 0; k < m; k++) {
      for (int r = 0; r < radix; r++) {
        laneR[r] = real[out + r * m + k];
        laneI[r] = imag[out + r * m + k];
      }
      for (int j = k; j < n; j += m) {
        float a = laneR[0], b = laneI[0];
        int step = j * phaseStep, phase = step;
        for (int r = 1; r < radix; r++) {
          float c = COS[phase], s = SIN[phase];
          a += c * laneR[r] - s * laneI[r];
          b += s * laneR[r] + c * laneI[r];
          phase += step;
          if (phase >= N) phase -= N;
        }
        real[out + j] = a;
        imag[out + j] = b;
      }
    }
  }
}

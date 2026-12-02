# RNNoise model and reference checks

The model weights and floating-point speech denoiser are from [Xiph RNNoise v0.1, commit cdf196b1](https://github.com/xiph/rnnoise/tree/cdf196b1e9de2f8ff1003328ebf9a4316477429d). The Java implementation contains the original 42-feature network, pitch estimator and 22-band filter. Its mixed-radix 960-point FFT is independently implemented. The input and output are 480 mono samples per invocation, at 48 kHz and PCM16 amplitude scale. Analysis and synthesis introduce a frame of delay, before any adaptation to LINE's capture sample rate.

`noise-results.jsonl` records results from two controlled 0 dB, single-speaker mixtures, after compensating for the one-frame delay. The SI-SDR comparison includes speech distortion. The background-reduction metric separately uses only a noise-only interval. Neither metric establishes device-specific intelligibility or latency.

The audio samples are not distributed with the patch. To repeat the check with the recorded inputs, obtain the public [VOiCES source speech clip](https://download.pytorch.org/torchaudio/tutorial-assets/Lab41-SRI-VOiCES-src-sp0307-ch127535-sg0042.wav), [ESC-50 vacuum recording](https://raw.githubusercontent.com/karoldvl/ESC-50/master/audio/1-100210-A-36.wav) and [ESC-50 keyboard recording](https://raw.githubusercontent.com/karoldvl/ESC-50/master/audio/1-137-A-32.wav). The result records the full input file SHA-256 hashes.

```sh
git clone --branch v0.1 --depth 1 https://github.com/xiph/rnnoise.git rnnoise-v0.1
python qa/reference.py --upstream rnnoise-v0.1 --runtime src/runtime --speech speech.wav --noise vacuum.wav keyboard.wav
```

The Java runtime can be rebuilt without the upstream C source. To check that the embedded model matches the release:

```sh
python qa/model.py rnnoise-v0.1/src/rnn_data.c /tmp/RnWeights.java
cmp /tmp/RnWeights.java src/runtime/RnWeights.java
```

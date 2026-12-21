# OS ULTRA v1 — physical DSP microbenchmark

**Scope:** Internal Player PCM16 stereo processing at 48 kHz.  
**Status:** Benchmark harness added; no physical benchmark result has been recorded.

## Scenarios

The AndroidX Benchmark suite in `audio-engine-benchmark` measures:

1. OS ULTRA disabled (bypass path).
2. OS ULTRA enabled at 40% intensity.
3. OS ULTRA enabled at 100% intensity.
4. Ten-band EQ with adaptive headroom followed by OS ULTRA at 40%.

Each scenario processes a reusable 10 ms PCM16 stereo block (480 frames at 48 kHz). Per-iteration input-buffer rewind uses AndroidX Benchmark `runWithMeasurementDisabled`, so fixture setup is excluded from the measured interval. The timed region includes processor input, DSP processing, and output handoff. The benchmark asserts that the processor consumes frames and preserves the expected output byte count. The active scenarios also assert that OS ULTRA reports an applied effect.

## Streaming true-peak limiter prototype scenarios

The AndroidX Benchmark suite also includes two separate scenarios for the experimental `TruePeakLimiterAudioProcessor`:

1. Streaming limiter bypass, 48 kHz stereo PCM16.
2. Streaming limiter active, 48 kHz stereo PCM16 with a deterministic high-level periodic multitone fixture that must exercise gain reduction. The streaming prototype uses a 1% internal detector safety margin below its nominal ceiling.

Each iteration processes one 10 ms block (480 frames). The active scenario primes the ten-frame look-ahead before measurement using the first ten frames of the periodic fixture. The measured block begins at fixture frame 10 and continues the same sequence without a discontinuity; subsequent 480-frame blocks repeat the exact 10 ms periodic fixture. Priming, format configuration, fixture generation, and end-of-stream drain are outside the measured interval. The timed region includes per-iteration input-buffer rewind exclusion, `queueInput()`, DSP processing, and output handoff. It asserts the expected 1,920-byte output block, confirms gain reduction in the active case, and drains the ten-frame EOS tail after measurement.

These scenarios are intended for physical Android devices. The CI workflow assembles the benchmark APK but does not execute AndroidX microbenchmark timing. No numeric result is recorded until the instrumentation suite is run on a physical device. Emulator timing is not a substitute.

## Run procedure

Run on a physical Android device with USB debugging / Android Studio test deployment available to the developer. This is a development instruction only; the Outer Sonic app itself does not require ADB, root, or Shizuku.

```bash
./gradlew :audio-engine-benchmark:connectedCheck
```

Do not use emulator timing as a physical-device performance result. Keep the device thermally stable, close unrelated foreground workloads, and repeat the run after the device returns to a comparable thermal state. Record the device model, SoC, Android build, sample rate, benchmark output, and thermal conditions with every result.

## Interpretation and release gates

- Compare bypass, 40%, 100%, and combined-chain measurements on the same device and build.
- Report AndroidX Benchmark timing distributions; do not convert them into universal CPU percentages without a validated measurement method.
- A successful benchmark APK build or emulator test only proves that the harness compiles/runs in that environment. It is not a physical benchmark.
- No numeric performance threshold is claimed until representative physical-device baselines have been collected.
- This benchmark measures DSP processing cost, not acoustic quality, end-to-end playback latency, audio underruns, battery consumption, thermal sustainability, Bluetooth routing, or true-peak behavior.
- Keep physical listening level-matched and separate from processor timing results.

OS ULTRA v1 remains bounded stereo widening plus a low-level delayed-side reflection. This benchmark does not change that DSP design and does not validate HRTF, binaural rendering, Dolby Atmos, or multichannel decoding.

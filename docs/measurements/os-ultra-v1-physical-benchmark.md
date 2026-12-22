# OS ULTRA v1 — physical DSP microbenchmark

**Scope:** Internal Player PCM16 stereo processing at 48 kHz.  
**Status:** Benchmark harness added; no physical benchmark result has been recorded.

## Scenarios

The AndroidX Benchmark suite in `audio-engine-benchmark` measures:

1. OS ULTRA disabled (bypass path).
2. OS ULTRA enabled at 40% intensity.
3. OS ULTRA enabled at 100% intensity.
4. Ten-band EQ with adaptive headroom followed by OS ULTRA at 40%.
5. OS ULTRA at 40% using the Headphones / TWS output-tuning candidate.
6. OS ULTRA at 40% using the Stereo Speakers output-tuning candidate.

Each scenario processes a reusable 10 ms PCM16 stereo block (480 frames at 48 kHz). The profile-specific cases compare the same fixture and intensity with different bounded coefficient candidates; they do not represent measured headphone or speaker calibration. Per-iteration input-buffer rewind uses AndroidX Benchmark `runWithMeasurementDisabled`, so fixture setup is excluded from the measured interval. The timed region includes processor input, DSP processing, and output handoff. The benchmark asserts that the processor consumes frames and preserves the expected output byte count. The active scenarios also assert that OS ULTRA reports an applied effect.

## Streaming true-peak limiter prototype scenarios

The AndroidX Benchmark suite also includes two separate scenarios for the experimental `TruePeakLimiterAudioProcessor`:

1. Streaming limiter bypass, 48 kHz stereo PCM16.
2. Streaming limiter active, 48 kHz stereo PCM16 with a deterministic high-level periodic multitone fixture that must exercise gain reduction. The experimental prototype now uses a 0.89 internal guard factor (an 11% reserve below its configured ceiling), selected from deterministic broadband and programme-like 16x/32-tap test-only stress checks. This remains a provisional fixture-based guard, not a universal true-peak guarantee or release setting.

Each iteration processes one 10 ms block (480 frames). The active scenario primes the ten-frame look-ahead before measurement using the first ten frames of the periodic fixture. The measured block begins at fixture frame 10 and continues the same sequence without a discontinuity; subsequent 480-frame blocks repeat the exact 10 ms periodic fixture. Priming, format configuration, fixture generation, and end-of-stream drain are outside the measured interval. The timed region includes per-iteration input-buffer rewind exclusion, `queueInput()`, DSP processing, and output handoff. It asserts the expected 1,920-byte output block, confirms gain reduction in the active case, and drains the ten-frame EOS tail after measurement.

These scenarios are intended for physical Android devices. The CI workflow assembles the benchmark APK but does not execute AndroidX microbenchmark timing. No numeric result is recorded until the instrumentation suite is run on a physical device. Emulator timing is not a substitute.

## Per-frame true-peak meter allocation comparison

The benchmark suite also includes two paired microbenchmarks for the experimental meter's detector hot path:

1. `legacySingleFrameBlockPath` models the previous implementation: reusable two-sample and one-peak scratch arrays, with one `processInterleavedPcm()` call for each stereo frame.
2. `scalarStereoFramePath` calls `processStereoFrame(left, right)` once per frame and returns a primitive peak.

Both tests process the same pre-generated 480-frame (10 ms), 48 kHz stereo fixture. Meter creation, fixture generation, and scratch-array creation happen outside the measured loop. The accumulated peak is consumed once per block to prevent dead-code elimination without making the per-frame result object escape solely for the benchmark.

AndroidX Microbenchmark reports timing and allocation counts by default. The measurements must be run on physical Android hardware; CI assembly only verifies that the benchmark APK builds. These paired measurements are intended to establish whether the source-level allocation avoidance survives ART optimization on the target device. No allocation reduction or timing improvement is claimed until the physical results are collected.

## True-peak detector candidate cost comparison

A separate AndroidX microbenchmark compares three frame-by-frame detector paths on the same pre-generated 480-frame (10 ms), 48 kHz stereo fixture:

1. The current 4x Annex 2 meter using `processStereoFrame()`.
2. The research-only 8x, 32-tap Blackman-windowed-sinc candidate.
3. The research-only 16x, 32-tap Blackman-windowed-sinc candidate.

Candidate coefficients, history arrays, and the input fixture are prepared outside the measured loop. The timed section processes the same number of stereo frames and consumes the accumulated peak once per block. The benchmark-local candidate implementation mirrors the coefficient and causal-history convention in `OversampledTruePeakAccuracySweepTest`; it is a computational comparison, not a second validated meter implementation.

AndroidX timing and allocation reports must be collected on physical hardware. CI assembly only proves that the instrumentation code compiles. A faster/slower result does not establish accuracy, standards compliance, output-ceiling safety, or suitability for production. Keep the 8x/16x filters test-only until their numerical behavior is independently qualified and their physical cost is measured.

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


## CI #425 — benchmark compilation and automated validation

CI #425 completed successfully on commit `4fb7416085315de332c2ebf36f18f91bd21aa6ea`: [run #425](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/50997525777).

The test-report artifact (ID `17522430678`) was downloaded and all JUnit XML reports were independently parsed. Results: **142 Audio Engine JVM + 115 App JVM + 44 API 35 emulator = 301 passed, 0 failures, 0 errors, 0 skipped**. The Audio Engine suites include **18** `TruePeakLimiterAudioProcessorTest` cases and **18** `OversampledTruePeakMeterTest` cases.

CI compiled the new paired `OversampledTruePeakMeterAllocationMicrobenchmark` cases, along with the existing OS ULTRA and streaming limiter benchmark targets, and assembled the Debug APK, unsigned Release APK, and benchmark instrumentation APK. This proves compilation and packaging only. Neither the allocation comparison nor the other AndroidX microbenchmark scenarios were run on a physical device.

Artifacts: [test reports](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/50997525777/artifacts/17522430678), [Debug APK](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/50997525777/artifacts/17521283734), [unsigned Release APK](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/50997525777/artifacts/17521244008), and [benchmark instrumentation APK](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/50997525777/artifacts/17520608918).

No physical allocation, CPU, latency, underrun, thermal, acoustic or level-matched listening result is available. No benchmark result or performance improvement is claimed.

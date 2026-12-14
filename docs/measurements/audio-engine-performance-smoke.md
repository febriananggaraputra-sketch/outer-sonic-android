# Audio Engine PCM performance smoke measurement

**Status:** Diagnostic harness added; no performance acceptance result has been established.  
**Path measured:** `TenBandEqualizerProcessor.queueInput()` plus output-buffer retrieval.  
**Format:** 48 kHz, stereo, PCM16, 480 frames (10 ms) per input block.

## Scenarios

The Android instrumentation test runs two configurations on the current Android runtime:

- **Flat:** all EQ, tone and PEQ stages remain neutral.
- **Full chain:** all ten graphic EQ bands, Bass, Treble, Vocal and all five PEQ bands are active with moderate boosts/cuts.

Each scenario has 100 warm-up blocks, then three measured batches of 250 blocks. Input PCM is created once and reused so signal synthesis and direct-buffer allocation are outside the measured loop. The test reports the median wall-clock time and, where supported, median instrumentation-thread CPU time for the measured audio duration.

The test is intentionally threshold-free. It checks that the expected number of frames is processed and records timing diagnostics; it does not fail based on a device's speed.

## What the numbers mean

- Wall time includes scheduling and runtime delays observed by the instrumentation thread.
- Thread CPU time uses Android `Debug.threadCpuTimeNanos()`; Android documents it as an indication of current-thread CPU use, and warns that nanosecond resolution does not imply nanosecond accuracy.
- The real-time ratio is measured processing time divided by the duration of audio represented by the input blocks. A value below 1.0 indicates that this isolated processor operation completed in less than the represented audio duration during that run.

## Limitations

- This is a smoke measurement, **not** the AndroidX Microbenchmark library. It does not provide benchmark-grade stabilization, allocation counts, trace profiling, clock control, or thermal handling.
- CI runs on an emulator. Android's guidance says emulators are not supported for release-accurate Microbenchmark results; emulator numbers are only useful for checking that the harness executes and produces plausible diagnostics.
- CI currently builds and tests the `debug` variant (`:app:assembleDebug` and `:app:connectedDebugAndroidTest`). The measured APK is therefore a debuggable development build, not a release-equivalent binary. Debuggable execution can materially distort runtime performance, so these figures must not be used to predict release performance.
- The measured path excludes decoding, Media3 scheduling, AudioTrack writes, output routing, Bluetooth transport, device effects, display/UI work, and the operating system's audio server.
- No latency, underrun, battery, thermal, allocation, or long-duration stability conclusion can be drawn from this test.
- A physical-device run is required before setting CPU budgets or comparing phone models. Record the exact device, Android version, thermal state, sample format, active filters, and repeated-run distribution.

## Benchmark-grade follow-up

The next step is **not** to relabel this smoke test or run it with relaxed checks. AndroidX Microbenchmark's regular project setup isolates the code under test in a dedicated Gradle library module, then runs a separate Microbenchmark module against that library. For Outer Sonic, this means extracting the reusable DSP engine from the application module into a dedicated `:audio-engine` library, then adding a separate `:audio-engine-benchmark` module that depends on it.

That benchmark path must use a non-debuggable benchmark target and run on a physical Android device. AndroidX Microbenchmark explicitly rejects emulator runs for release-accurate measurements. Keep the existing debug smoke test as a CI regression/diagnostic check; do not make the physical-device benchmark a required emulator CI job.

This extraction is a planned architecture step, not something implemented by the current smoke harness.

## Current DSP implementation inspection

The per-frame processing loop uses preallocated channel/filter state, reusable mutable biquad coefficients and a preallocated frame scratch array. Coefficient smoothing is updated at approximately 1 ms intervals, while the combined auto-headroom frequency response is recalculated only when settings/configuration change, not in the PCM frame loop. This is a source inspection, not proof that the whole Media3 playback path is allocation-free.

## References

- Android Microbenchmark full project setup, benchmarkable library module, and physical-device requirements: https://developer.android.com/topic/performance/benchmarking/microbenchmark-write
- AndroidX Benchmark release/dependency guidance: https://developer.android.com/jetpack/androidx/releases/benchmark
- Android `Debug.threadCpuTimeNanos()` API: https://developer.android.com/reference/android/os/Debug


## First CI emulator diagnostic snapshot — CI #124

The first successful run of `AudioEnginePerformanceSmokeTest` was CI [#124](https://github.com/0utershouse-id/outer-sonic-android/actions/runs/49270903002), commit `19973b4`, on the API 35 x86_64 Android emulator configured by the workflow. The test report records one passing instrumentation test and the logcat output records:

| Scenario | Measured audio | Median wall time | Median thread CPU | CPU / audio duration |
|---|---:|---:|---:|---:|
| Flat | 7,500 ms | 132.76 ms | 92.60 ms | 0.0123 (1.23%) |
| Full EQ + tone + five PEQ bands | 7,500 ms | 525.01 ms | 253.93 ms | 0.0339 (3.39%) |

Each scenario also processed 100 warm-up blocks (1 second of PCM) before the three measured batches; total frame counter was 408,000 frames. The figures are the median of three batches in this one emulator session. They are recorded to verify the measurement harness and provide a repeatable diagnostic reference, **not** as a device performance baseline, power/thermal estimate, comparative benchmark, or release acceptance result. Background emulator activity and VM scheduling are visible in the captured logcat, and no physical Android device was measured.

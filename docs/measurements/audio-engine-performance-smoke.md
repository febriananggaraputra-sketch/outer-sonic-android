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
- The measured path excludes decoding, Media3 scheduling, AudioTrack writes, output routing, Bluetooth transport, device effects, display/UI work, and the operating system's audio server.
- No latency, underrun, battery, thermal, allocation, or long-duration stability conclusion can be drawn from this test.
- A physical-device run is required before setting CPU budgets or comparing phone models. Record the exact device, Android version, thermal state, sample format, active filters, and repeated-run distribution.

## Current DSP implementation inspection

The per-frame processing loop uses preallocated channel/filter state, reusable mutable biquad coefficients and a preallocated frame scratch array. Coefficient smoothing is updated at approximately 1 ms intervals, while the combined auto-headroom frequency response is recalculated only when settings/configuration change, not in the PCM frame loop. This is a source inspection, not proof that the whole Media3 playback path is allocation-free.

## References

- Android Microbenchmark overview and guidance: https://developer.android.com/topic/performance/benchmarking/microbenchmark-overview
- AndroidX Benchmark release/dependency guidance: https://developer.android.com/jetpack/androidx/releases/benchmark
- Android `Debug.threadCpuTimeNanos()` API: https://developer.android.com/reference/android/os/Debug

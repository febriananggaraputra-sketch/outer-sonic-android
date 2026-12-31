# OS ULTRA v1 — API 35 emulator smoke diagnostic

**Date:** 31 December 2026  
**CI run:** [#589](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52829446813)  
**Commit:** `76d55960383c33bc0e1180ea455f846054db90f7`  
**Environment:** hosted Android API 35 Google APIs emulator, x86_64, Pixel 2 emulator profile  
**Status:** instrumentation smoke diagnostic only; not a physical-device benchmark.

## Purpose

`OsUltraPerformanceSmokeTest` adds a threshold-free smoke measurement for the supported Internal Player OS ULTRA PCM16 stereo processing path. It reports median wall time and median thread CPU time for four fixed scenarios:

1. Bypass.
2. OS ULTRA at 40% intensity.
3. OS ULTRA at 100% intensity.
4. Ten-band EQ followed by OS ULTRA at 40%.

The test configures 48 kHz, stereo, PCM16 processing and uses 10 ms blocks (480 frames). Each scenario performs 100 warm-up blocks, then three measured repetitions of 250 blocks each. Therefore, each scenario processes 7,500 ms of measured audio (360,000 measured frames); the reported processor frame counter also includes 48,000 warm-up frames, for 408,000 total frames.

## Recorded CI #589 values

The four lines were captured from Android logcat into the CI test-report artifact at `app/build/reports/os-ultra-smoke/ci-emulator.log`.

| Scenario | Audio duration | Median wall time | Wall / audio ratio | Median thread CPU | CPU / audio ratio |
|---|---:|---:|---:|---:|---:|
| Bypass | 7,500 ms | 235.509 ms | 0.0314 | 118.275 ms | 0.0158 |
| OS ULTRA 40% | 7,500 ms | 129.150 ms | 0.0172 | 52.980 ms | 0.0071 |
| OS ULTRA 100% | 7,500 ms | 70.946 ms | 0.0095 | 34.566 ms | 0.0046 |
| EQ + OS ULTRA 40% | 7,500 ms | 518.045 ms | 0.0691 | 139.817 ms | 0.0186 |

All four scenarios completed, produced the expected output block size, and reported the expected processed frame count and applied-effect state.

## Interpretation limits

- This is an instrumentation smoke test, not the AndroidX Benchmark library's statistically controlled microbenchmark suite.
- The measurements come from one hosted emulator run, with scenarios executed sequentially in a fixed order. Emulator scheduling, JIT compilation, host load, thermal state, and frequency scaling can affect the timings.
- In this run, the measured standalone OS ULTRA scenarios appear faster than bypass. That counterintuitive ordering means the measurements must not be used to rank DSP cost or conclude that enabling OS ULTRA reduces CPU cost. They are retained as diagnostic telemetry and proof that the timing path was captured.
- No numeric acceptance threshold is applied. The test is designed to detect execution/telemetry regressions, not to gate devices on hosted-emulator timing.
- No allocation count, underrun rate, end-to-end playback latency, battery draw, thermal sustainability, output-route cost, acoustic response, or listening quality is measured.
- The AndroidX Microbenchmark scenarios in `audio-engine-benchmark` are separate. The CI workflow assembled that benchmark APK but did not execute it on physical hardware.
- This emulator run does not replace physical-device benchmarking or level-matched listening.

## Next validation

Run the AndroidX microbenchmark suite on representative physical Android hardware and record the device model, SoC, Android build, thermal state, repeated timing distributions, and allocation results. Perform separate level-matched listening and acoustic measurements on the phone speaker and supported external routes. Do not infer HRTF, binaural, Dolby Atmos, multichannel, or external-app spatial processing from this smoke test.

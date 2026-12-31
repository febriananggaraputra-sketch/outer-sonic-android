# OS ULTRA v1 — deterministic digital baseline

**Date:** 13 December 2026  
**Scope:** Internal Player, stereo PCM16 processor path  
**Status:** Automated digital regression baseline; not acoustic certification.

## What is measured

The v1 processor keeps the direct frame path and adds a quiet delayed-side reflection:

- Stereo width multiplier: (1 + 0.45s)
- Delayed-side reflection gain: (0.025s)
- Reflection delay: 5 ms
- (s): intensity fraction from 0 to 1

Mono compatibility, side-channel frequency response, PCM16 soft-clip ceiling, stereo correlation, and per-channel RMS change are covered by deterministic processor tests. The direct path remains one output frame per input frame; the 5 ms value is a reflection tap, not a 5 ms block delay.

## Synthetic correlation and level fixture

The regression fixture uses equal-amplitude, orthogonal 400 Hz mid and 1,200 Hz side sinusoids at 48 kHz. Both components have a 5,000-count peak. Analysis excludes the first 5 ms while the reflection buffer fills.

At 1,200 Hz, the 5 ms reflection delay is six complete cycles. The effective side gain is therefore:

[
g = 1 + (0.45 + 0.025)s
]

For this equal-energy orthogonal fixture, the expected output channel correlation and per-channel RMS ratio are:

[
\rho_{out} = \frac{1-g^2}{1+g^2},
\qquad
G_{RMS} = \sqrt{\frac{1+g^2}{2}}
]

| Intensity | Effective side gain | Input correlation | Expected output correlation | Expected RMS change |
|---:|---:|---:|---:|---:|
| 40% | 1.190 | approximately 0 | -0.1722 | +0.82 dB |
| 100% | 1.475 | approximately 0 | -0.3702 | +2.01 dB |

These numbers are properties of this synthetic fixture, not a prediction for every song or device. They demonstrate that widening can also raise output level. Any listening comparison must be level-matched; louder must not be mistaken for better. This baseline does not introduce automatic program-dependent gain compensation.

## Frequency-response reference

At 100% intensity, the analytical side-channel magnitude targets are:

| Frequency | Expected magnitude ratio |
|---:|---:|
| 100 Hz | 1.4250 |
| 250 Hz | 1.4502 |
| 1 kHz | 1.4750 |
| 5 kHz | 1.4750 |
| 10 kHz | 1.4750 |

The regression uses sinusoidal projection after the initial delay-buffer fill and compares the measured values with the bounded v1 response model.

### Dense side-response sweep across output profiles

The JVM regression suite now includes a deterministic low-level anti-phase sine sweep at 48 kHz. It evaluates 24 frequencies from 20 Hz through 20 kHz for all three output-tuning profiles (General Stereo, Headphones / TWS, and Stereo Speakers) at 40% and 100% intensity.

For each point, the processor output is compared with the analytical magnitude of the implemented side-channel transfer function:

`G(f) = sqrt((1 + a + r cos(2πfτ))² + (r sin(2πfτ))²)`

where `a` is the profile's maximum stereo-width addition multiplied by intensity, `r` is its delayed-side reflection gain multiplied by intensity, and `τ` is the 240-frame (5 ms) delay at 48 kHz. The 250 ms fixture excludes its first 100 ms from projection analysis. The low-level input keeps the side-headroom controller inactive so this test isolates the linear widening/reflection response rather than conflating it with adaptive sample-peak limiting. Measured amplitude ratio must match the model within 0.003 linear gain.

This is a digital transfer-function regression over selected sinusoidal points, not a measured acoustic frequency response, a perceptual quality score, or evidence of headphone/speaker calibration. It does not evaluate room response, HRTF, true-peak safety, device output, or level-matched listening. The test is added in PR #40; its result remains pending until CI runs on the exact head commit.

## Other regression gates

- Mid-channel preservation during mono fold-down: maximum error no greater than 2 PCM counts in the composite test fixture.
- Direct frame path: first-frame output is immediate and the output frame count equals the input frame count.
- Delayed-side reflection: arrives at the configured 5 ms sample offset at both 48 kHz and 44.1 kHz, including across input-buffer boundaries.
- PCM16 output: remains below the documented soft-clip ceiling in the maximum-level synthetic test.
- Unsupported float, mono, and multichannel formats are not advertised as supported by this processor.

## Composite true-peak characterization

The OS ULTRA processor output is measured with the existing four-phase, 12-tap 4x FIR true-peak estimator at 48 kHz. Five one-second, high-level PCM16 stereo fixtures exercise low/mid-heavy, wide high-frequency, side-heavy, near-headroom, and dense mixed mid/side content.

**Direct CI observation (run #372):** the wide high-frequency fixture's 4x FIR reading was **1.0256299**, approximately **+0.220 dBTP**. The preceding sample-peak assertion passed its tolerance of 0.951, but the failure output did not print that fixture's exact sample-peak value.

A separate source-equivalent offline replay of the five fixture definitions, PCM16 quantization, OS ULTRA v1 equations, and the same FIR coefficients produced these estimates:

| Synthetic fixture | Source-equivalent replay true peak | Evidence provenance |
|---|---:|---|
| Mid low + side multitone | approximately -0.353 dBTP | Offline replay estimate |
| Wide high-frequency | approximately +0.220 dBTP | Offline replay; matches direct CI #372 reading 1.0256299 |
| Mid-heavy near headroom | approximately -0.162 dBTP | Offline replay estimate |
| High side near headroom | approximately -0.245 dBTP | Offline replay estimate |
| Dense mixed | approximately +0.550 dBTP | Offline replay estimate |

Only the wide high-frequency value above is directly captured in the failed CI #372 output. The other four figures are source-equivalent replay estimates, not separate values recorded by GitHub Actions. Do not cite the replay table as five direct CI measurements.

The wide high-frequency fixture therefore confirms an inter-sample overshoot despite passing the PCM16 sample-peak assertion. The dense mixed replay also indicates a positive true-peak excursion, pending an independent captured output measurement. The current test now checks the 0.951 sample-peak tolerance and protects each fixture with a bounded 4x FIR regression envelope; it intentionally does not require a sub-zero true peak that the current processor does not achieve.

This remains bounded synthetic characterization for these specific 48 kHz inputs. The side controller is a sample-peak headroom controller, not a true-peak limiter. These results do not cover arbitrary programme material, unsupported sample rates, downstream reconstruction, or physical output paths. Positive dBTP excursions remain a DSP follow-up/release risk and need a separately designed and measured mitigation; this PR does not change the processor algorithm or claim a true-peak guarantee. Physical/output-path measurements and level-matched listening remain separate release gates.

## Not measured by this baseline

- Acoustic response or perceived soundstage on phone speakers, wired headsets, AirPods Pro/other TWS, Bluetooth speakers, or USB DACs.
- Level-matched listening preference, fatigue, image stability, or mono compatibility on real programme material.
- True-peak behavior on arbitrary programme material, unsupported sample rates, downstream reconstruction, and physical output paths. One selected 48 kHz fixture has a direct positive dBTP reading from CI #372; other positive/negative values in the table are source-equivalent offline replay estimates, not separate CI captures.
- End-to-end player latency, CPU cost, allocations, underruns, battery or thermal behavior.
- Headphone-specific HRTF/binaural rendering or Dolby Atmos/object decoding.

The current processor remains a conservative stereo effect for supported PCM16 playback in Outer Sonic's Internal Player. Physical listening and device/performance validation remain release gates.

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

## Other regression gates

- Mid-channel preservation during mono fold-down: maximum error no greater than 2 PCM counts in the composite test fixture.
- Direct frame path: first-frame output is immediate and the output frame count equals the input frame count.
- Delayed-side reflection: arrives at the configured 5 ms sample offset at both 48 kHz and 44.1 kHz, including across input-buffer boundaries.
- PCM16 output: remains below the documented soft-clip ceiling in the maximum-level synthetic test.
- Unsupported float, mono, and multichannel formats are not advertised as supported by this processor.

## Composite true-peak regression

The OS ULTRA processor output is additionally checked with the existing four-phase, 12-tap oversampled true-peak measurement utility at 48 kHz. Five one-second, high-level PCM16 stereo fixtures exercise low/mid-heavy, wide high-frequency, side-heavy, near-headroom, and dense mixed mid/side content. Each fixture checks the 0.95 sample-peak target and requires the measured 4x inter-sample peak to remain below 0 dBTP.

This is bounded synthetic regression coverage for these specific 48 kHz inputs. It does not make OS ULTRA a true-peak limiter, does not cover arbitrary programme material or unsupported sample rates, and does not guarantee true-peak headroom when the incoming mid component already exceeds the sample-peak controller's 0.95 target. Physical/output-path measurements and level-matched listening remain separate release gates.

## Not measured by this baseline

- Acoustic response or perceived soundstage on phone speakers, wired headsets, AirPods Pro/other TWS, Bluetooth speakers, or USB DACs.
- Level-matched listening preference, fatigue, image stability, or mono compatibility on real programme material.
- True-peak behavior on arbitrary programme material, unsupported sample rates, and signals whose incoming mid component already exceeds the 0.95 side-headroom target; the new 48 kHz composite fixtures are regression coverage, not a true-peak limiter or a universal guarantee.
- End-to-end player latency, CPU cost, allocations, underruns, battery or thermal behavior.
- Headphone-specific HRTF/binaural rendering or Dolby Atmos/object decoding.

The current processor remains a conservative stereo effect for supported PCM16 playback in Outer Sonic's Internal Player. Physical listening and device/performance validation remain release gates.

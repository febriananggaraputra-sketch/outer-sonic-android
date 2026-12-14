# Oversampled true-peak measurement research

**Status:** Measurement-only prototype; not a production limiter and not a release claim.  
**Input:** Interleaved floating-point PCM in nominal full-scale units.  
**Implementation:** Four fractional-delay phases, 12 taps per phase, with per-channel history.

## Why this is separate from the limiter

The active playback limiter remains a linked-channel, instant-attack sample-peak limiter. An ordinary sample-peak detector checks only values at sample instants. A reconstructed band-limited waveform can have a larger peak between samples, so replacing the detector requires separate interpolation, gain-control/look-ahead, transient and latency validation. This prototype estimates peaks only; it does not alter the audio or change limiter behavior.

## Measurement method

The estimator uses the four-phase, 12-tap FIR example described in Annex 2 of ITU-R BS.1770-5. That coefficient set is tied to the standard's 48 kHz example and 4x oversampling to 192 kHz; the API therefore rejects input sample rates other than 48 kHz rather than silently applying mismatched coefficients. The FIR is evaluated independently for each channel, alongside the delayed direct-sample path. dBTP is relative to 100% full scale.

The processor retains 12 samples per channel across calls. Therefore arbitrary frame-aligned input chunks produce the same measurement as one contiguous block. Call finish() at end of stream to drain the FIR tail; it returns the trailing peak and clears the history.


## Accuracy boundary and oversampling trade-off

ITU-R BS.1770-5 Attachment 1 describes the ideal sample-grid under-read that remains even when the reconstructed waveform is sampled at an oversampled rate. For oversampling factor `n` and highest normalized input frequency `f_norm` (cycles per input sample), the magnitude of the geometric under-read bound is:

`-20 × log10(cos(π × f_norm / n))` dB.

Selected limits from the Recommendation are:

| Highest normalized frequency | 4× | 8× | 16× | 32× |
|---|---:|---:|---:|---:|
| 0.45 of the input sample rate | 0.554 dB | 0.136 dB | 0.034 dB | 0.008 dB |
| 0.50 (Nyquist) | 0.688 dB | 0.169 dB | 0.042 dB | 0.010 dB |

These are geometric sampling-grid limits, not measured accuracy guarantees for this implementation. Total error also depends on the interpolation FIR's pass-band ripple, coefficient precision, and the signal under test. The current 4-phase, 12-tap FIR must therefore be evaluated separately against reference waveforms; the theoretical table must not be used as proof that this meter satisfies every EBU tolerance or achieves a universal ±0.25 dB accuracy.

The three 32× comparisons in the project tests apply only to their explicitly selected synthetic multi-tone vectors. They are useful regression checks, not a specification for arbitrary programme material.

### Synthetic frequency/phase sweep

A deterministic regression sweep now exercises the current 4-phase, 12-tap FIR over 48 normalized frequencies from 0.01 to 0.45 cycles/input-sample, including the quarter-, sixth-, and eighth-rate reference frequencies, with eight starting phases spaced 45° apart. Each 48 kHz sine uses 0.8-FS amplitude, 64 warm-up frames, and a 2,048-frame measurement window. The reference is the exact continuous-time sine peak (0.8 FS), rather than a sample-peak estimate.

Observed synthetic sweep envelope:

| Interpolator | Prototype | Error range | Maximum absolute error | Fractional-delay MACs / input sample / channel |
|---|---|---:|---:|---:|
| Current 4× | Annex 2 example, 4 phases × 12 taps | −0.295 to +0.217 dB | 0.295 dB | 48 |
| Candidate 8× | 8 phases × 32-tap Blackman-windowed sinc | −0.108 to +0.002 dB | 0.108 dB | 256 |
| Candidate 16× | 16 phases × 32-tap Blackman-windowed sinc | −0.046 to +0.003 dB | 0.046 dB | 512 |

The 8× and 16× coefficient sets are generated only inside the JVM research test. They are not ITU/EBU reference coefficients, are not in the production audio path, and have not been measured on an Android device. MAC counts are arithmetic-work estimates for the fractional-delay filters, not CPU-time or battery measurements; they exclude other processing and runtime overhead. The sweep uses steady-state pure tones and does not establish performance for arbitrary programme material, EBU compliance, or a limiter ceiling guarantee.

The result shows a meaningful synthetic accuracy improvement as phase density increases, with a substantial arithmetic-cost increase. It is not sufficient reason to replace the existing meter or to integrate a true-peak limiter. The 4× estimator remains a research meter and the playback limiter remains sample-peak.

Before any real-time limiter integration, the next measurement work is to sweep frequency and phase against a higher-resolution reference, compare candidate 8×/16× interpolators, and profile CPU cost, allocations, latency, and sustained operation on physical Android devices. Keep the current sample-peak limiter unchanged until those gates are met.

## Validation fixtures

Unit tests cover:
- EBU Tech 3341:2023 true-peak minimum tests 15–19: quarter-rate phases 0°/45°, sixth-rate 60°, eighth-rate 67.5°, and the 1.41-FFS over-full-scale tone. The applicable sine fixtures use 10 ms fades.
- The EBU acceptance window of +0.2 / -0.4 dB around the specified dBTP values for those fixtures.
- Unsupported sample rates, non-finite input sanitization, bounded array slices, overflow-safe range validation, and source-array immutability.
- A 0.50-FS quarter-rate 45-degree sine where sample-peak under-reads the inter-sample peak.
- A 1.41-FS quarter-rate tone, verifying that the reported level can exceed 0 dBTP.
- Multi-channel independence, arbitrary chunk boundaries, end-of-stream tail handling, and reset/no-history-leak behavior.

A separate high-resolution reference regression also checks three locally synthesized, band-limited multi-tone signals. Their peaks are evaluated at 32× the base sample rate and compared with this meter using a ±0.25 dB project regression tolerance. This is an independent synthetic cross-check, not an EBU Tech 3341 case or a compliance claim.

The EBU tests are locally generated synthetic fixtures for cases 15–19, not a full certification run of the EBU test-signal pack; cases 20–23 (high-rate synthesized and downsampled signals) are not yet implemented. The estimator has not yet been benchmarked for throughput or integrated into the playback path.

## Known limitations and next gate

- This is a meter, not a true-peak limiter. No gain-control look-ahead, attack/release law, ceiling guarantee, or limiter latency is implemented.
- The current implementation is deliberately limited to 48 kHz input. It does not resample or adapt the coefficients for 44.1 kHz, 88.2 kHz, 96 kHz, or other input rates.
- No CPU, allocation, power, thermal, underrun, or physical-device measurements have been completed.
- Production integration requires block/stream continuity tests, transient-heavy programme fixtures, comparison against a high-resolution reference, and profiling before any real-time use.
- The active sample-peak limiter must remain explicitly labelled until a separately validated true-peak limiter exists.

## References

- ITU-R BS.1770-5 (11/2023), Annex 2, especially the 4x oversampling stages, FIR coefficient example and dBTP conversion: https://www.itu.int/rec/R-REC-BS.1770/en
- EBU Tech 3341 (2023), true-peak meter test signals and tolerances: https://tech.ebu.ch/publications/tech3341/
- FIR coefficient transcription and implementation discussion cross-check: https://ryukau.github.io/filter_notes/truepeak_computation/truepeak_computation.html


### Four-phase downsampling transient regression

A separate locally generated transient regression now synthesizes a 4×-rate composite signal (0.50-FS fs/6 base tone plus one fs/4 burst period), applies the project's own 33-tap Blackman-windowed anti-alias low-pass, and decimates it with each of the four possible sample offsets. The filtered waveform is **not rescaled** after filtering. Each 4× meter result is compared with an independent 32×, 65-tap windowed-sinc reference; the project regression tolerance is ±0.25 dB relative to that local reference. The test also checks that sample-peak readings vary materially across offsets while true-peak readings remain close to the reference.

This is an internal synthetic regression inspired by the structure of EBU Tech 3341:2023 cases 20–23. It is **not** an official EBU fixture, does not reproduce an official anti-alias filter or the prescribed 0.0 dBTP response, and is not an EBU compliance result. Official cases 20–23 remain outstanding as standard-conformance fixtures; the active true-peak meter remains measurement-only.

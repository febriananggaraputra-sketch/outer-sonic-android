# Oversampled true-peak measurement research

**Status:** Measurement-only prototype; not a production limiter and not a release claim.  
**Input:** Interleaved floating-point PCM in nominal full-scale units.  
**Implementation:** Four fractional-delay phases, 12 taps per phase, with per-channel history.

## Why this is separate from the limiter

The active playback limiter remains a linked-channel, instant-attack sample-peak limiter. An ordinary sample-peak detector checks only values at sample instants. A reconstructed band-limited waveform can have a larger peak between samples, so replacing the detector requires separate interpolation, gain-control/look-ahead, transient and latency validation. This prototype estimates peaks only; it does not alter the audio or change limiter behavior.

## Measurement method

The estimator uses the four-phase, 12-tap FIR example described in Annex 2 of ITU-R BS.1770-5. The standard's 48 kHz example uses 4x oversampling to 192 kHz, a low-pass interpolator and the absolute maximum; it defines dBTP relative to 100% full scale. The FIR is evaluated independently for each channel, alongside the delayed direct-sample path.

The processor retains 12 samples per channel across calls. Therefore arbitrary frame-aligned input chunks produce the same measurement as one contiguous block. Call finish() at end of stream to drain the FIR tail; it returns the trailing peak and clears the history.

## Validation fixtures

Unit tests cover:
- EBU Tech 3341 quarter-rate, sixth-rate and eighth-rate sine tests with 10 ms fades.
- EBU tolerance windows of +0.2 / -0.4 dB around the specified dBTP values.
- A 0.50-FS quarter-rate 45-degree sine where sample-peak under-reads the inter-sample peak.
- A 1.41-FS quarter-rate tone, verifying that the reported level can exceed 0 dBTP.
- Multi-channel independence, arbitrary chunk boundaries, end-of-stream tail handling, and reset/no-history-leak behavior.

The EBU sine tests are synthetic regression fixtures, not a full certification run of the EBU test-signal pack. The estimator has not yet been benchmarked for throughput or integrated into the playback path.

## Known limitations and next gate

- This is a meter, not a true-peak limiter. No gain-control look-ahead, attack/release law, ceiling guarantee, or limiter latency is implemented.
- The FIR example is a 4x measurement stage, not a proof of identical accuracy at every sample rate and content condition.
- No CPU, allocation, power, thermal, underrun, or physical-device measurements have been completed.
- Production integration requires block/stream continuity tests, transient-heavy programme fixtures, comparison against a high-resolution reference, and profiling before any real-time use.
- The active sample-peak limiter must remain explicitly labelled until a separately validated true-peak limiter exists.

## References

- ITU-R BS.1770-5 (11/2023), Annex 2, especially the 4x oversampling stages, FIR coefficient example and dBTP conversion: https://www.itu.int/rec/R-REC-BS.1770/en
- EBU Tech 3341 (2023), true-peak meter test signals and tolerances: https://tech.ebu.ch/publications/tech3341/
- FIR coefficient transcription and implementation discussion cross-check: https://ryukau.github.io/filter_notes/truepeak_computation/truepeak_computation.html

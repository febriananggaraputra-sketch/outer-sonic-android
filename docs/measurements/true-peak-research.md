# Oversampled true-peak measurement research

**Status:** Measurement-only prototype; not a production limiter and not a release claim.  
**Input:** Interleaved floating-point PCM in nominal full-scale units.  
**Implementation:** Four fractional-delay phases, 12 taps per phase, with per-channel history.

## Why this is separate from the limiter

The active playback limiter remains a linked-channel, instant-attack sample-peak limiter. An ordinary sample-peak detector checks only values at sample instants. A reconstructed band-limited waveform can have a larger peak between samples, so replacing the detector requires separate interpolation, gain-control/look-ahead, transient and latency validation. This prototype estimates peaks only; it does not alter the audio or change limiter behavior.

## Measurement method

The estimator uses the four-phase, 12-tap FIR example described in Annex 2 of ITU-R BS.1770-5. That coefficient set is tied to the standard's 48 kHz example and 4x oversampling to 192 kHz; the API therefore rejects input sample rates other than 48 kHz rather than silently applying mismatched coefficients. The FIR is evaluated independently for each channel, alongside the delayed direct-sample path. dBTP is relative to 100% full scale.

The processor retains 12 samples per channel across calls. Therefore arbitrary frame-aligned input chunks produce the same measurement as one contiguous block. Call finish() at end of stream to drain the FIR tail; it returns the trailing peak and clears the history.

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

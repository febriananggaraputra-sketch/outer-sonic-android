# Streaming true-peak limiter — guard-factor qualification

**Status:** Experimental processor only; not connected to the Internal Player chain.  
**Input path:** 48 kHz, stereo, signed PCM16.  
**Nominal configurable ceiling:** 0.92 linear.  
**Current experimental guard factor:** 0.89 of the configured ceiling (effective default target 0.8188 linear).

## Why the original guard was rejected

The streaming prototype originally reserved 1% below the configured ceiling. The 4x, 12-tap meter could report output below 0.92 while an independent test-only 16x, 32-tap Blackman-windowed-sinc estimate found a larger inter-sample peak.

CI #433 on commit `80619a8da59b370c289ea8b0666cd4ca37ddeb6a` recorded these deterministic observations:

- Three broadband-noise seeds, with the original 1% guard: worst 16x estimate was **1.0033009** against a nominal 0.92 ceiling.
- Three programme-like multiband fixtures, with the original 1% guard: 16x estimates were **0.95619553**, **0.9367913**, and **0.97282445**.
- A test-only sweep of guard factors found the first passing factor (within a 0.0015 linear tolerance) as 0.93 for seed 1, 0.90875 for seed 17, and 0.93 for seed 20261221. The worst estimate at factor 0.90875 was 0.92125005.
- At factor 0.89, the worst estimate across those three broadband seeds was **0.9022925**.

These results expose a real under-read in the original 1% guard for the selected fixtures. They do not establish a universal guard for arbitrary programme material.

## Qualification change

The experimental processor now exposes `DEFAULT_TRUE_PEAK_GUARD_FACTOR = 0.89`. The regression suite verifies the new default against:
- Three deterministic broadband-noise seeds, both whole-buffer and fragmented-buffer processing.
- Three programme-like, multiband transient seeds.
- Five composite OS ULTRA mid/side fixtures.
- Ten deterministic near-Nyquist multitone phase seeds, with an independent 16x estimate of the bit-identical output across whole and fragmented chunk layouts.
- Five band-limited multitone-noise scenarios spanning low, mid, presence, high, and near-Nyquist bands, including correlated, uncorrelated, and inverted stereo relationships. Each is checked across three chunk layouts and against the test-only 16x estimate.
- A dedicated near-Nyquist stream-tail fixture and isolated transients at stream/buffer boundaries, each checked against the test-only 16x estimate.
- Existing chunk-boundary and end-of-stream correctness cases.
- A retained legacy regression showing that the former 1% factor can still fail the 16x test-only cross-check even while the 4x detector reading is below the nominal ceiling.

The band-limited multitone-noise fixtures use deterministic tone banks to provide repeatable spectral-band and inter-channel-correlation stress. They are synthetic signal tests, not programme recordings or perceptual references.

The test-only 16x/32-tap estimator is a local numerical cross-check, not a standards-certified true-peak meter. The 0.89 factor is a conservative candidate for the current synthetic corpus, not proof of a ceiling for all audio.

## Explicit non-goals and remaining gates

- Do not connect this processor to the Internal Player playback chain in this change.
- No HRTF, binaural, Dolby Atmos, multichannel, or system-wide audio claim is implied.
- Unsupported sample rates, channel layouts, or encodings remain outside this processor's supported contract.
- AndroidX benchmark code compiling in CI is not a physical CPU/latency measurement.
- Physical 48 kHz playback, processor CPU/allocations, end-to-end latency, transient integrity, audible pumping, thermal behavior, and level-matched listening remain outstanding.
- A later integration change must demonstrate format fallback, buffering/EOS correctness in the actual Media3 sink, and acceptable physical-device performance before enabling the limiter in production playback.

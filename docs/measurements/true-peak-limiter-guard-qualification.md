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


## Full Internal Player EQ + OS ULTRA chain characterization — CI verified

A follow-up regression test exercises the production Internal Player DSP order before the experimental limiter candidate:

1. `TenBandEqualizerProcessor` with graphic EQ, Bass/Vocal/Treble tone stages, and three PEQ filters.
2. `OsVirtualSurroundProcessor` at 100% intensity using General Stereo, Headphones / TWS, and Stereo Speakers output profiles.
3. The experimental `TruePeakLimiterAudioProcessor` as a test-only downstream candidate, not as a production playback stage.

The test matrix contains three synthetic mid/side fixtures, two EQ scenes (balanced/detail with Auto Headroom enabled, and impact/presence with manual headroom disabled), and all three OS ULTRA output profiles: 18 deterministic combinations. Each output is checked for frame-count preservation, the production 4x FIR true-peak meter, and the independent test-only 16x/32-tap Blackman-windowed-sinc estimate. A separate regression compares whole-buffer and fragmented-buffer output across the complete EQ + OS ULTRA + candidate-limiter sequence.

### CI #450 result

GitHub Actions run [#450](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51280623912) completed successfully on the test-source commit `474f07ab5dff278665bb547e8b2336be1dcd9dd5` (push event, 2026-12-23). Its JUnit XML artifacts were downloaded and parsed independently:

- Audio Engine JVM: **155 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **317 passed, 0 failed, 0 errors, 0 skipped**.

The new full-chain test reports 18/18 scenario combinations. The worst test-only 16x estimate before the candidate limiter was **1.1202228**; the worst estimate after it was **0.83343935**. Maximum observed gain reduction was **2.6222644 dB**. Both the 4x production meter and test-only 16x estimate stayed within the test's configured ceiling tolerance for all 18 combinations. The independent chunk-invariance test also passed.

**Important guard-target distinction:** the default internal guard target is `0.92 × 0.89 = 0.8188`. The worst post-limiter 16x estimate in this full-chain matrix (`0.83343935`) is approximately **0.154 dB above that guarded target**, although it remains approximately **0.86 dB below the nominal 0.92 ceiling**. The test assertion checks the nominal ceiling plus its 0.0015 tolerance; it does **not** assert that the independent 16x estimate remains below 0.8188. Therefore these 18 cases support only the narrower conclusion that the candidate stayed below the nominal ceiling for this synthetic corpus. They do not show that the 0.89 factor is a hard bound or that the guarded target is consistently met. A further full-chain guard-factor/detector-window sweep is a required qualification gate before any production integration.

The workflow successfully completed Debug APK, unsigned Release APK, and Audio Engine benchmark APK packaging, along with Compose UI emulator tests. These are CI build/emulator results, not physical-device acoustic or timing benchmarks. The PR's final documentation-record commit is documentation-only; the tested Kotlin source is unchanged from the validated commit above.

The fixtures remain synthetic and limited to 48 kHz stereo PCM16. The 16x estimator is a local numerical cross-check, not a standards-certified true-peak meter. The results do not certify arbitrary programme audio, downstream reconstruction, acoustic output, or physical-device cost. The limiter is still **not connected** to the Internal Player. Physical 48 kHz playback, CPU/allocations, end-to-end latency, transient integrity, audible pumping, thermal behavior, and level-matched listening remain outstanding.


## Full-chain guard-factor and detector-window sweep — CI #457 verified

A follow-up characterization adds an **internal-only secondary constructor** for detector-window offsets on the experimental limiter. The public constructor and production default remain the legacy detector range of offsets **3..10** within the fixed 10-frame look-ahead horizon. Tests verify that an explicitly configured 3..10 window is bit-identical to the public default and that invalid ranges are rejected.

The stress sweep renders the full DSP order (TenBand EQ with the manual impact/presence scene → OS ULTRA at 100% intensity) for three synthetic mid/side fixtures across all three OS ULTRA output profiles: nine prepared source scenarios. It tests 16 limiter configurations:

- Guard factors: **0.89, 0.87, 0.85, 0.83**.
- Detector windows: **0..10, 2..10, 3..10 (current default), and 3..9**.
- Total: **16 configurations × 9 full-chain scenarios = 144 limiter runs**.

### CI #457 and JUnit

GitHub Actions [run #457](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51287837622) succeeded on sweep commit `5929247cddb52e7b2492af7ae2763233e660db25`. Its JUnit XML was downloaded and independently parsed:

- Audio Engine JVM: **158 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **320 passed, 0 failed, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **25 methods**, including all three new sweep/default-compatibility/window-validation tests.

The 144-run sweep produced these worst-case ranges across the four detector windows:

| Guard factor | Worst 4x range | Worst test-only 16x range | Nominal ceiling | Own guard target | Max gain reduction |
|---:|---:|---:|---:|---:|---:|
| 0.89 | 0.818842–0.818850 | 0.828313–0.828317 | 9/9 pass | 3/9 pass | 2.6223 dB |
| 0.87 | 0.800466–0.800473 | 0.809705–0.809707 | 9/9 pass | 3/9 pass | 2.8197 dB |
| 0.85 | 0.782067–0.782072 | 0.791062–0.791064 | 9/9 pass | 3/9 pass | 3.0217 dB |
| 0.83 | 0.763736–0.763749 | 0.772462–0.772465 | 9/9 pass | 3/9 pass | 3.2285 dB |

Pass counts use the existing **0.0015 linear tolerance**. Every configuration kept all nine scenarios below the nominal 0.92 ceiling. However, only three of nine scenarios per configuration met that configuration's stricter `0.92 × guardFactor` target. The worst 16x estimate was approximately **0.100 dB above** the matching guard target for every guard factor.

Changing the detector window had a negligible effect: worst-case 16x values varied by only a few millionths across the four windows. Lowering the guard factor reduced absolute output and increased gain reduction, but the relative overshoot above each configuration's own guard target remained approximately 1.16%. This indicates that detector-window selection alone does not resolve the measured 4x-to-16x discrepancy on this corpus. It does **not** establish that the test-only 16x estimator is a certified or authoritative true-peak meter.

### Interpretation and remaining gates

- Keep the public default guard at 0.89 and detector window at 3..10 for now; this sweep does not justify changing either default.
- A separate detector-response/compensation characterization is needed before treating the internal guard target as met.
- The 16x/32-tap estimator remains a local numerical cross-check, not a standards-certified true-peak meter.
- The source remains 48 kHz stereo PCM16 synthetic material. These results do not qualify arbitrary programme audio, inter-sample reconstruction on real DACs, acoustics, or physical-device cost.
- The limiter remains **not connected** to the Internal Player. Physical playback, CPU/allocations, latency, audible pumping, transient integrity, thermal behavior, and level-matched listening remain outstanding.

The follow-up constructor-visibility refactor keeps detector sweep controls internal while preserving the public constructor's original default behavior. GitHub Actions [run #460](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51290056098) succeeded on source commit `419fc65b447cdb73be95ed802ed0915186379f20`. Its independently parsed JUnit reports **158 Audio Engine JVM + 115 App JVM + 47 Android API 35 emulator = 320 passed, 0 failures, 0 errors, 0 skipped**. The run also completed Debug APK, unsigned Release APK, Audio Engine benchmark APK, and Compose UI emulator steps successfully. The documentation-only follow-up commit does not change the validated Kotlin source.


## Higher-resolution true-peak reference convergence — pending CI

The prior full-chain guard/window sweep found a repeatable difference between the production 4x FIR reading and the test-only 16x/32-tap Blackman-windowed-sinc estimate. Before changing limiter detector gain, this follow-up characterizes the numerical references at higher interpolation resolution.

The pure-sinusoid frequency/phase study now compares:
- Production 4x / 12-tap FIR meter.
- Test-only 8x / 32-tap and 16x / 32-tap Blackman-windowed-sinc candidates.
- Test-only 32x / 64-tap and 64x / 96-tap Blackman-windowed-sinc candidates.

The higher-resolution candidates are checked against the known sinusoid amplitude over the same deterministic frequency grid and eight start phases. The full-chain test then renders three synthetic mid/side fixtures through TenBand EQ → OS ULTRA at 100% using all three output profiles (nine cases), applies the unchanged experimental limiter defaults, and compares pre/post output using the 4x production meter and 16x/32x test-only estimators.

For every case the test verifies frame preservation and finite readings, records the 4x, 16x, and 32x readings, compares the 16x and 32x estimate in dB, and counts 32x outputs below both the nominal 0.92 ceiling and the internal 0.8188 target. This study is intended to distinguish a low-resolution measurement discrepancy from limiter behavior; it does not apply detector compensation or change any DSP coefficients.

The 32x/64-tap and 64x/96-tap windowed-sinc estimates remain test-only numerical candidates. Even if they converge closely on this synthetic corpus, they are not standards-certified meters and do not replace a validated true-peak implementation or physical output qualification. The limiter remains disconnected from the Internal Player. CI/JUnit and exact numerical outputs are pending.


## Full-chain 64x/96-tap reference check — pending CI

The prior 9-case full-chain comparison showed a maximum 16x/32-tap versus 32x/64-tap difference of 0.03436 dB. The analytic sinusoid sweep showed that a 64x/96-tap Blackman-windowed-sinc candidate was closer to the known continuous-time sinusoid amplitude, but that steady-state result does not establish convergence on transient EQ + OS ULTRA output.

This follow-up renders the same three synthetic fixtures through TenBand EQ → OS ULTRA (100%, all three output profiles), applies the unchanged experimental limiter defaults, then measures each output with 16x/32-tap, 32x/64-tap, and 64x/96-tap test-only interpolators.

The test records the maximum 16x, 32x, and 64x estimate, the maximum 32x-to-64x difference in dB, and the number of cases below the nominal 0.92 ceiling and internal 0.8188 guard target. It asserts finite readings, frame preservation, and that all nine 64x/96-tap outputs stay below the nominal ceiling. It does not assert guard-target compliance in advance; the measured count is the result under investigation.

The 64x/96-tap interpolation remains a local numerical reference candidate, not a standards-certified true-peak meter. The corpus remains synthetic 48 kHz stereo PCM16 and cannot establish arbitrary-programme, reconstruction-filter, DAC, acoustic, or physical-device guarantees. No detector compensation, guard-factor change, or production DSP/wiring change is included. CI/JUnit and exact numerical values are pending.

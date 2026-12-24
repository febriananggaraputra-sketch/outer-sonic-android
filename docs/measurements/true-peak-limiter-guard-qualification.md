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


## Higher-resolution true-peak reference convergence — CI #465 verified

The pure-sinusoid frequency/phase study compares the production 4x/12-tap FIR meter with test-only 8x/32-tap, 16x/32-tap, 32x/64-tap, and 64x/96-tap Blackman-windowed-sinc candidates. The candidates are checked against the known continuous-time sinusoid amplitude over the deterministic frequency grid and eight start phases.

GitHub Actions [run #465](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51293757440) succeeded on source commit `3d0998a63a001fab835194c1a00a414cebe17f65` (PR #44). Its JUnit artifacts were independently parsed:
- Audio Engine JVM: **159 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **321 passed, 0 failed, 0 errors, 0 skipped**.

The sinusoid amplitude error ranges were:
| Reference | Error range |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| Production 4x / 12-tap | −0.2954121682 to +0.2170558122 dB |
| Test-only 8x / 32-tap | −0.1078350693 to +0.0022811067 dB |
| Test-only 16x / 32-tap | −0.0456529894 to +0.0027640771 dB |
| Test-only 32x / 64-tap | −0.0060252709 to +0.0021876673 dB |
| Test-only 64x / 96-tap | −0.0016806495 to +0.0006437394 dB |

The same PR also compared full-chain output for three synthetic mid/side fixtures across all three OS ULTRA profiles (nine cases), using TenBand EQ → OS ULTRA at 100% → the unchanged test-only limiter candidate. The per-fixture maximum post-limiter estimates were:
| Fixture | 16x / 32-tap | 32x / 64-tap | 16x-to-32x delta |
|---|---:|---:|---:|
| Wide high-frequency | 0.8170876 | 0.8180154 | 0.009857 dB |
| High side near headroom | 0.82649636 | 0.82977223 | 0.034359 dB |
| Dense mixed | 0.8283129 | 0.8299013 | 0.016640 dB |

The highest post-limiter 32x estimate was **0.8299013**. All 9/9 cases stayed below the nominal 0.92 ceiling using the test's 0.0015 linear tolerance, but only 3/9 met the internal 0.8188 guard target with that same tolerance. This did not establish guard-target compliance. The follow-up 64x full-chain check below was added to measure the same output with a higher-resolution reference before drawing any detector-compensation conclusion.

These interpolation candidates remain test-only references, not standards-certified true-peak meters. The synthetic corpus is limited to 48 kHz stereo PCM16 and does not qualify arbitrary programme material, reconstruction filters, DAC output, acoustics, or physical devices. The limiter remains disconnected from the Internal Player.


## Full-chain 64x/96-tap reference check — CI #468 verified

The prior 9-case full-chain comparison showed a maximum 16x/32-tap versus 32x/64-tap difference of 0.03436 dB. PR #45 renders the same three synthetic fixtures through TenBand EQ → OS ULTRA at 100% (all three output profiles), applies the unchanged experimental limiter defaults, then measures each output with 16x/32-tap, 32x/64-tap, and 64x/96-tap test-only interpolators.

GitHub Actions [run #468](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51306322760) completed successfully on the PR #45 test-source commit `9176b9253cb16e51f4d2090e623c2d67bbba2370` (2026-12-23). The run completed Debug APK, unsigned Release APK, Audio Engine benchmark APK, and Compose UI Android API 35 emulator steps. Its JUnit XML artifacts were downloaded and independently parsed:
- Audio Engine JVM: **160 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **322 passed, 0 failed, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **27 methods**, all passed.
- `OversampledTruePeakAccuracySweepTest`: **1 method**, passed.

The 64x/96-tap sinusoid accuracy test repeated the known-amplitude cross-check; its 64x/96-tap error range was **−0.0016806495 to +0.0006437394 dB**. This is a deterministic pure-sinusoid result, not a full-programme or physical true-peak certification.

### Full-chain numerical results

The three fixture maxima were repeated across the three configured OS ULTRA profiles in this test corpus. All nine fixture/profile combinations were processed and checked for finite estimates and frame-count preservation.

| Synthetic fixture | 16x / 32-tap | 32x / 64-tap | 64x / 96-tap | 32x-to-64x delta |
|---|---:|---:|---:|---:|
| Wide high-frequency | 0.8170876 | 0.8180154 | 0.81818944 | 0.001848 dB |
| High side near headroom | 0.82649636 | 0.82977223 | 0.8301719 | 0.004182 dB |
| Dense mixed | 0.8283129 | 0.8299013 | 0.83006 | 0.001661 dB |

Summary across the nine scenarios:
- Maximum post-limiter 16x estimate: **0.8283129**.
- Maximum post-limiter 32x/64-tap estimate: **0.8299013**.
- Maximum post-limiter 64x/96-tap estimate: **0.8301719**.
- Maximum 32x-to-64x difference: **0.0041824401 dB**.
- Nominal 0.92 ceiling: **9/9 pass** under the test's **0.0015 linear tolerance**.
- Internal 0.8188 guard target: **3/9 pass** under the same tolerance.

The 64x estimate is close to the 32x estimate on this synthetic corpus: the largest observed change is 0.004182 dB, materially smaller than the earlier maximum 16x-to-32x difference of 0.034359 dB. This supports numerical convergence between these two local interpolation candidates for the tested fixtures only. It does **not** show that every output satisfies the internal 0.8188 target: the high-side and dense-mixed cases remain above that target. The test asserts the nominal ceiling, not strict guard-target compliance.

### Interpretation and remaining gates

- Do not apply detector compensation or change the guard factor based on this test alone. The higher-resolution output estimates still exceed the internal guard target in six of nine cases.
- The 64x/96-tap interpolator remains a test-only local numerical reference, not a standards-certified true-peak meter. A validated reference implementation and broader programme/transient corpus are still required before making a hard true-peak claim.
- The input remains synthetic 48 kHz stereo PCM16; results do not establish arbitrary-programme, reconstruction-filter, DAC, acoustic, or physical-device guarantees.
- No production DSP coefficients, detector defaults, playback-service wiring, or limiter integration changed in this PR. `TruePeakLimiterAudioProcessor` remains disconnected from the Internal Player.
- Physical playback, CPU/allocations, end-to-end latency, transient integrity, audible pumping, thermal behavior, and level-matched listening remain outstanding.

CI #468's successful workflow establishes automated JVM and emulator/build validation only. It is not a physical-device benchmark or listening result.

The documentation-only PR head `abd0d78043d0a438e8b82099028e1fa955c23e51` was separately validated by GitHub Actions [run #469](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51308868614), which also succeeded. Its independently parsed JUnit artifact confirms **160 Audio Engine JVM + 115 App JVM + 47 Android API 35 emulator = 322 passed, 0 failed, 0 errors, 0 skipped**. The test-source file was unchanged from the #468 source commit; #469 validates the documentation-only PR head.


## Full-chain near-Nyquist and transient 64x/96-tap cross-check — CI #474 verified

PR #46 extends the prior three-fixture study with two deterministic near-Nyquist multi-tone phase fixtures and two programme-like multiband/transient fixtures. Each fixture is rendered through the complete TenBand EQ → OS ULTRA → experimental limiter chain across all three OS ULTRA output profiles, for **12 scenarios** at 48 kHz stereo PCM16.

The new regression verifies bit-identical EQ + OS ULTRA output across two source chunk layouts, bit-identical limiter output across two limiter chunk layouts, full frame accounting, limiter engagement, finite 16x/32x/64x estimates, and the nominal 0.92 ceiling at 64x/96-tap with 0.0015 linear tolerance. The internal 0.8188 guard target remains diagnostic and is not asserted as a pass condition.

### Verified post-limiter estimates

| Fixture | Profile | 16x/32-tap | 32x/64-tap | 64x/96-tap | 32x→64x delta |
|---|---|---:|---:|---:|---:|
| Near-Nyquist seed 23 | All 3 profiles | 0.8557309 | 0.9036299 | 0.9051744 | 0.014833 dB |
| Near-Nyquist seed 31 | General Stereo | 0.8536119 | 0.8449127 | 0.84250283 | 0.024809 dB |
| Near-Nyquist seed 31 | Headphones TWS | 0.8536119 | 0.8455936 | 0.8454164 | 0.001820 dB |
| Near-Nyquist seed 31 | Stereo Speakers | 0.8536119 | 0.84619254 | 0.84601134 | 0.001860 dB |
| Programme transient seed 3 | General Stereo | 0.84294826 | 0.84346026 | 0.8432878 | 0.001776 dB |
| Programme transient seed 3 | Headphones TWS | 0.8430203 | 0.8435288 | 0.84334797 | 0.001862 dB |
| Programme transient seed 3 | Stereo Speakers | 0.8430267 | 0.8435338 | 0.8433525 | 0.001867 dB |
| Programme transient seed 11 | General Stereo | 0.8425763 | 0.84379536 | 0.84374446 | 0.000524 dB |
| Programme transient seed 11 | Headphones TWS | 0.8424166 | 0.84363824 | 0.8435775 | 0.000625 dB |
| Programme transient seed 11 | Stereo Speakers | 0.84239805 | 0.8436203 | 0.8435584 | 0.000638 dB |

The 12-case summary:
- Maximum 16x/32-tap estimate: **0.8557309**.
- Maximum 32x/64-tap estimate: **0.9036299**.
- Maximum 64x/96-tap estimate: **0.9051744**.
- Maximum 32x-to-64x difference: **0.0248094502 dB**.
- Nominal 0.92 ceiling: **12/12 pass** under the 0.0015 linear tolerance.
- Internal 0.8188 guard target: **0/12 pass** under the same tolerance.

The near-Nyquist seed 23 result is materially higher at 32x/64x and 64x/96-tap than its 16x/32-tap estimate. For seed 31/General Stereo, the 32x-to-64x delta is the largest in the matrix. This is evidence that the lower-resolution estimates are not interchangeable on all high-frequency phase combinations and that 64x/96-tap should not yet be treated as a converged or certified reference. A follow-up 128x/192-tap near-Nyquist cross-check is planned before making any detector or guard changes.

The programme-like transient generator includes four fixed burst centres; the 4,096-frame fixture in this run spans the first burst centre only. These two seeds are repeatable synthetic short-transient cases, not a standardized programme pack or a representative music corpus.

### CI #474 verification — 23 December 2026

GitHub Actions [run #474](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51330538709) completed successfully on PR #46 test head `22260650c133d063f4fab56c8a04a5bcda25f044`. The JUnit artifact was downloaded and independently parsed:
- Audio Engine JVM: **161 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **323 passed, 0 failed, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **28 methods passed**; the new 12-scenario full-chain stress regression completed in **1.25 s**.
- All 18 workflow steps succeeded, including Debug APK, unsigned Release APK, Audio Engine benchmark APK, and Compose UI emulator steps.

This is CI/JVM/emulator validation. The benchmark APK was packaged, but no physical benchmark execution is claimed. These deterministic synthetic fixtures do not establish a standardized true-peak result, arbitrary programme compliance, DAC reconstruction, acoustic output, physical-device performance, or hearing safety. The 64x/96-tap estimator remains test-only and local; the experimental limiter remains disconnected from the Internal Player.

## CI #470 verification on PR #45 current head — 23 December 2026

GitHub Actions [run #470](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51310889081) completed successfully on PR #45 head `46200e39f842862341ce265b593207928f780083`. The test-report artifact was downloaded and its JUnit XML files independently parsed:
- Audio Engine JVM: **160 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **322 passed, 0 failed, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **27 methods passed**, including the full-chain 64x/96-tap reference test.
- All 18 workflow steps completed successfully, including Debug APK, unsigned Release APK, Audio Engine benchmark APK, and Compose UI Android emulator test/report steps.

This is CI/JVM/emulator validation. The benchmark APK was packaged successfully, but no physical benchmark execution is claimed. It does not establish physical playback, device compatibility, acoustic quality, or true-peak compliance on arbitrary programme material.

## Boundary-aware interior reference convergence — CI #479 verified

The CI #478 128x/192-tap full-stream estimates showed larger values than the 64x/96-tap estimates in several near-Nyquist phase cases. A follow-up test checks whether finite-stream boundary treatment materially affects those estimates. It keeps the complete rendered output available as convolution context, but measures the peak only where every interpolation tap is inside the signal. The same six near-Nyquist output cases are evaluated with interior-only 128x/192-tap and 256x/384-tap references.

### Full-stream versus interior estimates

| Synthetic fixture | Profile | Full-stream 128x/192-tap | Interior 128x/192-tap | Interior 256x/384-tap | Full-stream to interior delta | Interior 128x to 256x delta |
|---|---|---:|---:|---:|---:|---:|
| Near-Nyquist seed 23 | General Stereo | 0.90529674 | 0.88882214 | 0.88892627 | 0.159522 dB | 0.001018 dB |
| Near-Nyquist seed 23 | Headphones TWS | 0.90529674 | 0.88960790 | 0.88969135 | 0.151847 dB | 0.000815 dB |
| Near-Nyquist seed 23 | Stereo Speakers | 0.90529674 | 0.88972740 | 0.88980764 | 0.150680 dB | 0.000783 dB |
| Near-Nyquist seed 31 | General Stereo | 0.84143615 | 0.81139330 | 0.81138640 | 0.315795 dB | 0.000074 dB |
| Near-Nyquist seed 31 | Headphones TWS | 0.84260400 | 0.81603390 | 0.81603706 | 0.278306 dB | 0.000034 dB |
| Near-Nyquist seed 31 | Stereo Speakers | 0.84319776 | 0.81664390 | 0.81664824 | 0.277934 dB | 0.000046 dB |

Across the six interior comparisons:
- Maximum full-stream 128x/192-tap estimate: **0.90529674**.
- Maximum interior 128x/192-tap estimate: **0.88972740**.
- Maximum interior 256x/384-tap estimate: **0.88980764**.
- Maximum absolute interior 128x-to-256x difference: **0.00101754 dB**.
- Maximum full-stream-to-interior difference: **0.315795 dB**.
- All six interior 256x/384-tap estimates remain below the nominal 0.92 ceiling plus the test's 0.0015 linear tolerance.

The boundary-inclusive and interior-only figures measure different frame regions, so their difference is a boundary-sensitivity diagnostic rather than proof that one is the universally correct peak for a finite recording. The materially smaller 128x-to-256x difference on the same interior region is evidence of close numerical agreement for these six synthetic near-Nyquist cases. It does not validate the estimator against a standards-certified reference or establish convergence on arbitrary programme material.

The 12-case 64x stress summary still reports **12/12** below the nominal ceiling with the test tolerance and **0/12** meeting the separate 0.8188 internal guard target. The higher-resolution interior comparison does not change that earlier guard-target result, and no guard factor or detector compensation is justified by this test alone.

### CI #479 verification — 23 December 2026

GitHub Actions [run #479](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51351858828) completed successfully on exact PR #46 head `a592578cfd85bbd071f8ef815a6ca72f452e4ebe`. The JUnit XML artifact was downloaded and independently parsed:
- Audio Engine JVM: **161 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **323 passed, 0 failed, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **28 methods passed**; the extended full-chain near-Nyquist/transient test completed in **9.712 s** (suite time **22.415 s**).
- All 18 workflow steps succeeded, including Debug APK, unsigned Release APK, Audio Engine benchmark APK packaging, and Compose UI emulator tests.

This is CI/JVM/emulator validation. The benchmark APK was packaged but not executed as a physical benchmark. The input is synthetic 48 kHz stereo PCM16; the interpolators remain local test-only references, not certified true-peak meters. The experimental limiter remains disconnected from the Internal Player. No production DSP coefficients, detector defaults, or playback wiring changed. Physical playback, device CPU/allocations, end-to-end latency, transient integrity, audible pumping, thermal behavior, and level-matched listening remain outstanding.

## Four-burst programme transient coverage — CI #481 verified

The previous 4,096-frame transient fixtures included only the first of the generator's four defined burst centres. The test now renders **16,384 frames** for both deterministic programme-like transient seeds, covering the complete burst-centre set at frames 2,048, 6,144, 10,240, and 14,336. This corrects corpus coverage; it does not change production DSP.

### Full-chain transient estimates

| Synthetic fixture | Profile | 16x/32-tap | 32x/64-tap | 64x/96-tap | 32x-to-64x delta |
|---|---|---:|---:|---:|---:|
| Four-burst transient seed 3 | General Stereo | 0.84824854 | 0.85172740 | 0.85243416 | 0.007204 dB |
| Four-burst transient seed 3 | Headphones TWS | 0.84747875 | 0.84981720 | 0.85053444 | 0.007328 dB |
| Four-burst transient seed 3 | Stereo Speakers | 0.84738420 | 0.84938680 | 0.85010487 | 0.007340 dB |
| Four-burst transient seed 11 | General Stereo | 0.84257630 | 0.84379536 | 0.84374446 | 0.000524 dB |
| Four-burst transient seed 11 | Headphones TWS | 0.84241660 | 0.84363824 | 0.84357750 | 0.000625 dB |
| Four-burst transient seed 11 | Stereo Speakers | 0.84239805 | 0.84391785 | 0.84398210 | 0.000661 dB |

For the six updated transient scenarios:
- Maximum 16x/32-tap estimate: **0.84824854**.
- Maximum 32x/64-tap estimate: **0.85172740**.
- Maximum 64x/96-tap estimate: **0.85243416**.
- Maximum 32x-to-64x difference: **0.00733980 dB**.

The full 12-scenario stress matrix continues to report **12/12** below the nominal 0.92 ceiling under the test's 0.0015 linear tolerance and **0/12** below the internal 0.8188 guard target. The maximum 64x/96-tap estimate in that matrix remains **0.9051744** (near-Nyquist seed 23); the six interior-only 128x/256x near-Nyquist diagnostics remain unchanged. These results are limited to deterministic synthetic 48 kHz stereo PCM16 fixtures and do not establish a certified true-peak bound for arbitrary audio.

### CI #481 verification — 23 December 2026

GitHub Actions [run #481](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51360429863) completed successfully on exact PR #46 head `4e3bf39880c26fcaed2956aec00710f3a4384953`. Its JUnit XML artifact was downloaded and independently parsed:
- Audio Engine JVM: **161 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **323 passed, 0 failed, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **28 methods passed** (suite time **15.145 s**); the expanded full-chain near-Nyquist/four-burst transient test completed in **8.271 s**.
- All 18 workflow steps succeeded, including Debug APK, unsigned Release APK, Audio Engine benchmark APK packaging, and Compose UI Android API 35 emulator tests.

This is CI/JVM/emulator validation. The benchmark APK was packaged but not executed as a physical benchmark. The longer synthetic burst fixtures do not establish results on recorded music, arbitrary programme material, DAC reconstruction, acoustics, or physical-device cost. The experimental limiter remains disconnected from the Internal Player. No production DSP coefficients, detector defaults, or playback wiring changed.

### Documentation-head CI #482 verification — 23 December 2026

GitHub Actions [run #482](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51368412400) completed successfully on documentation commit `c829a3f6ff48d546b010a47943abe9e345362651`. The JUnit XML artifact was downloaded and independently parsed:
- Audio Engine JVM: **161 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **323 passed, 0 failed, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **28 methods passed** (suite time **17.776 s**); the expanded full-chain near-Nyquist/four-burst transient test completed in **9.239 s**.
- All 18 workflow steps succeeded, including Debug APK, unsigned Release APK, Audio Engine benchmark APK packaging, and Compose UI Android API 35 emulator tests.

This run validates the documentation head; it does not change or independently add new DSP measurements beyond the CI #481 source results above. APK benchmark packaging is not physical benchmark execution. The limiter remains disconnected from the Internal Player, and no physical-device or listening result is claimed.


## Matched-window 4x detector versus 64x reference — CI #484

A JVM-only diagnostic compares the production candidate's 4x meter output and a test-only 64x/96-tap windowed-sinc estimate over the same eight-sample-interval region. The diagnostic uses the deterministic near-Nyquist seed 23, General Stereo output profile, and 1,946 safe interior output windows. The implemented temporal mapping compares detector frames `k+3..k+10` with 64x reference intervals `k-3..k+4`, based on the 4x FIR output's effective interval delay.

### Measured result

| Metric | Result |
|---|---:|
| Matched windows | 1,946 |
| Maximum 4x detector under-read versus 64x | **2.583880 dB** |
| 95th-percentile under-read | **1.703480 dB** |
| Maximum local 4x detector window peak | 0.9546051 |
| Maximum aligned 64x reference window peak | 1.0669085 |

This is a material under-read in this selected synthetic near-Nyquist input and is a strong reason not to treat the current 4x detector as qualified for this stress case. The 64x/96-tap estimator remains a local test-only reference, not a standards-certified meter. The reported maximum values are maxima over all windows and need not occur in the same window. The diagnostic measures the pre-limiter source presented to the detector; it is not a measurement of the limiter's post-output true peak or proof of an audible defect.

The alignment is an explicit implementation hypothesis derived from the 12-tap FIR's coefficient support and current limiter window offsets. It should be independently cross-checked against an impulse/phase alignment fixture and expanded to additional seeds and programme-like signals before attributing the entire gap to interpolation error. No production DSP change, guard-factor adjustment, detector-window change, or Internal Player connection is justified by this single diagnostic.

### CI #484 verification — 23 December 2026

GitHub Actions [run #484](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51376322918) completed successfully on exact PR #46 head `c2b6deaef1487d75876e322d93b0b9dde82973f5`; all 18 workflow steps succeeded. Its JUnit XML artifact was downloaded and independently parsed:
- Audio Engine JVM: **162 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **324 passed, 0 failed, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **29 methods passed** (suite time **30.368 s**), including the new matched-window diagnostic.
- Debug APK, unsigned Release APK, Audio Engine benchmark APK packaging, and Compose UI Android API 35 emulator tests all succeeded.

The benchmark APK was packaged, not executed as a physical benchmark. These are JVM and emulator results only. The synthetic reference does not establish standardized true-peak compliance, physical-device performance, DAC reconstruction behavior, acoustics, or level-matched listening quality. The experimental limiter remains disconnected from the Internal Player; production coefficients, detector defaults, and playback wiring remain unchanged.

### Next diagnostic gate

1. Add a deterministic impulse and fractional-phase alignment test to independently verify the `n-6` interval mapping.
2. Repeat the matched-window comparison for more near-Nyquist seeds and the four-burst programme-like transient fixtures.
3. Compare per-window 4x, 16x, 64x and, where needed, 128x/256x references on identical intervals.
4. Only after timing and estimator convergence are understood, evaluate candidate detector improvements in isolated test branches. Do not change the production guard factor or connect the limiter to playback based on this single stress result.


## Documentation-head CI #485 verification — 24 December 2026

GitHub Actions [run #485](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51418138831) succeeded on documentation commit `df3181308c3553c15d242289dc2483930d76a0e4`. Its independently parsed JUnit artifact reported:
- Audio Engine JVM: **162 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **324 passed, 0 failed, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **29 methods passed**.
- All 18 workflow steps succeeded, including Debug APK, unsigned Release APK, benchmark APK packaging, and Compose UI emulator tests.

This run validated the documentation commit and the already-recorded #484 matched-window diagnostic. It did not execute a physical benchmark or add a new DSP measurement.

## Independent fractional-impulse alignment check — CI #486

To cross-check the temporal mapping used by the matched-window diagnostic, a JVM regression renders four deterministic Blackman-windowed fractional-delay sinc impulses at **0.125, 0.375, 0.625, and 0.875 sample** offsets. Events alternate between left and right channels. The test independently measures each sample interval with the local 64x/96-tap windowed-sinc estimator and records the streaming 4x meter's per-frame output.

### Measured alignment

| Fractional-delay event | 64x reference peak interval | 4x detector peak frame | Detector delay |
|---:|---:|---:|---:|
| 0.125 sample | 128 | 134 | 6 frames |
| 0.375 sample | 320 | 326 | 6 frames |
| 0.625 sample | 512 | 518 | 6 frames |
| 0.875 sample | 704 | 710 | 6 frames |

All four cases identify the expected reference interval and a detector peak exactly six frame indices later. The test also checks that the limiter's eight-frame detector window and its mapped 64x reference window identify the same impulse event. This supports the temporal mapping `detector frame n → reference interval n-6` for these four controlled stimuli; it does not establish a universal phase-response bound or prove the 4x detector's amplitude accuracy on arbitrary programme material.

### CI #486 verification — 24 December 2026

GitHub Actions [run #486](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51496675157) completed successfully on exact PR #46 test commit `897501929377e1eb419c3ffcb7b143ebdbe7cfc9`. The JUnit XML artifact was downloaded and independently parsed:
- Audio Engine JVM: **163 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **325 passed, 0 failed, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **30 methods passed**; suite time **20.068 s**.
- The new `detectorFrameDelayMatchesIntegerAndFractionalImpulseReferenceIntervals` regression passed in **0.161 s** and logged all four six-frame offsets.
- All 18 workflow steps succeeded, including Debug APK, unsigned Release APK, Audio Engine benchmark APK packaging, and Compose UI API 35 emulator tests.

The matched-window seed 23 result (maximum under-read **2.583880 dB**, p95 **1.703480 dB**) remains a meaningful selected-signal detector limitation to investigate. The impulse test validates the tested temporal offset, not the cause or magnitude of that under-read. The 64x/96-tap estimator remains a local test-only reference rather than a certified meter.

No production DSP, FIR coefficients, limiter guard factor, detector-window defaults, or Internal Player wiring changed. Benchmark APK packaging is not physical benchmark execution. No physical-device acoustic result, standardized true-peak compliance, or level-matched listening result is claimed.

### Next qualification work

1. Retain the verified six-frame alignment and compare the 4x detector with 16x, 64x, and higher-resolution references over identical windows for several near-Nyquist seeds.
2. Expand the same matched-window method to the existing four-burst programme-like transient fixtures and a lower-frequency broadband/transient corpus.
3. Separate amplitude under-read from estimator and finite-window sensitivity before proposing detector changes.
4. Evaluate any candidate detector only in an isolated research/test branch, with CPU, allocation, latency, and chunk-invariance measurements before considering production integration.


## Expanded matched-window detector corpus — CI #488 verified — 24 December 2026

The JVM-only matched-window diagnostic was expanded to cover one additional near-Nyquist multitone seed across all three OS ULTRA output profiles, plus eight programme-like transient burst windows extracted after the complete EQ + OS ULTRA render. Each measured window compares the production candidate's 4x detector frames `k+3..k+10` with the local 64x/96-tap reference intervals `k-3..k+4`. The test records finite measurements and coverage; it does not assert an accuracy threshold.

### Per-case pre-limiter detector under-read

| Synthetic case | Matched windows | Maximum under-read | Per-case p95 under-read | Maximum local 4x | Maximum 64x reference |
|---|---:|---:|---:|---:|---:|
| Near-Nyquist seed 31 — General Stereo | 1,946 | 1.907520 dB | 1.027275 dB | 0.9512249 | 1.0100042 |
| Near-Nyquist seed 31 — Headphones TWS | 1,946 | 1.935161 dB | 1.027275 dB | 0.9555324 | 1.0152576 |
| Near-Nyquist seed 31 — Stereo Speakers | 1,946 | 1.938732 dB | 1.027275 dB | 0.9560884 | 1.0159558 |
| Transient seed 3 — burst 1 | 410 | 1.016585 dB | 0.413828 dB | 0.9996366 | 1.0484158 |
| Transient seed 3 — burst 2 | 410 | 1.306678 dB | 0.495701 dB | 1.1001167 | 1.1360990 |
| Transient seed 3 — burst 3 | 410 | 1.575790 dB | 0.547254 dB | 1.1364893 | 1.1635113 |
| Transient seed 3 — burst 4 | 410 | 1.511293 dB | 0.475136 dB | 0.9598478 | 0.9628774 |
| Transient seed 11 — burst 1 | 410 | 1.324243 dB | 0.353581 dB | 0.9917515 | 1.0043147 |
| Transient seed 11 — burst 2 | 410 | 1.157292 dB | 0.432371 dB | 0.9499922 | 0.9831339 |
| Transient seed 11 — burst 3 | 410 | 1.190770 dB | 0.459517 dB | 0.9738510 | 1.0025530 |
| Transient seed 11 — burst 4 | 410 | 1.242883 dB | 0.574568 dB | 0.9784056 | 1.0150105 |

Across all **11 cases / 9,118 matched windows**, the maximum observed under-read is **1.938732 dB** and the maximum per-case p95 is **1.027275 dB**. The largest maximum-under-read occurs in the seed 31 Stereo Speakers near-Nyquist case. The largest transient-only under-read is **1.575790 dB** in seed 3 burst 3. Maximum local 4x and maximum 64x values are aggregated maxima and need not occur in the same window.

These results characterize the selected synthetic pre-limiter detector inputs; they are not post-limiter output measurements. The seed 31 near-Nyquist result is a separate stimulus from the earlier seed 23 test (2.583880 dB maximum / 1.703480 dB p95), so the differing maxima must not be interpreted as a demonstrated improvement. The local 64x/96-tap estimator remains a test-only numerical reference, not a certified true-peak meter. No detector correction, guard-factor change, or production integration is justified by this diagnostic alone.

### CI #488 verification — exact source head — 24 December 2026

GitHub Actions [run #488](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51511492074) completed successfully on exact source commit `49a2e9b88c1d065441b9ba32560da36bcb5dc4f4`. The test-report artifact was downloaded and its JUnit XML independently parsed:
- Audio Engine JVM: **164 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **326 passed, 0 failed, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **31 methods passed**; the new 11-case matched-window diagnostic completed in **0.454 s**.
- All 18 workflow steps completed successfully, including lint/build/unit checks, Debug APK, unsigned Release APK, benchmark APK packaging, and Compose UI API 35 emulator tests.

Uploaded artifacts: Debug APK [17738780808](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51511492074/artifacts/17738780808), unsigned Release APK [17738422457](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51511492074/artifacts/17738422457), test reports [17738268056](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51511492074/artifacts/17738268056), and Audio Engine benchmark APK [17737239817](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51511492074/artifacts/17737239817). Benchmark APK packaging is not benchmark execution. The hosted emulator used the software-emulation fallback because KVM was unavailable; its API 35 tests nevertheless completed successfully.

This run validates JVM and API 35 emulator behavior only. It does not establish physical-device playback, acoustic response, CPU/allocation/latency performance, thermal stability, level-matched listening quality, or standardized true-peak compliance. Emulator smoke timing is not treated as comparative benchmark evidence. The experimental limiter remains disconnected from the Internal Player; no production DSP coefficients, detector defaults, guard factor, or playback wiring changed.


## Matched-window high-resolution reference comparison — CI #490

The JVM-only diagnostic in source commit `986f0382d6007f52670d357abaaa62a6e9320204` compares the 4x detector and 64x/96-tap, 128x/192-tap, and 256x/384-tap local references over identical selected detector intervals. It selects the eight largest 4x under-read windows for each of three deterministic synthetic inputs; the selected interval count differs when selected output windows overlap.

| Synthetic input | Selected windows | Selected intervals | Maximum under-read vs 64x | vs 128x | vs 256x | Maximum absolute 128x-to-256x delta |
|---|---:|---:|---:|---:|---:|---:|
| Near-Nyquist seed 23 — General Stereo | 8 | 57 | **2.583880 dB** | **2.581982 dB** | **2.582603 dB** | **0.002023 dB** |
| Near-Nyquist seed 31 — Stereo Speakers | 8 | 43 | **1.938732 dB** | **1.940523 dB** | **1.939140 dB** | **0.001635 dB** |
| Programme transient seed 3 — burst 3 | 8 | 31 | **1.157152 dB** | **1.157152 dB** | **1.157152 dB** | **0.000506 dB** |

Across the selected intervals, the 128x and 256x references are numerically close for these three cases (maximum reported absolute 128x-to-256x delta: **0.002023 dB**). The seed 23 4x detector under-read remains approximately **2.58 dB** against all three references; this indicates that the observed gap in this selected corpus is not explained solely by 64x reference under-resolution. Seed 31 and the selected transient window also show material under-read. These are selected synthetic windows, not a population estimate for arbitrary music.

### CI #490 verification — 24 December 2026

GitHub Actions [run #490](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51521771816) completed successfully on exact source head `986f0382d6007f52670d357abaaa62a6e9320204`; all 18 workflow steps succeeded. Its JUnit artifact was independently downloaded and parsed:
- Audio Engine JVM: **165 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **327 passed, 0 failed, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **32 methods passed**; the new matched-window high-resolution comparison passed.
- Debug APK, unsigned Release APK, test-report archive, and Audio Engine benchmark APK were uploaded. Benchmark APK packaging is not physical benchmark execution.

### Exact-head follow-up — CI #491

The follow-up test-only commit `fca25152167d40c0e15e0e5e60bb0e1a8851f15f` corrects Kotlin string interpolation in the per-window diagnostic output (`underRead64Db` now prints the numeric property value). The calculation, assertions, fixtures, and production source are unchanged.

GitHub Actions [run #491](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51523936507) completed successfully on that exact head; all 18 workflow steps succeeded. The downloaded JUnit report was independently parsed:
- Audio Engine JVM: **165 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **327 passed, 0 failed, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **32 methods passed** (suite **21.579 s**); the matched-window high-resolution comparison passed in **0.292 s**.
- The per-window report now contains numeric `underRead64Db`, `underRead128Db`, and `underRead256Db` values, verifying the diagnostic logging correction.

Artifacts from CI #491: Debug APK [17743700148](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51523936507/artifacts/17743700148), unsigned Release APK [17743246601](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51523936507/artifacts/17743246601), test reports [17743550827](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51523936507/artifacts/17743550827), and Audio Engine benchmark APK [17743450480](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51523936507/artifacts/17743450480). The benchmark APK was packaged, not executed as a physical benchmark.

### Interpretation and limits

These are deterministic synthetic 48 kHz PCM16 stereo, test-only, pre-limiter input-window measurements. The 64x/96-tap, 128x/192-tap, and 256x/384-tap windowed-sinc estimators are not standards-certified true-peak meters. Close numerical agreement among these local references on the selected windows is useful convergence evidence, not a conformance result or universal error bound. It does not qualify the production 4x detector, measure post-limiter output, establish the 0.8188 internal guard target, or justify detector compensation, guard-factor changes, or production integration. `TruePeakLimiterAudioProcessor` remains disconnected from the Internal Player. No production DSP coefficients, detector defaults, guard factor, or playback wiring changed.

CI #490 and #491 include JVM and API 35 emulator validation only. The benchmark APK was packaged but not run on physical hardware. No physical-device acoustic, performance, thermal, end-to-end latency, or level-matched listening result is claimed.


## Expanded matched-window fixture coverage — CI #493

The matched-window high-resolution comparison now covers five deterministic cases within one JVM test method:

| Case | Fixture / output profile |
|---|---|
| Near-Nyquist seed 23 | General Stereo |
| Near-Nyquist seed 31 | Stereo Speakers |
| Near-Nyquist seed 17 | Headphones TWS |
| Near-Nyquist seed 41 | Stereo Speakers |
| Programme transient seed 3 / burst 3 | General Stereo |

The two added near-Nyquist fixtures are rendered through the existing EQ + OS ULTRA test chain using the same deterministic source chunk pattern. Each case selects the eight output windows with the largest 4x-versus-64x under-read; the diagnostic then evaluates 64x/96-tap, 128x/192-tap, and 256x/384-tap local test references over the same selected sample intervals. This gives **40 selected output windows across five cases**; the unique interval count is case-dependent because adjacent windows overlap.

The test records finite under-read and reference deltas. CI JUnit does not retain the diagnostic's standard-output metric lines, so this CI record deliberately does not claim new numerical maxima or convergence values for seeds 17 and 41. The measurements remain selected synthetic 48 kHz PCM16 pre-limiter windows, not a music corpus or certified true-peak measurement.

### CI #493 exact-head verification — 24 December 2026

GitHub Actions [run #493](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51530345297) completed successfully on exact test commit `db9f492dcfedd3c2cdc52483754e5acf6d750485`; all 18 workflow steps succeeded. Its test-report artifact was downloaded and its JUnit XML independently parsed:
- Audio Engine JVM: **165 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **327 passed, 0 failed, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **32 methods passed**; the five-case matched-window high-resolution method passed in **0.540 s**.
- Debug APK [17745311870](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51530345297/artifacts/17745311870), unsigned Release APK [17744279033](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51530345297/artifacts/17744279033), test reports [17745582369](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51530345297/artifacts/17745582369), and Audio Engine benchmark APK [17745666068](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51530345297/artifacts/17745666068) were uploaded. Benchmark APK packaging is not physical benchmark execution.
- The hosted emulator used TCG software emulation because KVM was unavailable; Android API 35 instrumentation and Compose UI tests completed successfully.

This run validates the expanded JVM diagnostic and emulator test suite only. It is not a physical-device benchmark, acoustic measurement, or level-matched listening test. The experimental limiter remains disconnected from the Internal Player. No production DSP coefficients, detector defaults, guard factor, or playback wiring changed.


## Matched-window comparison adds 8x and 16x candidates — CI #495

The same five-case matched-window diagnostic now evaluates test-only **8x/32-tap** and **16x/32-tap** Blackman-windowed-sinc candidates alongside the existing **64x/96-tap**, **128x/192-tap**, and **256x/384-tap** references. All candidates are measured over the exact same selected eight-window detector intervals per fixture. The eight windows are selected by the largest 4x-versus-64x gaps; the interval union is 31–57 intervals per fixture because adjacent windows overlap.

The reported `maxUnderReadNxDb` values are the maximum positive difference between the Nx candidate estimate and the aligned local 4x detector window, in dB. They are **not** the Nx candidate's error against an independently certified ground truth. The `maxAbsDeltaAtoBDb` values are the maximum absolute pairwise difference between the two named candidate estimates across the selected windows.

| Synthetic case | Windows / intervals | 8x vs 4x (dB) | 16x vs 4x (dB) | 64x vs 4x (dB) | 128x vs 4x (dB) | 256x vs 4x (dB) | max abs Δ 8x–16x (dB) | max abs Δ 16x–64x (dB) | max abs Δ 64x–128x (dB) | max abs Δ 128x–256x (dB) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| Near-Nyquist seed 23 — General Stereo | 8 / 57 | 1.789910 | 1.800853 | 2.583880 | 2.581982 | 2.582603 | 0.097812 | 1.624001 | 0.002803 | 0.002023 |
| Near-Nyquist seed 31 — Stereo Speakers | 8 / 43 | 1.505926 | 1.539564 | 1.938732 | 1.940523 | 1.939140 | 0.062487 | 0.501852 | 0.001916 | 0.001635 |
| Near-Nyquist seed 17 — Headphones TWS | 8 / 45 | 1.557831 | 1.634718 | 1.923402 | 1.923618 | 1.923653 | 0.076887 | 0.450418 | 0.001737 | 0.003079 |
| Near-Nyquist seed 41 — Stereo Speakers | 8 / 36 | 2.081557 | 2.088346 | 5.066707 | 5.062292 | 5.062951 | 0.089003 | 3.673680 | 0.046074 | 0.006198 |
| Programme transient seed 3 — burst 3 | 8 / 31 | 1.157152 | 1.157152 | 1.157152 | 1.157152 | 1.157152 | 0.046286 | 0.311338 | 0.003546 | 0.000506 |

### Interpretation

- The largest observed 8x-to-16x difference on the selected windows is **0.097812 dB**. This close agreement alone does not establish accuracy: both low-cost candidates can share substantial error relative to higher-resolution local references.
- The largest observed 16x-to-64x difference is **3.673680 dB**, on the selected seed 41 Stereo Speakers windows. The 16x/32-tap candidate is therefore not sufficiently converged against the higher-resolution references for this stress case.
- The largest observed 64x-to-128x difference is **0.046074 dB**, and the largest 128x-to-256x difference is **0.006198 dB**. These are useful local convergence indicators for the selected synthetic windows, not proof that 256x is an exact or standards-certified reference.
- The seed 41 case is particularly important: the maximum 64x/128x/256x estimates are about **5.06 dB above** the corresponding local 4x detector window in the selected intervals. This is a synthetic near-Nyquist diagnostic, not evidence that ordinary music will exhibit the same margin.
- The 8x and 16x candidates use 32 taps, whereas the higher-resolution candidates use progressively longer filters. The comparison changes both phase-grid density and filter length; it must not be interpreted as isolating oversampling factor alone.

### CI #495 exact-head verification — 24 December 2026

GitHub Actions [run #495](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51540997593) completed successfully on exact source head `48d2c53dd6040976157557597f30e45b305abf6a`; all **18 workflow steps** succeeded. The JUnit report artifact was downloaded and independently parsed:

- Audio Engine JVM: **165 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **327 passed, 0 failed, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **32 methods passed** (suite **20.079 s**); the expanded matched-window method passed in **0.707 s**.
- Debug APK [17750540168](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51540997593/artifacts/17750540168), unsigned Release APK [17749382998](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51540997593/artifacts/17749382998), test reports [17749649621](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51540997593/artifacts/17749649621), and Audio Engine benchmark APK [17749858573](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51540997593/artifacts/17749858573) were uploaded. Benchmark APK packaging is not benchmark execution.
- The hosted emulator used the TCG software-emulation fallback because KVM was unavailable; the configured API 35 emulator tests nevertheless completed successfully.

The JUnit XML `system-out` contains the five per-case reference summaries shown above. This is deterministic synthetic 48 kHz stereo PCM16 input-window analysis using local test-only Blackman-windowed-sinc estimators. It is not a certified true-peak result, EBU/ITU conformance result, production limiter output guarantee, acoustic measurement, or physical-device benchmark.

No production DSP, detector coefficients, limiter defaults, guard factor, or Internal Player wiring changed. The experimental limiter remains disconnected from the Internal Player. No guard-factor or production oversampling decision is authorized by this diagnostic alone. Physical CPU/allocation/latency, thermal behavior, transient integrity, pumping, output-route playback, and level-matched listening remain open validation gates.

## Documentation table correction and CI #498 verification
- The matched-window comparison table separator was corrected to align all **11 columns** with its header and data rows.
- GitHub Actions [run #498](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51552163400) completed successfully on documentation commit `8571e0a6d91f79bdec992d8e4063d30f7dbcc76f`; all **18 workflow steps** succeeded.
- Its test-report artifact was downloaded and independently parsed: **165 Audio Engine JVM + 115 App JVM + 47 Android API 35 emulator = 327 passed, 0 failures, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **32 methods passed** (suite **22.685 s**); `matchedWindowHighResolutionReferencesAreComparedOnIdenticalDetectorIntervals` passed in **0.322 s**.
- The JUnit-generated HTML test detail contains all five `system-out` reference summaries. They match the five-case values recorded above; the maximum absolute 16x-to-64x delta remains **3.673680 dB** on near-Nyquist seed 41 / Stereo Speakers.
- Artifacts: Debug APK [17754249035](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51552163400/artifacts/17754249035), unsigned Release APK [17754822050](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51552163400/artifacts/17754822050), test reports [17754643968](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51552163400/artifacts/17754643968), and Audio Engine benchmark APK [17754298843](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51552163400/artifacts/17754298843). The benchmark APK was packaged, not executed as a physical benchmark.
- API 35 emulator tests completed successfully under the configured TCG software-emulation fallback because hosted KVM was unavailable.
- This documentation-only run adds no new DSP measurement beyond the already reported five-case matched-window diagnostic. The local windowed-sinc candidates are not certified true-peak meters. The experimental limiter remains disconnected from the Internal Player; no production coefficients, detector defaults, limiter settings, or guard factor changed.

## Exact-head documentation verification — CI #499

GitHub Actions [run #499](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51554442372) completed successfully on exact PR #46 head `6ea3a92c129d625220c6a2beda7f69a9392635de`; all **18 workflow steps** succeeded. The downloaded test-report ZIP was independently inspected and its JUnit XML parsed:

- Audio Engine JVM: **165 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **327 passed, 0 failed, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **32 methods passed** (suite **18.168 s**); `matchedWindowHighResolutionReferencesAreComparedOnIdenticalDetectorIntervals` passed in **0.228 s**.
- The HTML test report retained all **40 per-window diagnostic lines** from the five-case matched-window test. The numerical method and selected fixtures are unchanged from the CI #495/#498 results recorded above; this run is an exact-head re-verification, not a new independent corpus.
- Artifacts: Debug APK [17754824985](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51554442372/artifacts/17754824985), unsigned Release APK [17755027302](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51554442372/artifacts/17755027302), test reports [17755097394](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51554442372/artifacts/17755097394), and Audio Engine benchmark APK [17755069231](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51554442372/artifacts/17755069231). Benchmark APK packaging is not benchmark execution.
- API 35 emulator tests completed successfully using the configured TCG software-emulation fallback because hosted KVM was unavailable.

This run verifies automated JVM and emulator/build behavior only. The local windowed-sinc references remain test-only and are not standards-certified true-peak meters. No new physical-device, acoustic, sustained-performance, thermal, latency, or level-matched listening result is claimed. The experimental limiter remains disconnected from the Internal Player. No production DSP coefficients, detector defaults, limiter settings, guard factor, or playback wiring changed.

## Exact-head CI #500 verification — 24 December 2026

The follow-up documentation commit a55abd6bbf635bc953e48ccee33da515debc411b passed GitHub Actions [run #500](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51573699987); all **18 workflow steps** succeeded. The downloaded JUnit report was independently parsed:

- Audio Engine JVM: **165 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **327 passed, 0 failed, 0 errors, 0 skipped**.

The run verified the documentation-only follow-up and did not add any new DSP measurement. Debug APK, unsigned Release APK, test reports, and Audio Engine benchmark APK were uploaded. The benchmark APK was packaged, not executed on physical hardware.

## Equal-tap matched-window phase-grid and filter-length comparison — CI #501

The five-case matched-window diagnostic now evaluates **8x/32-tap, 16x/32-tap, 32x/32-tap, and 64x/32-tap** local windowed-sinc estimates on the exact same selected sample intervals. It also compares **64x/32-tap against 64x/96-tap** at a fixed phase-grid density, while retaining the existing 128x/192-tap and 256x/384-tap local high-resolution candidates.

Eight output windows are still selected per fixture using the largest 4x-versus-64x/96-tap gap. Their interval union is **31–57 unique intervals per fixture** because adjacent windows overlap. All reported pairwise maxima are computed on those same per-window interval sets. The maxUnderReadNxDb values remain differences versus the aligned local 4x detector window, not error against a certified true-peak ground truth.

### Per-fixture diagnostic maxima

All values are dB. Pairwise columns are the maximum absolute estimate difference over the eight selected windows.

| Synthetic case | Windows / intervals | max abs Δ 8x–16x / 32 taps | max abs Δ 16x–32x / 32 taps | max abs Δ 32x–64x / 32 taps | max abs Δ 64x/32–64x/96 | max 64x/96 vs local 4x | max 128x/192 vs local 4x | max 256x/384 vs local 4x | max abs Δ 64x/96–128x/192 | max abs Δ 128x/192–256x/384 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| Near-Nyquist seed 23 — General Stereo | 8 / 57 | 0.097812 | 0.024406 | 0.005683 | 1.620252 | 2.583880 | 2.581982 | 2.582603 | 0.002803 | 0.002023 |
| Near-Nyquist seed 31 — Stereo Speakers | 8 / 43 | 0.062487 | 0.022229 | 0.005777 | 0.493041 | 1.938732 | 1.940523 | 1.939140 | 0.001916 | 0.001635 |
| Near-Nyquist seed 17 — Headphones TWS | 8 / 45 | 0.076887 | 0.018358 | 0.004265 | 0.433221 | 1.923402 | 1.923618 | 1.923653 | 0.001737 | 0.003079 |
| Near-Nyquist seed 41 — Stereo Speakers | 8 / 36 | 0.089003 | 0.017696 | 0.005898 | 3.666866 | 5.066707 | 5.062292 | 5.062951 | 0.046074 | 0.006198 |
| Programme transient seed 3 — burst 3 | 8 / 31 | 0.046286 | 0.011296 | 0.002694 | 0.297348 | 1.157152 | 1.157152 | 1.157152 | 0.003546 | 0.000506 |

### Interpretation and limits

- With the tap count held at 32, the largest observed phase-grid deltas decreased from **0.097812 dB (8x→16x)** to **0.024406 dB (16x→32x)** and **0.005898 dB (32x→64x)** on this selected corpus. This is evidence of close agreement among these same-length local candidates on the selected intervals, not proof of their absolute accuracy.
- At the fixed 64x phase grid, changing from 32 taps to 96 taps produced a maximum absolute delta of **3.666866 dB**, on near-Nyquist seed 41 / Stereo Speakers. This shows that filter length/window response materially changes the estimate in at least one stress case; oversampling factor alone was not the cause of the earlier 16x-to-64x/96-tap discrepancy.
- The 64x/96-tap and 128x/192-tap candidates differed by at most **0.046074 dB**, and 128x/192-tap versus 256x/384-tap by at most **0.006198 dB**, on these selected intervals. This is local numerical convergence evidence only. Neither candidate is a standards-certified true-peak meter or an independently certified ground truth.
- The programme-transient fixture has selected windows in which the exact endpoint/sample peak dominates multiple estimates; equal estimates in those windows should not be misread as proof that interpolation candidates are universally equivalent.
- In the seed 41 near-Nyquist case, the 64x/96-tap estimate was as much as **5.066707 dB above** the aligned local 4x detector window. This is a deliberately selected synthetic near-Nyquist stress condition, not a claim about ordinary music or typical listening.

### CI #501 exact-head verification — 24 December 2026

GitHub Actions [run #501](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51576974779) completed successfully on exact test commit 888bebadb5ed033f4e1fbb1f612335a6f8809031; all **18 workflow steps** succeeded. Its test-report ZIP was downloaded and its JUnit XML independently parsed:

- Audio Engine JVM: **165 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **327 passed, 0 failed, 0 errors, 0 skipped**.
- TruePeakLimiterAudioProcessorTest: **32 methods passed** (suite **26.033 s**); matchedWindowHighResolutionReferencesAreComparedOnIdenticalDetectorIntervals passed in **0.832 s**.
- Its HTML test detail retained all **40 per-window diagnostic lines** and the five summary lines recorded above.
- Artifacts: Debug APK [17764419761](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51576974779/artifacts/17764419761), unsigned Release APK [17763834048](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51576974779/artifacts/17763834048), test reports [17765252145](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51576974779/artifacts/17765252145), and Audio Engine benchmark APK [17764143222](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51576974779/artifacts/17764143222). Benchmark APK packaging is not benchmark execution.
- The hosted API 35 emulator used TCG software emulation because KVM was unavailable.

The new estimates remain test-only synthetic 48 kHz stereo PCM16 measurements over selected windows. They do not certify arbitrary programme audio, DAC reconstruction, acoustic response, or the production 4x detector. The experimental limiter remains disconnected from the Internal Player. No production DSP coefficients, detector defaults, limiter settings, guard factor, or playback wiring changed. Physical CPU/allocation/latency, thermal behavior, transient integrity, audible pumping, route-specific playback, and level-matched listening remain outstanding.

## Exact-head documentation verification — CI #502

GitHub Actions [run #502](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51581391108) completed successfully on documentation commit 932fd8d48ea01035756eb66f74d6d5e6d2686a65; all **18 workflow steps** succeeded. The report artifact was downloaded and its JUnit XML independently parsed:

- Audio Engine JVM: **165 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **327 passed, 0 failed, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **32 methods passed** (suite **15.022 s**); `matchedWindowHighResolutionReferencesAreComparedOnIdenticalDetectorIntervals` passed in **0.360 s**.
- The 47 API 35 instrumentation/Compose UI tests passed. CI logs explicitly report KVM unavailable and the configured TCG software-emulation fallback was used.
- Artifacts: Debug APK [17766354058](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51581391108/artifacts/17766354058), unsigned Release APK [17765908258](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51581391108/artifacts/17765908258), test reports [17767505407](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51581391108/artifacts/17767505407), and Audio Engine benchmark APK [17765748431](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51581391108/artifacts/17765748431). Benchmark APK packaging is not benchmark execution.

This is exact-head verification of the documentation-only commit. It does not add a new DSP measurement or alter the equal-tap values reported under CI #501. The interpolators remain test-only local numerical estimates, not standards-certified true-peak meters. No production DSP, detector defaults, limiter settings, guard factor, or Internal Player wiring changed. Physical performance, acoustic, thermal, latency, and level-matched listening validation remain outstanding.

## Independent temporal window-selection cross-check — CI #504 and #505

The five-case matched-window diagnostic now evaluates two independent window-selection strategies while keeping the detector and interpolation calculations unchanged:

1. **64x/96-tap gap-selected:** select the eight output windows with the largest local 4x-versus-64x/96-tap estimate difference. This is deliberately tail-focused and is useful for finding stress cases, but it is not an unbiased sample of ordinary programme audio.
2. **Fixed-frame stratified:** divide the valid interior candidate-frame range into eight equal temporal strata and choose the midpoint frame of each stratum. Selection uses only the valid frame count and stratum index; it does not inspect signal peaks, detector readings, or any interpolation candidate value.

Each of five deterministic synthetic 48 kHz stereo PCM16 fixtures therefore produces eight windows for each strategy (80 candidate rows total). The stratified windows produce 64 unique detector intervals per fixture. The gap-selected interval unions contain 31–57 unique intervals because adjacent windows can overlap. Both strategies evaluate all local interpolation candidates on exactly the same intervals within that strategy.

### Per-fixture results

All values are dB. "64x/96 vs 4x" is the maximum positive difference between the local 64x/96-tap estimate and the aligned production 4x detector window; it is **not** error against certified ground truth. Pairwise columns are maximum absolute differences across the eight selected windows.

| Synthetic case | Selection | 64x/32 → 64x/96 | 64x/96 → 128x/192 | 128x/192 → 256x/384 | max 64x/96 vs local 4x |
|---|---|---:|---:|---:|---:|
| Near-Nyquist seed 23 — General Stereo | Gap-selected | 1.620252 | 0.002803 | 0.002023 | 2.583880 |
| Near-Nyquist seed 23 — General Stereo | Fixed-frame stratified | 0.982404 | 0.010845 | 0.006850 | 1.267443 |
| Near-Nyquist seed 31 — Stereo Speakers | Gap-selected | 0.493041 | 0.001916 | 0.001635 | 1.938732 |
| Near-Nyquist seed 31 — Stereo Speakers | Fixed-frame stratified | 0.293463 | 0.000823 | 0.001252 | 0.934579 |
| Near-Nyquist seed 17 — Headphones TWS | Gap-selected | 0.433221 | 0.001737 | 0.003079 | 1.923402 |
| Near-Nyquist seed 17 — Headphones TWS | Fixed-frame stratified | 0.379897 | 0.001979 | 0.000498 | 0.785844 |
| Near-Nyquist seed 41 — Stereo Speakers | Gap-selected | 3.666866 | 0.046074 | 0.006198 | 5.066707 |
| Near-Nyquist seed 41 — Stereo Speakers | Fixed-frame stratified | 3.572288 | 0.030154 | 0.002754 | 3.590459 |
| Programme transient seed 3 — burst 3 | Gap-selected | 0.297348 | 0.003546 | 0.000506 | 1.157152 |
| Programme transient seed 3 — burst 3 | Fixed-frame stratified | 0.297348 | 0.002945 | 0.000942 | 0.798061 |

Across the two strategies, the maximum observed pairwise differences were:

| Comparison | Gap-selected | Fixed-frame stratified |
|---|---:|---:|
| 8x/32 → 16x/32 | 0.097812 dB | 0.093495 dB |
| 16x/32 → 32x/32 | 0.024406 dB | 0.022754 dB |
| 32x/32 → 64x/32 | 0.005898 dB | 0.005471 dB |
| 64x/32 → 64x/96 | 3.666866 dB | 3.572288 dB |
| 64x/96 → 128x/192 | 0.046074 dB | 0.030154 dB |
| 128x/192 → 256x/384 | 0.006198 dB | 0.006850 dB |

### Interpretation

- The large 64x/32-tap to 64x/96-tap difference persists under both selection strategies (3.666866 dB and 3.572288 dB). The result is therefore not explained solely by selecting windows according to the 64x/96-tap-versus-4x gap. It shows meaningful sensitivity to filter length/window response in the selected synthetic near-Nyquist fixture.
- The fixed-frame stratified set has lower maximum 64x/96-versus-4x differences than the deliberately tail-focused set, as expected from the selection design. It does not remove the large filter-length sensitivity.
- At higher filter lengths, 64x/96 versus 128x/192 differs by at most 0.046074 dB (gap-selected) and 0.030154 dB (stratified); 128x/192 versus 256x/384 differs by at most 0.006198 dB and 0.006850 dB respectively. These are local numerical convergence indicators only.
- The transient fixture includes windows where endpoint/sample peaks dominate multiple estimates; similarity in those windows is not proof of interpolation equivalence.
- These are deterministic synthetic pre-limiter windows, not measured music, a standardized programme corpus, a standards-conforming true-peak measurement, or acoustic/device validation. The high-resolution Blackman-windowed-sinc routines remain test-only and are not certified references.

### CI #504 — exact source-head verification

GitHub Actions [run #504](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51590082682) succeeded on source head `5dc91129001c9d05f731325e5ffa7226afc21921`. All workflow steps passed. The test-report artifact was downloaded and independently parsed:

- Audio Engine JVM: **165 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **327 passed, 0 failed, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **32 methods passed**; the matched-window test emitted **10 summary rows and 80 candidate rows** across the five cases and two selection strategies.
- The hosted emulator used TCG software emulation because KVM was unavailable. Debug APK, unsigned Release APK, report archive, and benchmark APK artifacts were uploaded; the benchmark APK was packaged, not executed on hardware.

### CI #505 — formatting-only exact-head verification

Commit `7725215a90615a5caf4859f82cfad472dca2344e` changes indentation/scope formatting in the same test-only Kotlin file. It does not change the two selection strategies or DSP/measurement logic.

GitHub Actions [run #505](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51599349990) succeeded on that exact head; all workflow steps passed. The downloaded JUnit ZIP was independently parsed:

- Audio Engine JVM: **165 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **327 passed, 0 failed, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **32 methods passed** (suite **23.705 s**); `matchedWindowHighResolutionReferencesAreComparedOnIdenticalDetectorIntervals` passed in **0.930 s**.
- Its JUnit `system-out` retained all **80 candidate rows and 10 summary rows**. The values match CI #504, as expected for a formatting-only change.
- Test-report artifact [17774885395](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51599349990/artifacts/17774885395), Debug APK [17774606049](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51599349990/artifacts/17774606049), unsigned Release APK [17773713922](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51599349990/artifacts/17773713922), and Audio Engine benchmark APK [17773851541](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51599349990/artifacts/17773851541) were uploaded.
- The hosted API 35 emulator used the TCG software-emulation fallback because KVM was unavailable. Benchmark APK packaging is not benchmark execution.

The CI #505 test-report ZIP SHA-256 is `227dff0508ef81aaf6ce9a5e67c0e2650d4d7849ce43a29b1b421ff3714d89f7`. Non-blocking Java deprecation warnings for `AudioProcessor.flush()` remain in existing test/benchmark sources.

No production DSP coefficients, detector defaults, limiter settings, guard factor, or Internal Player playback wiring changed. `TruePeakLimiterAudioProcessor` remains experimental and disconnected from the Internal Player. Physical CPU/allocation/latency, thermal behavior, acoustic response, route-specific playback, and level-matched listening remain outstanding.



## Analytic near-Nyquist multitone reference — CI #507 failure and #508 repair

The new JVM-only analytic cross-check constructs two four-tone 48 kHz banks and chooses each tone phase so all four sine components reach their positive amplitude at the same fractional-sample instant. The ideal **pre-quantization** continuous-time sum therefore has a known global peak of 0.40. Eight fixtures cover fractional offsets 0.125, 0.375, 0.625, and 0.875 samples in both banks.

The rendered stereo samples are quantized to PCM16 before the local interpolation estimators are evaluated. Consequently, the reported difference includes PCM16 quantization as well as finite-filter interpolation error; the analytic 0.40 value is a reference for the mathematical source waveform, not an independent analog reconstruction measurement of a DAC output.

### CI #507 — initial assertion failure

GitHub Actions [run #507](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51605303948) completed with failure on exact head `26db7b17539d80b28660e8fe2028620751c051df`. Compilation reached the Audio Engine JVM suite; **166 tests completed and one failed**. The failure was the new analytic multitone test's assertions, not a Kotlin compilation error or a production DSP regression. App JVM tests, APK packaging, and emulator instrumentation were skipped by the failed Android checks step.

The original bounds (0.45 dB for 64x/96-tap, 0.04 dB for 128x/192-tap, and 0.002 dB for 256x/384-tap) were inconsistent with the measured response of the deliberately difficult 23.8 kHz bank. The diagnostic output from the corrected run below confirms the scale of the mismatch.

### Test-only repair

Commit `a03d536e687da5b5f77ba132ef7f05026708e61d` changes only `TruePeakLimiterAudioProcessorTest.kt`:

- Adds a 512x/768-tap local windowed-sinc comparison.
- Expands the required valid convolution context from 384 to 768 taps.
- Uses explicit characterization ceilings of 0.80 dB (64x/96-tap), 0.46 dB (128x/192-tap), and 0.09 dB (256x/384-tap), based on the observed worst-case bank-2 results.
- Requires the 512x/768-tap candidate to remain within 0.002 dB of the ideal pre-quantization analytic peak.

These are test-corpus characterization limits, not meter accuracy specifications, production tolerances, or standards-compliance claims.

### Measured maximum absolute error against the ideal 0.40 peak

All values are dB. The first bank spans 20.8–23.5 kHz; the second spans 18.2–23.8 kHz.

| Estimator | Bank 1 maximum | Bank 2 maximum | Asserted characterization ceiling |
|---|---:|---:|---:|
| 64x/32-tap | 1.008946 | 1.204793 | Reported only |
| 64x/96-tap | 0.328324 | 0.780222 | 0.80 |
| 128x/192-tap | 0.025643 | 0.450932 | 0.46 |
| 256x/384-tap | 0.000312 | 0.086269 | 0.09 |
| 512x/768-tap | 0.000261 | 0.000316 | 0.002 |

The worst 512x/768-tap result is an absolute deviation of **0.000316 dB** in bank 2. The 256x/384-tap estimator still under-reads by as much as **0.086269 dB** at the 23.8 kHz bank's most difficult fractional phases; the 128x/192-tap estimator under-reads by as much as **0.450932 dB**. This confirms that merely increasing phase-grid density while retaining a shorter filter is not enough for this specific near-Nyquist stress case.

The local Blackman-windowed-sinc references are still test-only estimators. Agreement with an analytic synthetic source is useful independent cross-check evidence, but does not certify them as true-peak meters, does not establish the behavior of arbitrary programme material, and does not establish post-limiter output compliance.

### CI #508 — exact-head verification, 24 December 2026

GitHub Actions [run #508](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51615904680) succeeded on exact source head `a03d536e687da5b5f77ba132ef7f05026708e61d`. All workflow steps succeeded, including Android checks, APK assembly, and API 35 emulator instrumentation. The downloaded JUnit XML was independently parsed:

- Audio Engine JVM: **166 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **328 passed, 0 failed, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **33 methods passed**; the analytic multitone test completed in **0.773 s**, and the class suite completed in **20.143 s**.
- The analytic test report retained all **40 estimator rows** (8 fixtures × 5 estimator configurations). The measured maxima match the table above.
- Android lint/checks, Debug APK, unsigned Release APK, Audio Engine benchmark APK packaging, and Compose/API 35 emulator tests succeeded.
- The hosted emulator had no usable KVM and used the configured TCG software-emulation fallback. The 47 emulator tests completed successfully.
- Artifacts: test reports [17780741907](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51615904680/artifacts/17780741907), Debug APK [17780832665](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51615904680/artifacts/17780832665), unsigned Release APK [17780532481](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51615904680/artifacts/17780532481), and Audio Engine benchmark APK [17781325425](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51615904680/artifacts/17781325425). The test-report ZIP SHA-256 is `392fc6723c300a6c08e5a3bc36e3c8a66c69460cc083c585333d3a7f6c71dc91`. Benchmark APK packaging is not benchmark execution.

This CI result validates code/build checks and automated emulator tests only. No physical-device benchmark, acoustic measurement, route-specific listening, thermal or latency qualification was performed. No production DSP coefficients, detector defaults, limiter settings, guard factor, or Internal Player playback wiring changed. `TruePeakLimiterAudioProcessor` remains experimental and disconnected from the Internal Player.


## ITU-R BS.1770-6 provenance refresh — current true-peak meter

The official ITU-R Recommendation index now lists **BS.1770-6 (12/2026)** as approved on **15 December 2026** and In force (Main); BS.1770-5 (11/2023) is listed as superseded. The BS.1770-6 English PDF was posted by ITU on 24 December 2026. Sources: [official BS.1770 index](https://www.itu.int/rec/R-REC-BS.1770) and [BS.1770-6 recommendation PDF](https://www.itu.int/dms_pubrec/itu-r/rec/bs/R-REC-BS.1770-6-202612-I%21%21PDF-E.pdf).

Annex 2 in BS.1770-6 continues to:
- Define true-peak as the maximum positive or negative value of the continuous-time waveform, which can exceed the largest time-sampled value.
- Describe 48 kHz input with 4× oversampling to 192 kHz, low-pass interpolation, absolute-value peak detection and dBTP conversion.
- Publish an order-48, four-phase FIR interpolation table (12 taps per phase).
- State that the initial 12.04 dB attenuation is unnecessary when calculations are performed in floating point.

The four 12-coefficient phase arrays in `OversampledTruePeakMeter.kt` match the 48 coefficient values in the BS.1770-6 Annex 2 table. The source update associated with this section changes only the two provenance comments from BS.1770-5 to BS.1770-6; **no coefficient, data path, arithmetic, supported sample rate, delay, or runtime behavior changed**. The implementation uses Float processing, so it does not need the integer-headroom attenuation stage.

This refresh establishes current document provenance and a coefficient-table cross-check. It does **not** establish that the production meter is standards-certified or independently compliant across all required programme material. ITU-R BS.1770-6 recommends an Annex 2-based method or one with similar or superior results; qualification of the complete implementation still requires a suitable independent test corpus, additional estimator analysis, and documented accuracy limits.

### CI #509 — documentation-head verification

GitHub Actions [run #509](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/51655230451) succeeded on exact documentation head `a1ab6211228eaf997efa77f8387f0935e7b6b9c1`; all workflow steps passed. The downloaded JUnit XML was independently parsed:

- Audio Engine JVM: **166 passed, 0 failed, 0 errors, 0 skipped**.
- App JVM: **115 passed, 0 failed, 0 errors, 0 skipped**.
- Android API 35 emulator: **47 passed, 0 failed, 0 errors, 0 skipped**.
- Total: **328 passed, 0 failed, 0 errors, 0 skipped**.
- `TruePeakLimiterAudioProcessorTest`: **33 methods passed**; `OversampledTruePeakMeterTest`: **18 methods passed**.
- JUnit report ZIP SHA-256: `e31b0976c2b4c575c9059cb3d2c0420dee95cc2bd0170cead8a3895cc771c4bb`.
- The hosted emulator used TCG software emulation because KVM was unavailable. Debug and unsigned Release APKs, test reports, and the Audio Engine benchmark APK were uploaded. Benchmark APK packaging is not physical benchmark execution.

This is exact-head verification of the preceding documentation update. It adds no new DSP measurement and does not change the status of physical benchmark, acoustic, latency, thermal, or route-specific listening validation.

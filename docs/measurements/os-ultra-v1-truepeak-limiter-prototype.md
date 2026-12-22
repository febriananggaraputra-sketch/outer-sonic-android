# OS ULTRA v1 — linked true-peak limiter prototype

**Status:** experimental block-based/offline reference plus a separate Media3 streaming `AudioProcessor` prototype; neither is connected to the Internal Player playback graph.  
**Block input:** stereo Float PCM, 48 kHz only.  
**Streaming input:** stereo signed PCM16, 48 kHz only.  
**Detector:** current four-phase, 12-tap FIR estimator.  
**Block reference parameters:** 0.92 linear true-peak ceiling (approximately -0.73 dBTP), eight input frames of look-ahead, 100 ms exponential release.  
**Streaming experiment parameters:** 0.92 nominal ceiling with a 1% internal safety margin, ten input frames of look-ahead, 100 ms exponential release.

## Why this is a separate stage

The existing OS ULTRA side controller constrains the combined output at sample instants while preserving the mid component. CI #372 measured an inter-sample peak of 1.0256299 (approximately +0.220 dBTP) on the wide high-frequency fixture even though its PCM16 sample-peak assertion passed.

A true-peak mitigation must account for interpolation peaks, future samples and the gain applied around each inter-sample peak. It must also preserve stereo image and avoid introducing new overshoots as gain changes. The current sample-peak controller is left unchanged in this experiment.

## Measurement qualification finding

The research-only `OversampledTruePeakAccuracySweepTest` compares the 4x Annex 2 meter against the analytic peak of synthetic sine waves over a frequency/phase grid. Its accepted 4x error envelope extends down to -0.31 dB. The streaming prototype's 1% amplitude reserve is only about -0.087 dB (`20 log10(0.99)`). The regression now explicitly asserts that this 1% reserve is narrower than the characterized 4x meter under-read in that sweep.

A known qualification gap is not proof that every stream fails, but it does mean the 1% reserve cannot be presented as compensating for the characterized 4x meter under-read. The new test-only 16x/32-tap windowed-sinc cross-check is intentionally separate from the limiter's 4x FIR detector; for the deterministic broadband fixtures it characterizes output peaks above the nominal 0.92 ceiling even though the 4x-controlled check passes. This candidate is a research cross-check, not a standardized or certified meter, so the result must be confirmed with a properly qualified reference before making a release-safety claim. The separate 8x/16x Blackman-windowed sinc filters remain test-only candidates; their CPU cost has not been benchmarked. Before integration, select and validate a better detector or establish a more conservative, independently justified margin, then repeat output, distortion, pumping and physical performance tests. Production DSP remains unchanged.

## Guard-factor sweep finding — CI #403

The initial candidate set ended at 0.93 times the nominal ceiling. CI #403 showed that this was not conservative enough for broadband seed 17: the separate test-only 16x/32-tap estimate was **0.94272053** against a nominal ceiling of **0.92**. The test correctly failed rather than silently treating that candidate as qualified.

The follow-up sweep extends the candidate range down to 0.88, adds finer points around the observed transition (0.91, 0.90875, 0.9075 and 0.905), and records the first tested factor that reaches the nominal ceiling tolerance for each deterministic seed. Each candidate now runs with whole-buffer and fragmented input; output must be bit-identical and both independently measured estimates are considered. This is fixture-specific research evidence only: the 16x estimator is not standardized/certified, the seed set is small, and the required factor cannot be promoted to a universal production margin. The production 1% guard remains unchanged pending a qualified detector/reference and broader programme-material analysis.


## CI #404 guard sweep results

CI #404 completed successfully on commit `0207436b31f75218b70a45de61a0071711392659`. Its archived XML was independently parsed: 137 Audio Engine JVM + 115 App JVM + 44 API 35 emulator = **296 passed, 0 failures, 0 errors, 0 skipped**; all 15 `TruePeakLimiterAudioProcessorTest` cases passed.

The suite log reported first passing candidate factors of 0.93 for seed 1 (peak 0.9169524), 0.905 for seed 17 (peak 0.91744745), and 0.93 for seed 20261221 (peak 0.9184297). Across the three seeds, factor 0.91 peaked at 0.92250323 (above the 0.9215 tolerance boundary), while factor 0.905 peaked at 0.91744745. The refined follow-up adds 0.90875 and 0.9075 and repeats every candidate with a fragmented input pattern, asserting bit-identical PCM. These fixture-specific readings do not qualify a universal safety margin because the 16x estimator remains a research-only, non-standardized cross-check.


## CI #405 refined guard sweep results

CI #405 completed successfully on commit `65495e64536e551911eb5ce5a54d7c37f7cca84a`. Its archived XML was independently parsed: 137 Audio Engine JVM + 115 App JVM + 44 API 35 emulator = **296 passed, 0 failures, 0 errors, 0 skipped**. All 15 `TruePeakLimiterAudioProcessorTest` cases passed.

The refined test evaluated 14 guard factors against three deterministic broadband seeds using whole-buffer and fragmented input (42 paired measurements). PCM outputs were bit-identical across chunk layouts, and the corresponding 16x/32-tap estimates matched in every pair. The first tested factors within the test tolerance (0.9215) were:

| Seed | First passing factor | Worst 16x estimate |
|---|---:|---:|
| 1 | 0.93 | 0.9169524 |
| 17 | 0.90875 | 0.92125005 |
| 20261221 | 0.93 | 0.9184297 |

Across all three seeds, factor 0.91 reached 0.92250323 (above the test tolerance); 0.90875 reached 0.92125005; and 0.9075 reached 0.9199802. The 0.90875 candidate is therefore only a narrow fixture-specific pass against this test threshold, not a qualified production margin.

The paired measurements strengthen chunk-layout regression coverage but do not qualify the measurement reference: there are still only three synthetic broadband seeds, and the 16x/32-tap Blackman-windowed sinc estimator is test-only, non-standardized and non-certified. It must not be used to claim universal true-peak safety. CI assembled the AndroidX benchmark APK but did not execute physical-device benchmark timing. No production DSP/default guard or Internal Player playback integration changed.

## Prototype algorithm

1. Obtain a per-input-frame peak stream from the existing 4x FIR meter. The meter still reports its original block-level Reading; the optional per-frame output is a diagnostic/algorithm input and does not alter samples.
2. Use the FIR's five-frame center delay and a local detector window spanning detector frames `outputFrame + 3` through `outputFrame + 10`. This requires ten future input frames before the streaming implementation can emit a limited output frame.
3. Convert the local linked-stereo peak to a target gain using a 0.92 linear ceiling.
4. Apply immediate attack when the target gain falls. Use a 100 ms exponential release when the peak clears.
5. Apply the same gain to left and right. This preserves the instantaneous stereo channel ratio and avoids independent left/right limiter movement.

The prototype returns a same-length Float PCM block and reports the input/output sample peak, input/output 4x true peak, maximum gain reduction, and required look-ahead frame count. Non-finite input samples are sanitized to silence, matching the current meter.

## Streaming processor prototype

`TruePeakLimiterAudioProcessor` is a separate Media3 `BaseAudioProcessor` implementation. It accepts only 48 kHz stereo PCM16 and advertises all other formats as unsupported so Media3 can bypass it. It keeps the original stereo frames and the per-frame FIR detector peaks in bounded ring buffers, holds ten future frames before emitting a limited frame, applies one linked gain to both channels, with a 1% internal detector safety margin below the nominal ceiling, and drains only real queued frames at end-of-stream.

The EOS path also preserves output bytes already emitted by the preceding `queueInput()` call but not yet consumed before the caller signals EOS. The regression `endOfStreamPreservesOutputAlreadyQueuedButNotYetRead` checks that this does not lose or reorder samples. The streaming tests also cover fragmented buffers, short streams, disable-at-boundary behavior, flush reset, unsupported formats, and isolated transients near the start, middle, and end with several input chunk sizes.

This remains a prototype, not a production real-time guarantee. Scratch/ring arrays are prepared during format configuration, but `BaseAudioProcessor` may grow its output buffer for a large block, and the EOS preservation path copies pending output into a temporary `ByteArray`. The actual allocation rate, CPU cost, underrun behavior, and end-to-end latency have not been measured on physical Android hardware.

## Important boundaries

- The block prototype remains offline: it allocates working buffers and examines a complete block. The separate streaming processor has bounded sample/detector rings and a ten-frame look-ahead, but its output buffer may grow and its EOS preservation path allocates a temporary byte array. It has not been inserted into the playback chain.
- The streaming processor's ten-frame look-ahead represents 10 / 48,000 seconds (approximately 0.208 ms), before any additional buffering or implementation overhead. The offline block reference still uses eight frames. End-to-end latency is not measured.
- Applying linked gain to the full stereo signal can attenuate centered/mid content as well as side content when the estimated true peak exceeds the ceiling. This differs from the current side-only sample-peak controller and needs listening review.
- The current FIR coefficients are restricted to 48 kHz. No 44.1, 88.2 or 96 kHz path is implemented.
- A 4x estimator has a documented project-specific accuracy envelope, not a universal reconstruction guarantee. The 0.92 value is an experimental nominal target, not a release-certified ceiling; the streaming processor applies an additional 1% internal guard below that nominal target.
- No physical-device CPU, allocation, thermal, underrun, acoustic or level-matched listening result is available.
- This prototype does not establish a universal true-peak guarantee for arbitrary programme material, downstream DAC reconstruction, or external/third-party audio paths.

## Regression plan

The JVM tests cover:
- Five existing one-second OS ULTRA composite fixtures rendered through the current PCM16 processor.
- Streaming processor behavior across whole and fragmented input buffers, including bit-identical output.
- Near-Nyquist stereo multitone content with its stress peak at the end of stream, across fragmented input buffers.
- Deterministic near-Nyquist multitone phase/frequency sweep across ten seeds and fragmented input chunks.
- Three-seed deterministic stereo broadband-noise stress across whole and fragmented input buffers, checking gain reduction, output peak bounds, frame preservation and chunk-layout invariance.
- A separate test-only 16x/32-tap Blackman-windowed sinc estimate of the streaming broadband output. A test-only guard-factor sweep measures effective 4x limiter targets of 0.99, 0.975, 0.965, 0.95, 0.93, 0.92, 0.91, 0.90875, 0.9075, 0.905, 0.90, 0.895, 0.89 and 0.88 times the nominal ceiling against the same 16x estimate for three deterministic broadband seeds. Every candidate is checked with whole-buffer and fragmented input; output must remain bit-identical, both estimates are included in the candidate maximum, and the least-conservative passing factor is recorded per fixture. These values are research-only, not release settings. The estimator zero-pads samples outside the finite stream and checks every fractional interval, including both stream boundaries; a dedicated edge regression guards against omitting peaks at the beginning or end. For each deterministic seed and both whole/fragmented chunk layouts, the test asserts that the internal 4x sample/true-peak readings stay within their own ceiling tolerance while the separate 16x estimate exceeds 1.01 × the nominal 0.92 ceiling; limited PCM must remain bit-identical across chunk layouts.
- Streaming gain-release recovery after a loud opening section, checking gradual recovery without an abrupt gain jump or overshoot.
- Streaming short/EOS drain, unread-output preservation at EOS, disable transition, flush reset, and unsupported-format bypass.
- Isolated near-full-scale transients at the beginning, middle, and end of a stream using 1-, 3-, 8-, 17-, and 64-frame input chunks.
- Output true peak and sample peak after the linked limiter.
- PCM16 re-quantization of the limited Float output.
- Maximum gain reduction bounded to 2 dB for the selected fixtures.
- Exact bypass when the input remains below the target ceiling.
- Dual-mono channel equality and linked gain.
- Per-frame meter output consistency across arbitrary input chunk boundaries.
- Input slice validation and source-buffer immutability.

Passing these synthetic tests is only a digital regression gate. Before production integration, the streaming processor still requires broader adversarial programme fixtures, independent downstream true-peak remeasurement, distortion/gain-envelope and pumping analysis, CPU/allocation/latency/underrun benchmarks, and physical listening.

## Decision gate

Do not replace or bypass the current playback limiter based only on these prototypes. First verify Kotlin/JVM and emulator CI plus the test reports. Then compare the streaming gain-reduction envelope, transient response, stereo behavior, and distortion against level-matched references; measure CPU, allocations, latency, underruns, and thermal behavior on a physical Android device. Only after those gates may a later PR consider connecting the limiter to OS ULTRA.


## CI #407 linked-stereo gain regression

CI #407 completed successfully on commit `a780d9fd52903dbb5f001f5bfb50bcf534994424`: [run #407](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/50762608636).

The test report archive was downloaded and independently parsed. Results: **138 Audio Engine JVM + 115 App JVM + 44 API 35 emulator = 297 passed, 0 failures, 0 errors, 0 skipped**. All **16** `TruePeakLimiterAudioProcessorTest` cases passed, including `aPeakInOneChannelAppliesTheSameGainEnvelopeToBothStereoChannels`.

The new regression places a high-level 19.7 kHz tone in the left channel and a lower-level 997 Hz tone in the right channel. It requires meaningful linked gain reduction, unchanged stereo frame count, and matching inferred per-frame channel gains for non-zero samples after PCM16 output quantization. The test checks linked-gain consistency under fragmented input; it does not establish subjective image stability or acoustic performance.

This commit changes test code only. The production limiter algorithm, default 1% detector margin, OS ULTRA playback path, and Internal Player integration remain unchanged. The benchmark APK was assembled by CI; no physical-device benchmark timing was run. No physical listening, latency, allocation, underrun, or thermal results are available.


## CI #408 documentation validation

CI #408 completed successfully on documentation commit `4bded03cf97828cddf36035d8a513c8bc4d6b964`: [run #408](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/50765591885).

The archived test report artifact was downloaded and independently parsed. Results: **138 Audio Engine JVM + 115 App JVM + 44 API 35 emulator = 297 passed, 0 failures, 0 errors, 0 skipped**. All **16** `TruePeakLimiterAudioProcessorTest` cases passed, including the linked-stereo gain regression.

CI completed Android checks, Debug APK assembly, unsigned Release APK assembly, benchmark APK assembly, API 35 emulator instrumentation, and report upload. Benchmark APK assembly is not a physical-device timing result.

This run validates the documentation-only follow-up. No production DSP, default limiter guard, or Internal Player playback path changed. No physical CPU/allocation/latency/underrun/thermal measurements or level-matched listening results are available.

## CI #410 — long below-ceiling stream transparency

CI #410 completed successfully on commit `813c5b6207cf3108ccca2ee62218fff7bfa490f7`: [run #410](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/50770598283).

The test-report ZIP was downloaded and independently parsed. Results: **139 Audio Engine JVM + 115 App JVM + 44 API 35 emulator = 298 passed, 0 failures, 0 errors, 0 skipped**. All **17** `TruePeakLimiterAudioProcessorTest` cases passed, including `belowGuardedCeilingProgrammeRemainsBitExactAcrossChunksAndEndOfStream`.

The new 8,192-frame, 48 kHz stereo fixture is intentionally below the internal guarded ceiling. Its test-only 16x/32-tap windowed-sinc estimate is approximately 0.6913 against a 0.9108 guarded threshold. Both whole-buffer and fragmented processing must preserve the original PCM16 samples bit-for-bit, produce identical output across chunk layouts, report zero gain reduction, account for every output frame, and finish after EOS. This is a deterministic digital regression only; the 16x estimator is a non-standardized research cross-check, not a certified true-peak meter.

CI completed Android checks/lint, Debug APK assembly, unsigned Release APK assembly, benchmark APK assembly, API 35 emulator instrumentation, and report upload. The benchmark APK was assembled but no physical-device benchmark timing was executed. No physical listening, CPU/allocation/latency/underrun/thermal result is available.

The commit changes only `TruePeakLimiterAudioProcessorTest.kt`; the production limiter implementation, default guard, OS ULTRA DSP, and Internal Player playback path remain unchanged.


## CI #414 — multiband transient programme regression

CI #414 completed successfully on commit `4f112c09c99084b32f5814e1a84120a1704dd1fa`: [run #414](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/50803703159).

The test-report artifact (ID `17439149226`) was downloaded and its JUnit XML files independently parsed. Results: **140 Audio Engine JVM + 115 App JVM + 44 API 35 emulator = 299 passed, 0 failures, 0 errors, 0 skipped**. All **18** `TruePeakLimiterAudioProcessorTest` cases passed, including `programmeLikeMultibandTransientProgrammeIsChunkInvariant`.

The new deterministic programme-like fixture combines multiple frequency regions, time-varying level/envelope behavior, and transient bursts. It verifies output consistency between whole-buffer and fragmented-buffer processing. This is a synthetic digital regression; it does not establish universal true-peak compliance, audible quality, or physical-device performance. The 16x/32-tap estimator remains a non-standardized, non-certified research cross-check.

CI completed Android checks/lint, Debug APK assembly, unsigned Release APK assembly, benchmark APK assembly, API 35 emulator instrumentation, and report upload. The benchmark APK was assembled only; no physical-device benchmark timing was executed. No physical listening, CPU/allocation/latency/underrun/thermal result is available.

Commit `4f112c0` changes the test fixture only (including the missing `exp` import and hoisting the burst-center array out of the frame loop). The production limiter algorithm/default guard, OS ULTRA DSP, and Internal Player playback path remain unchanged. The limiter remains experimental and disconnected from Internal Player.


## CI #417 — documentation follow-up validation

CI #417 completed successfully on README documentation commit `1dd00090ef920cac0b8f563b3bef268b24975fbe`: [run #417](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/50851347771).

The test-report artifact (ID `17460556282`) was downloaded and all JUnit XML files were independently parsed. Results: **140 Audio Engine JVM + 115 App JVM + 44 API 35 emulator = 299 passed, 0 failures, 0 errors, 0 skipped**. All **18** `TruePeakLimiterAudioProcessorTest` cases passed.

CI #417 validates the README-only status follow-up and repeats the existing digital regression suite; it does not add new signal fixtures or strengthen the true-peak reference qualification. Debug and unsigned Release APKs plus the AndroidX benchmark APK were assembled. The benchmark APK was not run for physical-device timing. No physical CPU/allocation/latency/underrun/thermal measurement, output-route validation, or level-matched physical listening result is available.

No production DSP, default limiter guard, OS ULTRA processing, or Internal Player playback path changed. The linked-stereo limiter remains experimental and disconnected from Internal Player. The test-only 16x/32-tap windowed-sinc estimate remains a non-standardized, non-certified research cross-check and cannot support a universal true-peak safety claim.
## CI #419 — allocation-avoiding per-frame stereo meter path

CI #419 completed successfully on commit `6a59999edee3505a4ffef171683337c8347715b0`: [run #419](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/50988387067).

The test-report artifact (ID `17518351005`) was downloaded and all JUnit XML reports were independently parsed. Results: **142 Audio Engine JVM + 115 App JVM + 44 API 35 emulator = 301 passed, 0 failures, 0 errors, 0 skipped**. All **18** `TruePeakLimiterAudioProcessorTest` cases and all **18** `OversampledTruePeakMeterTest` cases passed. The latter includes the two new scalar-frame regressions.

The meter now exposes `processStereoFrame(left, right)`, which updates the same stereo history and true-peak calculation as the block path and returns the frame peak as a primitive `Float`. The streaming limiter calls this scalar path directly and no longer passes a one-frame scratch sample array or receives a per-frame `Reading` object. Its `meterFrameSamples` and `meterFramePeak` scratch arrays were removed. This avoids the source-level per-frame result-object creation associated with calling the block API once per frame; it is not a measured heap-allocation reduction.

Two new meter regressions passed: `singleStereoFramePathMatchesBlockPerFramePeakOutput` compares the scalar and block paths over 4,096 stereo frames with exact equality, and `singleStereoFramePathRejectsNonStereoMeters` verifies that the scalar API rejects a non-stereo meter. The block path and scalar path share the frame-index and peak-evaluation helpers so their per-frame calculation remains aligned.

CI completed Android checks/lint, Debug APK assembly, unsigned Release APK assembly, benchmark APK assembly, API 35 emulator instrumentation, and test-report upload. Artifacts: [test reports](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/50988387067/artifacts/17518351005), [Debug APK](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/50988387067/artifacts/17517846945), [unsigned Release APK](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/50988387067/artifacts/17518560748), and [benchmark APK](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/50988387067/artifacts/17517613992).

The change is limited to the experimental meter/limiter prototype and its tests. The 4-phase/12-tap coefficients, 48 kHz restriction, nominal 0.92 ceiling, internal 1% margin, ten-frame streaming look-ahead, and 100 ms release remain unchanged. Neither limiter prototype is connected to the Internal Player playback graph. The benchmark APK was assembled but no physical-device benchmark was executed; no heap-allocation, CPU, latency, underrun, thermal, acoustic, or level-matched listening result is available.


## CI #420 — documentation validation

CI #420 completed successfully on documentation commit `71b9cba3adba1ac0cc3df720401fda04c2551839`: [run #420](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/50990377520).

The test-report artifact (ID `17518278540`) was downloaded and all JUnit XML files were independently parsed. Results: **142 Audio Engine JVM + 115 App JVM + 44 API 35 emulator = 301 passed, 0 failures, 0 errors, 0 skipped**. The per-suite counts include **18** `TruePeakLimiterAudioProcessorTest` cases and **18** `OversampledTruePeakMeterTest` cases; the latter includes the two scalar-frame meter regressions.

CI completed Android checks/lint, Debug APK assembly, unsigned Release APK assembly, benchmark APK assembly, API 35 emulator instrumentation, and test-report upload. This was a documentation-validation run; it does not add DSP or playback changes. The benchmark APK was assembled but not executed for physical-device timing. No physical allocation, CPU, latency, underrun, thermal, acoustic or level-matched listening result is available.

# OS ULTRA v1 — linked true-peak limiter prototype

**Status:** experimental block-based prototype; not connected to the Internal Player playback graph.  
**Input:** stereo Float PCM, 48 kHz only.  
**Detector:** current four-phase, 12-tap FIR estimator.  
**Current experiment parameters:** 0.92 linear true-peak ceiling (approximately -0.73 dBTP), eight input frames of required look-ahead, 100 ms exponential release.

## Why this is a separate stage

The existing OS ULTRA side controller constrains the combined output at sample instants while preserving the mid component. CI #372 measured an inter-sample peak of 1.0256299 (approximately +0.220 dBTP) on the wide high-frequency fixture even though its PCM16 sample-peak assertion passed.

A true-peak mitigation must account for interpolation peaks, future samples and the gain applied around each inter-sample peak. It must also preserve stereo image and avoid introducing new overshoots as gain changes. The current sample-peak controller is left unchanged in this experiment.

## Prototype algorithm

1. Obtain a per-input-frame peak stream from the existing 4x FIR meter. The meter still reports its original block-level Reading; the optional per-frame output is a diagnostic/algorithm input and does not alter samples.
2. Use the FIR's five-frame center delay and a local detector window spanning detector frames `outputFrame + 3` through `outputFrame + 8`. This requires eight future input frames before a streaming implementation can emit a limited output frame.
3. Convert the local linked-stereo peak to a target gain using a 0.92 linear ceiling.
4. Apply immediate attack when the target gain falls. Use a 100 ms exponential release when the peak clears.
5. Apply the same gain to left and right. This preserves the instantaneous stereo channel ratio and avoids independent left/right limiter movement.

The prototype returns a same-length Float PCM block and reports the input/output sample peak, input/output 4x true peak, maximum gain reduction, and required look-ahead frame count. Non-finite input samples are sanitized to silence, matching the current meter.

## Important boundaries

- This is a block-based/offline prototype. It allocates working buffers and examines a complete block; it is **not** a real-time streaming limiter and has not been inserted into the playback chain.
- The eight-frame look-ahead represents a future streaming buffering requirement of 8 / 48,000 seconds (approximately 0.167 ms), before any additional buffering or implementation overhead. End-to-end latency is not measured.
- Applying linked gain to the full stereo signal can attenuate centered/mid content as well as side content when the estimated true peak exceeds the ceiling. This differs from the current side-only sample-peak controller and needs listening review.
- The current FIR coefficients are restricted to 48 kHz. No 44.1, 88.2 or 96 kHz path is implemented.
- A 4x estimator has a documented project-specific accuracy envelope, not a universal reconstruction guarantee. The 0.92 value is an experimental target, not a release-certified ceiling.
- No physical-device CPU, allocation, thermal, underrun, acoustic or level-matched listening result is available.
- This prototype does not establish a universal true-peak guarantee for arbitrary programme material, downstream DAC reconstruction, or external/third-party audio paths.

## Regression plan

The JVM tests cover:
- Five existing one-second OS ULTRA composite fixtures rendered through the current PCM16 processor.
- Output true peak and sample peak after the linked limiter.
- PCM16 re-quantization of the limited Float output.
- Maximum gain reduction bounded to 2 dB for the selected fixtures.
- Exact bypass when the input remains below the target ceiling.
- Dual-mono channel equality and linked gain.
- Per-frame meter output consistency across arbitrary input chunk boundaries.
- Input slice validation and source-buffer immutability.

Passing these synthetic tests is only a digital regression gate. Production integration still requires a streaming implementation with explicit buffering/flush semantics, transient-heavy and adversarial fixtures, downstream true-peak remeasurement, CPU/allocations/latency benchmarks, and physical listening.

## Decision gate

Do not replace or bypass the current playback limiter based only on this prototype. First verify Kotlin/JVM CI and the regression reports. If those pass, compare the gain-reduction envelope and stereo behavior against level-matched references, then build a separate streaming prototype and measure its cost on a physical Android device. Only after those gates may a later PR consider connecting the limiter to OS ULTRA.

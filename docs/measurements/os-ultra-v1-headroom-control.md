# OS ULTRA v1 — side-headroom control

## Purpose

The Internal Player applies the graphic/parametric EQ before OS ULTRA. The EQ processor's linked-channel sample-peak limiter therefore cannot see peaks created by the later mid/side widening stage. The previous OS ULTRA v1 equations could drive its output into the soft clipper on high-level anti-phase or wide stereo material.

## Control strategy

The updated processor keeps the center/mid component linear and applies adaptive gain only to the widened side component:

- The mono/mid component remains unchanged.
- The widened side is constrained by the remaining sample headroom: max(0, 0.95 - abs(mid)).
- The side gain uses immediate attack, a 200 ms peak hold, and a 400 ms exponential release. The same side gain is used for both output channels, preserving stereo polarity and balance.
- Intensity changes are smoothed with a 20 ms one-pole ramp. Disabling OS ULTRA fades back to bit-exact bypass instead of changing the width in one audio buffer.
- The existing soft clipper remains an emergency guard above 0.985; it is not the normal gain-control stage.

This is a sample-peak headroom controller, not an oversampled true-peak limiter. When the incoming mid component is at or below 0.95, it constrains the combined output sample peak to 0.95. If the incoming mid is already above 0.95 (for example, when the upstream EQ is bypassed), the side gain falls to zero and the existing mid sample is passed unchanged rather than increased or softened. It does not reduce an existing mid peak or guarantee a true-peak ceiling.

## Offline preflight

A Python source-equivalent model was tested at 48 kHz using synthetic anti-phase tones from 20 Hz to 3 kHz, high-level and low-level mid/side combinations, a centered-mono reference, and a live-intensity transition.

Observed in that model:
- Anti-phase output sample peak was limited to approximately -0.4455 dBFS.
- Second-to-twentieth harmonic energy stayed below -55 dB relative to the fundamental in the tested tone cases from 20 Hz to 3 kHz.
- The quantized 48 kHz PCM16 1 kHz high-level anti-phase fixture measured approximately -100 dBc THD H2-H10 after the limiter settled. The Kotlin regression test uses a more conservative -65 dBc upper bound to allow for runtime and integer-rounding variation.
- High- and low-level mid/side cases preserved the mid fold-down in floating-point arithmetic.
- Low-level stereo material retained approximately 1.44x side gain at full intensity.
- The centered-mono reference remained bit-exact.
- Intensity ramped over approximately 100 ms to settle near the requested value.

These are synthetic model results only. They are not Kotlin unit-test results, APK output captures, true-peak certification, Android emulator performance measurements, or acoustic/physical listening evidence. The added Kotlin tests and GitHub CI are required to validate the implementation.

## Product boundaries

OS ULTRA v1 remains stereo widening plus a short delayed-side reflection. It is not HRTF, binaural rendering, Dolby Atmos, or discrete multichannel surround. Unsupported PCM formats continue through Media3 without OS ULTRA processing.


## Output-tuning profiles — engineering candidates

OS ULTRA v1 now exposes three manually selected output-tuning candidates. Each profile changes the actual mid/side renderer coefficients; profile changes are smoothed on the audio thread using the existing 20 ms control-smoothing interval.

| Profile | Maximum side-width addition | Delayed-side reflection | Intended route |
|---|---:|---:|---|
| General Stereo | 0.45 | 0.025 | Unknown / general stereo route; preserves the original v1 response |
| Headphones / TWS | 0.38 | 0.012 | Headphones and generic TWS; not model-specific calibration |
| Stereo Speakers | 0.32 | 0.010 | Known stereo speakers; not a mono phone-speaker mode |

These values are bounded engineering starting points, not measurements. They are user-selected rather than automatically inferred from an Android route name. A Bluetooth product name, AirPods Pro label, or connected endpoint does not reveal the transducer frequency response, listening-position channel layout, or room acoustics.

The selected profile is persisted in OS ULTRA settings schema v2. Schema v1 settings migrate to General Stereo, preserving the previous v1 response. Digital regression tests verify distinct side-response targets, smoothed profile switching, persistence, and schema-v1 migration.

**Physical acceptance remains pending:** compare all three profiles using level-matched material on the built-in speaker path, AirPods Pro/TWS, a known stereo Bluetooth speaker, and car/active-speaker stereo output where available. Record a mono phone-speaker path as mono/downmixed behavior, not as stereo-speaker validation. Profile names and coefficients may change after those measurements and listening results.


### Per-output profile persistence

The selected OS ULTRA output-tuning candidate is also included in a locally saved Device Audio Profile. Applying a saved profile restores the OS ULTRA enabled flag, intensity, and output tuning as one settings snapshot. Device-profile storage schema v5 records the selected enum ID; schema v4 and older profiles safely migrate to General Stereo so their historical behavior remains unchanged. Android-reported product names do not automatically select an acoustic tuning profile.

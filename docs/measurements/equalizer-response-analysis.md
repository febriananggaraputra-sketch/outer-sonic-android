# Equalizer response analysis — deterministic DSP model

**Status:** Analyzer implemented on `feature/dsp-response-lab`; CI validation pending.  
**Path:** Outer Sonic Internal Player EQ cascade, before nonlinear output stages.  
**Default sample rate:** 48 kHz PCM16.  
**Default response grid:** 4,097 logarithmically spaced points from 20 Hz to the lesser of 20 kHz and 47.5% of sample rate.

## Modelled stages

The analyzer uses the same coefficient builders and stage values as the PCM processor:

1. Effective preamp, including recomputed automatic headroom when enabled.
2. Bass low shelf at 100 Hz.
3. Ten graphic-EQ peaking filters (31.25 Hz through 16 kHz).
4. Five optional parametric filters (PEAK, LOW SHELF or HIGH SHELF).
5. Vocal presence peaking filter at 2.5 kHz.
6. Treble high shelf at 8 kHz.

The response magnitude of the linear cascade is the product of the individual biquad magnitudes. The analyzer independently recomputes automatic headroom on the engine's 2,048-interval logarithmic 20 Hz–20 kHz / 47.5%-of-sample-rate grid with the same 1 dB margin and -96 dB floor. This avoids depending on a stale cached value in a settings snapshot.

## Report output

Each report returns:
- Full frequency / gain points in dB.
- Minimum and maximum gain and the frequency at which each occurs in the sampled grid.
- Effective preamp and automatic-headroom compensation used by the report.
- CSV serialization for repeatable offline comparison.

The sample grid is finite and logarithmic; extrema are the highest/lowest sampled points, not a proof that no narrower feature exists between grid points. Increase resolution for further analysis and cross-check against denser independent sweeps.

## Exclusions and boundaries

The report is a deterministic **digital small-signal model**, not an acoustic measurement, headphone correction, speaker measurement, or user sound-quality score. It does not model:
- The input-dependent linked-channel sample-peak limiter.
- The soft clipper / PCM quantization behavior.
- Parameter-smoothing transients, filter-state startup, source spectrum, decoder, Media3, AudioTrack, Android/OEM effects, Bluetooth codec/transport, or loudspeaker/headphone response.
- OS ULTRA widening/spatial path.

Because the sample-peak limiter and soft clipper are nonlinear and signal-dependent, the report explicitly marks them as excluded. True-peak estimates remain a separate offline meter and do not turn this response analyzer into a true-peak limiter.

Run it from a non-real-time diagnostic/test context. Do not call the analyzer from the audio callback.

## Listening feedback log

**17 December 2026 — Outer Sonic 0.3.3 QA build:** the user reports the tested sound is enjoyable ("sudah enak"). This is positive qualitative physical-use feedback. Device model, exact output route, source material, preset, listening level, level matching and duration were not supplied, so this entry is not evidence of a measured frequency response, calibrated device profile, fatigue/safety result, Spotify/YouTube processing or compatibility across all output types.

The next listening comparison should record the handset/build, exact route (phone speaker / AirPods Pro / other), app path (Internal Player versus external source), source track and segment, selected preset, volume setting, and whether levels were matched. Compare Flat Reference against one preset at a time at a comfortable volume.

## Validation status

- JVM tests cover Flat Reference, Free/Premium Hip Hop and Karaoke profiles, headroom behavior, manual preamp, bypass, non-finite input sanitation, logarithmic grid spacing and CSV row count.
- No physical measurement microphone / coupler measurement is implied.
- A successful CI run validates the deterministic model/tests only. It does not validate acoustic response or physical performance.

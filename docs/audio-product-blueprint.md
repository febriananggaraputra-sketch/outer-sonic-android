# Outer Sonic — Professional Audio Product Blueprint

**Status:** approved product direction; implementation is stage-gated  
**Platform:** Android first · offline-first core · no root/ADB/Shizuku requirement  
**Brand:** Outer Sonic / Sound Studio / OS ULTRA

## 1. Product ambition

Build a professional, approachable Android audio platform that combines:

1. Reliable playback and transparent signal processing.
2. Useful sound shaping for ordinary listeners and advanced manual control for enthusiasts.
3. Trustworthy headphone/device correction based on measured data where available.
4. Spatial audio that is clearly separated from ordinary EQ and only advertised when a real renderer is implemented.
5. A clean Sound Studio interface where each capability has a clear place.

Outer Sonic's goal is to compete on measurable audio quality, usability, reliability, and device transparency. “Better than Poweramp, Wavelet, or Dolby” is an ambition, not a current fact or marketing claim. It must be substantiated with reproducible measurements and level-matched listening tests.

## 2. Competitor and technology benchmark

### Poweramp Equalizer / Poweramp

Public feature descriptions highlight configurable graphic EQ (5–32 bands), parametric EQ, preamp, limiter, compressor, channel balance, per-output presets, AutoEQ support, direct volume control, and customizable visualizers/UI.

**What Outer Sonic should learn:** offer both quick graphic EQ and a genuinely useful parametric workspace; include preamp/headroom and limiter as first-class parts of the signal chain; store profiles per output; make the visualizer informative and customizable.

**What not to copy:** proprietary UI composition, brand assets, preset packs, or curve values. Outer Sonic recipes must be original and documented.

Reference: https://play.google.com/store/apps/details?id=com.maxmpz.equalizer  
Poweramp product overview: https://powerampapp.com/

### Wavelet

Public feature descriptions highlight AutoEq with thousands of headphone profiles based on measured frequency responses and target curves, automatic headphone profile switching, ISO 226-based equal-loudness compensation, bass tuning, limiter with automatic preamp adjustment, channel balance, virtualizer, and reverberation.

**What Outer Sonic should learn:** a device profile should be traceable to a measurement and target; automatic output selection must not pretend a generic Bluetooth name is a measured calibration; loudness-aware processing should depend on listening level rather than being a fixed bass/treble boost.

Reference: https://play.google.com/store/apps/details?id=com.pittvandewitt.wavelet  
AutoEq methodology/database: https://github.com/jaakkopasanen/AutoEq

### Dolby Atmos

Dolby Atmos is an object-based audio format and rendering ecosystem. Audio objects include audio signals and associated metadata describing properties and intended rendering. This is fundamentally different from a 10-band EQ or stereo widening effect.

**What Outer Sonic should learn:** build a separate spatial renderer and route capability model; keep object/multichannel decoding separate from headphone binauralization; do not describe OS ULTRA v1 as Dolby or 5.1.

Reference: https://developer.dolby.com/globalassets/documentation/technology/dolby_atmos_master_adm_profile_v1.0.pdf  
Android E-AC-3 / E-AC-3-JOC formats: https://developer.android.com/reference/android/media/AudioFormat  
Media3 format support: https://developer.android.com/media/media3/exoplayer/supported-formats

## 3. Outer Sonic's distinguishing principles

- **Useful Free tier:** Free must contain a complete, safe everyday sound experience, not an unusable demo.
- **Safety is not premium:** flat reset, bypass, safe gain staging, clipping protection, and clear compatibility states remain available to everyone.
- **Measured means measured:** a device-name heuristic is a generic fallback, never an AutoEQ calibration.
- **Offline-first:** local playback, core DSP, local presets, and basic AI Pickup work without sign-in or cloud connectivity.
- **Truthful status:** distinguish detected output, active AudioTrack route, supported PCM format, frames received, and processing actually applied.
- **No universal processing promise:** the current DSP path targets Outer Sonic's Internal Player. Other apps may restrict audio effects.
- **No borrowed technology claims:** Dolby is a benchmark/reference, not a claim of certification, licensing, or equivalent decoding.

## 4. Product navigation and screen ownership

Each capability should have its own screen or clearly separated sub-screen; avoid a single endless settings page.

| Destination | Owns |
|---|---|
| Home | Current sound mode, active route, playback summary, quick status, shortcuts |
| Player | Local library/file picker, queue, now playing, transport, stream entry |
| Sound Studio | Graphic EQ, parametric EQ, tone controls, preamp/headroom, dynamics |
| Preset Library | Free, Premium, and Personal collections; search, category, favorites, preview, apply |
| OS ULTRA | Spatial modes, output compatibility, intensity, renderer status, bypass |
| AI Pickup | Device recommendation, profile provenance/confidence, A/B preview, apply/undo |
| Device Center | Available endpoints, actual active route, per-output profile, compatibility |
| Audio Lab | Spectrum, calibration, tests, channel check, diagnostics and reports |
| Settings & Premium | Language, theme, privacy, backup/sync, subscription and entitlements |

A compact bottom navigation should expose only the highest-frequency destinations; secondary destinations live in a clearly labeled Studio/Tools area. Every button must have a working action or an explicit planned state—never a dead control.

## 5. Free and Premium product design

### Free — complete everyday sound

- **Hybrid Lite (planned):** an original, restrained Dr.-Dre × Dolby-inspired tonal profile using the core EQ/tone path and shared safe headroom/limiter protection. No advanced spatial renderer, HRTF/convolution, or advanced dynamics. It remains useful on its own and is not an artificially crippled trial.

- 10-band graphic equalizer with safe manual range.
- A curated starter collection of original genre/listening presets.
- Bass Booster, Treble Enhancement, Vocal Enhancement.
- Flat Reference, bypass, reset, and safe gain management.
- Basic on-device AI Pickup with generic fallback and clear rationale.
- Local device profile and personal preset save/rename/delete at a practical basic level.
- Basic playback information and spectrum view.
- Access to core player and offline-first controls.

### Premium — advanced control and personalization

- **OS Signature Hybrid / OS ULTRA (planned flagship):** the full Outer Sonic interpretation of controlled cinematic sub-bass and kick impact, clean forward vocals, precise presence, smooth detail/air, and a separately validated spatial layer. Premium value comes from better control, measured correction, advanced dynamics and spatial rendering—not simply higher EQ gain. Keep the spatial layer labelled by actual renderer capability; make no Dolby Atmos, object-audio, HRTF, or multichannel claim until that implementation exists and is validated.

Premium should unlock genuine additional capabilities, not merely stronger arbitrary EQ boosts:

- Parametric EQ mode with filter types, frequency, Q, gain, and channel scope.
- Expanded original sound-scene and precision preset collection.
- Advanced tone and dynamics tools after DSP validation.
- Measurement-based headphone correction profiles and advanced profile management, subject to dataset licenses and provenance.
- Volume-aware equal-loudness compensation after calibration and safety work.
- Advanced spectrum/measurement/diagnostic tools.
- OS ULTRA advanced spatial experiences only after the relevant renderer and route are validated.
- Personalization, backup/cloud sync, and advanced AI features when their privacy, service, and billing systems are actually implemented.

The base peak-safety path, flat reset, and full bypass must never be paywalled. Premium entitlement must be enforced by a real Play Billing integration before any premium capability is described as unlocked.

## 6. Original preset catalogue

The detailed initial 12 Free + 12 Premium proposal and candidate 10-band vectors are tracked in Issue #4.

Preset families must remain distinct:

- **Genre/character EQ:** Pop, Rock, Jazz, Classical, Deep Bass, Vocal, Podcast, etc.
- **Output protection/translation:** Phone Speaker Safe and other capability-limited curves.
- **Measured device correction:** AutoEQ-style profile for an exact measured model, with source, target, confidence, and version.
- **Spatial scenes:** OS ULTRA modes that use a spatial renderer; not ordinary EQ curves.

A preset must include ID, name, tier, category, 10-band curve or parametric filters, tone values, headroom requirement, required DSP modules, version, description, and test status. Stronger gains are not automatically better. The complete filter cascade must be analyzed before release and its automatic preamp/headroom must be derived from response measurement, not guessed from a slider maximum.

The active development branch now contains 12 original Free recipes and 12 Premium catalogue entries. Premium entries are visible as locked previews and cannot be applied because production Play Billing entitlement is not implemented. Night Listening remains planned until volume-aware equal-loudness support is validated; Live Stage and Cinema Spatial remain planned until a validated OS ULTRA renderer exists; Custom Signature is a Personal-preset workflow placeholder, not a baked curve. All recipe vectors are candidate starting points, not measured headphone correction. Personal preset create/save/rename/duplicate/favorite/categorize/delete is implemented as local-only v1 on the active branch; cloud sync and import/export remain follow-up work.


### Hybrid tonal identity — Dr. Dre × Dolby reference, Outer Sonic implementation

The approved product direction combines the **controlled sub-bass / punch / clean low-mid character** used as a Dr. Dre-style mixing reference with the **vocal definition, instrument separation, smooth detail and spatial openness** used as Dolby-style listening references. These are tonal and listening goals, not a claim that either reference supplied the DSP implementation or that Outer Sonic is affiliated with or certified by Dolby or Beats.

- Free gets a selectable **Hybrid Lite** version with a modest, measured tonal shape and automatic headroom.
- Premium gets **OS Signature Hybrid**, with advanced parametric shaping, controlled dynamics and the full OS ULTRA spatial layer only as its renderer milestones become real.
- The user's browser-provided 10-band values are subjective reference curves, not official Dolby/Dr. Dre/Beats specifications and not measured targets. Do not ship those vectors unchanged.
- Strong sub-bass must remain tight; reduce low-mid masking rather than indiscriminately boosting all bass bands. Preserve vocal centre and transient attack. Treble should resolve detail without harshness or fatigue; 8–16 kHz boosts must be validated on actual transducers/routes, not assumed to be audible or beneficial.
- The Hybrid profile must not stack an independent Bass Boost on top of an already elevated low shelf. Derive automatic preamp from the full combined filter response. The user's suggested fixed -5/-6 dB preamp is a listening starting point only; it must not replace Outer Sonic's combined-response automatic headroom calculation.
- A light compressor is optional and content-dependent. Do not flatten transients or use loudness increase as a substitute for sound quality. Keep safety limiter, bypass and neutral reset available to everyone.
- An EQ curve alone cannot produce Dolby Atmos, object-based rendering, HRTF binaural output or true 3D surround. OS ULTRA V1 remains stereo widening/delayed-side processing; later HRTF/convolution work requires licensed, attributable measurement data and separate mono/phase/latency tests.

**Release gate:** measure combined frequency response, peak/true-peak estimate, clipping, RMS/loudness delta, channel correlation/mono fold-down, latency and CPU; then conduct level-matched A/B listening across music, speech, film and gaming on physical output devices. CI/virtual DSP tests cannot establish subjective superiority or physical route support.

## 7. Audio engine roadmap

### Required foundation before premium sound recipes

1. Explicit preamp and automatic headroom based on the maximum combined frequency-response gain of all active filters.
2. A documented peak limiter with attack/release and predictable ceiling. Distinguish sample-peak limiting from oversampled true-peak limiting.
3. Parameter smoothing to avoid clicks and zipper noise during changes.
4. Parametric EQ with verified biquad stability and sensible filter ranges.
5. Tone stages with conservative defaults and independent bypass.
6. Optional compressor/dynamics with clear purpose, gain reduction meter, and tested latency.
7. Float PCM processing where supported, followed by safe conversion to the output format.
8. Performance profiling: CPU, allocations, underruns, latency, sustained battery and thermal behavior.

The current processor supports PCM16 in the Internal Player. Five-band PEAK/LOW SHELF/HIGH SHELF parametric EQ is implemented in the development branch and shares the combined auto-headroom calculation with the graphic EQ and tone stages. This blueprint does not declare float PCM, external app integration, or device-wide processing complete.

## 8. OS ULTRA spatial roadmap

- **V1 (implemented):** opt-in stereo mid/side widening and quiet 5 ms delayed-side reflection on supported stereo PCM16.
- **V1 validation:** level-matched listening, mono compatibility, phase/correlation, frequency response, peak behavior, latency, CPU and sustained playback.
- **V2 research:** speaker/headphone-specific profiles, conservative crossfeed, stable width, and artifact controls where tests justify them.
- **V3 research:** headphone binaural rendering using properly licensed, validated HRTF impulse-response datasets, convolution, sample-rate handling, personalization and measured latency.
- **V4 research:** multichannel/object-based decoding/rendering only where codecs, metadata, decoder, device route, and applicable licensing are all supported.

OS ULTRA v1 is not Dolby Atmos, HRTF, head tracking, or a discrete 5.1 decoder. A marketing comparison to Dolby requires a defined test corpus, comparable output conditions, and independent listening/measurement evidence.

## 9. Device intelligence and AI Pickup

Profile provenance order:
1. Verified measurement profile for the exact device/model and relevant mode.
2. Manufacturer or standards-documented profile.
3. User-calibrated profile.
4. Generic device-family fallback.

Each recommendation records its source, confidence, rationale, and date/version. Android-reported name/type alone cannot infer frequency response, fit, codec quality, or model-specific tuning. AirPods Pro on Android remains generic TWS until a validated exact profile is available.

## 10. Quality standard and release gates

Every DSP/preset/renderer change requires:
- Unit tests for bounds, migrations, filter stability, bypass and state reset.
- Digital fixtures: silence, impulse, sweep, pink noise, multitone, speech/music samples with appropriate rights.
- Measured response, peak and estimated true peak, RMS/loudness change, channel correlation, clipping, and latency.
- Level-matched A/B listening, including mono compatibility and fatigue/artifact review.
- Physical route matrix: phone speaker, wired headset, AirPods Pro, other TWS, Bluetooth speaker, USB DAC.
- CPU/memory/underrun/battery checks on physical devices before release claims.

A green GitHub Actions run proves the automated tasks in that workflow passed; it does not prove acoustic superiority or physical compatibility.

## 11. GitHub execution plan

Implementation is tracked through:
- Issue #3 — Audio Engine v2: https://github.com/0utershouse-id/outer-sonic-android/issues/3
- Issue #4 — Preset Studio: https://github.com/0utershouse-id/outer-sonic-android/issues/4
- Issue #5 — Measured headphone correction: https://github.com/0utershouse-id/outer-sonic-android/issues/5
- Issue #6 — OS ULTRA spatial renderer: https://github.com/0utershouse-id/outer-sonic-android/issues/6
- Issue #7 — Sound Studio information architecture: https://github.com/0utershouse-id/outer-sonic-android/issues/7

Keep the existing staged PR chain intact. Work in small commits on the active feature branch, require CI (lint, unit tests, debug APK) for every pushed change, and use physical-test evidence for release acceptance. Do not merge the draft PRs automatically.

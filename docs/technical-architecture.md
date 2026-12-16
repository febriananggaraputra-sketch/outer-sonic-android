# Outer Sonic — Technical Architecture

**Target:** Native Android application, Android-first  
**Architecture style:** modular, offline-first, internal playback first

## 1. High-level modules

### Android application
- Kotlin.
- Jetpack Compose UI.
- Navigation and app lifecycle.
- Dependency injection to be selected after the initial module skeleton.
- Media3 for internal audio/video playback.

### Core audio
- Playback session and output-routing contracts.
- Audio format, channel, and sample-rate handling.
- Audio focus and lifecycle handling.
- Internal Player-to-DSP connection.
- Explicit processing state and bypass.

### DSP engine
- Stable Kotlin-facing processing interface.
- Deterministic reference implementation for testability.
- Native C/C++ processing only where profiling demonstrates a need.
- No allocations, disk access, network access, or blocking work in a real-time audio callback.
- Parameter smoothing and safe gain staging.
- Sample-rate/channel configuration and reset handling.

### Device intelligence
- Output device detection through supported Android APIs.
- Device family and capability classification.
- Verified profile repository.
- User profile overrides.
- Conservative fallback behavior.
- Bluetooth route/codec/offload observations where exposed by Android.

### Data
- Local preferences and audio settings.
- Local preset database.
- Device profile metadata and profile provenance.
- Optional cloud synchronization model.
- Subscription/entitlement state kept separate from audio processing state.

### AI
- Recommendation layer separate from the DSP engine.
- Local rules/basic model first.
- Optional cloud-assisted capabilities with explicit network/privacy behavior.
- Output constrained by validated DSP parameter ranges.
- AI result must include rationale, profile confidence/provenance, and fallback behavior.

## 2. Internal playback pipeline

Conceptual pipeline:

1. Media source selection.
2. Media3 playback/decoder.
3. PCM or supported audio processing integration point.
4. Outer Sonic DSP chain.
5. Android output route.
6. Speaker/headphone/DAC/Bluetooth output.

The exact integration point must be proven in a technical spike before the DSP architecture is frozen. It must preserve playback lifecycle, audio focus, format changes, channel layout, and video/audio synchronization.

DSP ordering is configurable only where validated. A baseline chain may include:
- Input gain/preamp.
- Equalization.
- Bass/treble and clarity modules.
- Dynamics/compression.
- Limiting and clipping protection.
- Optional spatial processing.
- Output safety/gain stage.

Do not assume every processing stage should always be enabled. Bypass must restore a predictable unprocessed path.

## 3. External audio integration

External integration is an adapter capability, not the foundation of the product.

Possible routes:
- Android audio effect attached to a supported audio session.
- Documented OEM audio extension or vendor integration.
- Supported external DSP hardware.
- Other documented APIs with source-app consent and OS permission.

Constraints:
- Do not depend on deprecated global output session-0 insertion as a universal solution.
- AudioPlaybackCapture is not a universal route and is subject to source-app policy and OS restrictions.
- Communication/voice paths are restricted and must not be assumed capturable.
- No root, ADB, Shizuku, hidden API, DRM circumvention, or permission bypass.
- Report states separately: detected, compatible, processing attached, processing verified, unavailable, and unknown.
- Never equate foreground app detection with successful audio processing.

## 4. Device/profile architecture

A device profile should include:
- Stable internal profile ID.
- Manufacturer/model identifiers when available.
- Device family and connection type.
- Supported channel and sample-rate information where exposed.
- Measurement source and verification status.
- EQ/parameter recommendations.
- Safe gain ceiling and profile notes.
- Profile version and last update.

Profile confidence levels:
1. Verified measurement profile.
2. Manufacturer/documented profile.
3. User-calibrated profile.
4. Generic device-family fallback.

The system must never label a generic profile as a verified AutoEQ or measured profile.

## 5. Bluetooth and external hardware

- Listen for supported output route changes.
- Handle device connect/disconnect and audio focus changes.
- Avoid forcing Bluetooth codec settings or developer options.
- Account for offload and OEM processing behavior.
- Test A2DP and BLE Audio on emulators where supported, then verify on physical hardware.
- USB audio and external DSP support must be capability-based and protocol-specific.
- External DSP bridges must use documented vendor APIs/protocols.

AirPods Pro is a reference physical TWS test device, not a guarantee that Apple-specific features are controllable on Android.

## 6. Voice enhancement

Voice enhancement is a separate feature module from media playback DSP.

Potential components:
- Acoustic echo cancellation.
- Noise suppression.
- Automatic gain control.

Use platform/device-provided effects only where supported and appropriate. Do not claim system-wide enhancement of arbitrary calls or meeting apps. Any microphone use must be initiated by a user-facing feature with a clear permission rationale and visible status.

## 7. Local-first and cloud boundaries

### Local
- Playback.
- Core DSP.
- Manual audio controls.
- Presets.
- Basic device detection.
- Basic AI recommendations where feasible.
- App settings.

### Cloud (optional)
- Account authentication.
- Preset/profile synchronization.
- Backup/restore.
- Subscription entitlement.
- Profile database updates.
- Advanced AI features that require hosted models.

A cloud outage must not disable core local playback or DSP.

## 8. Security and privacy

- Request only necessary permissions.
- Do not collect contacts or location for core audio functions.
- Microphone access only for explicit measurement/voice features.
- Avoid collecting raw audio by default.
- Keep credentials and signing keys out of source control.
- Use GitHub Actions secrets for CI credentials when needed.
- Document data collection and retention before enabling cloud features.

## 9. Build and module growth

Create modules incrementally. Do not generate empty placeholder modules for every future capability in the first commit. Add a module when its API boundary and first implementation are understood.

Proposed future structure:
- app
- core:common
- core:audio
- core:dsp
- core:device
- core:data
- feature:home
- feature:player
- feature:equalizer
- feature:presets
- feature:ai-pickup
- feature:surround
- feature:device-center
- feature:compatibility
- native:audio-engine (only if justified)
- backend (separate deployment lifecycle)

## 10. Architectural decision records

Decisions to document as ADRs before implementation:
- Media3 integration point for custom DSP.
- DSP callback/processing API and audio backend.
- Kotlin versus native C++ boundary based on profiling.
- Local database and migration policy.
- Dependency injection strategy.
- Cloud/backend provider and data regions.
- Billing and entitlement implementation.
- External-app compatibility adapter design.


## 11. OS Virtual Surround v1 boundary

The first implementation is limited to the Internal Player's interleaved stereo PCM16 path. It uses bounded mid/side width extension with a quiet 5 ms delayed reflection derived from the stereo side component. It does not synthesize discrete surround channels, perform HRTF convolution, use head tracking, or claim Dolby processing. Mono, multichannel, unsupported PCM formats, and encoded passthrough remain on the normal unprocessed path. The feature is opt-in; the UI distinguishes PCM reaching the processor from frames on which the enabled effect is actually applied. Automated tests cover bypass fidelity, side widening, 5 ms reflection timing at 48 kHz and 44.1 kHz across input-buffer boundaries, steady centered-mono preservation, unsupported mono/multichannel/float-PCM formats, and PCM16 output bounds. Physical listening evaluation, latency checks, and device-specific validation are still required before tuning or making quality claims.

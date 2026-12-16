# Outer Sonic for Android

**Outer Sonic** is an Android-first audio enhancement app focused on reliable internal playback, transparent DSP processing, and device-aware sound recommendations.

## Product direction

- **Brand:** Outer Sonic, using the approved Sonic Core master logo.
- **Visual identity:** graphite surfaces with electric cyan, turquoise, and cool-white accents.
- **Platform:** Android first.
- **Architecture:** Internal Player + Adaptive Integration + modular DSP.
- **Normal use:** no root, ADB, or Shizuku requirement.
- **Operating principle:** a feature is shown as active only when its processing path reports that it received supported audio.

## Current implementation

The Android application currently contains:

- Jetpack Compose app shell, Home, Player, and Device Center navigation.
- Approved Outer Sonic logo packaged as the Android adaptive launcher icon and Home brand mark.
- Android output inventory using `AudioManager`, with automatic refresh when Android reports output endpoints added or removed.
- Internal Player route observation from the `AudioTrack` created by Media3, including routing-change callbacks and the route reported during playback.
- Media3 Internal Player for supported local audio/video and compatible direct media URLs.
- Background playback through a MediaSession service.
- PCM16 10-band peaking EQ with per-band gain controls.
- Five-band PEQ (PEAK, LOW SHELF, HIGH SHELF) with frequency, Q/shelf slope, gain, smoothing, and combined auto-headroom.
- Separate low-shelf Bass Booster, 2.5 kHz Vocal Enhancement, and high-shelf Treble Enhancement.
- Preset Studio catalogue: 12 original Free presets and 12 Premium previews with tier, category, required-module, availability, version, and validation metadata. Premium entries remain locked until billing exists.
- Personal Presets: save, apply, rename, duplicate, favorite, categorize, and delete up to 50 local presets containing the complete Internal Player EQ/tone/preamp/headroom/PEQ state. Cloud sync and import/export remain planned.
- Bypass and output soft-clipping protection in the PCM chain.
- AI Pickup v1: a deterministic, on-device device-category recommendation engine using Android-reported output type and product name.
- Local per-output profile storage for recommended or custom EQ/tone settings, including master bypass state.
- OS ULTRA (product-facing name for OS Virtual Surround v1) in the Internal Player: opt-in mid/side stereo widening with a quiet 5 ms delayed-side reflection for supported stereo PCM16 streams.
- External Audio service prototype: user-started foreground notification with Bypass/Resume and Turn Off controls, plus optional Android media-session source-app status. It does not yet attach an external DSP effect, so it does not process Spotify, YouTube or other third-party audio.

AI Pickup profiles are conservative starting curves, not measured calibration. For example, an Android-reported product name such as AirPods Pro can be grouped into a generic TWS category; this is not an AirPods-specific frequency-response profile. Available outputs are not proof of the active media route.

## Not yet complete

- Profile export/import, cloud sync, and profile history.
- Verified playback and DSP behavior on physical Android devices.
- Broad PCM encoding support and performance profiling.
- External Audio DSP integration for compatible third-party audio sessions; the current External Audio code is notification/service and media-session status only, with no third-party DSP attached.
- Physical listening and routing validation of OS Virtual Surround across supported output devices; HRTF/binaural processing, head tracking, and true multichannel rendering are not implemented.
- Cloud sync, accounts, subscriptions, and premium entitlements.
- Signed release APK/AAB and release validation.

The current EQ pipeline accepts PCM16. Passthrough and unsupported PCM formats may bypass the processor. DSP in this stage applies to the Internal Player only; the app does not claim universal system-wide processing or access to audio from every third-party app.

## Architecture and constraints

- `app/` — Android application and composition root
- `docs/` — product, architecture, quality, and roadmap documents
- DSP remains modular; native code will be added only if profiling justifies it.
- Android device discovery automatically refreshes available endpoints, but does not guarantee or identify active media routing.
- DRM-protected services, call paths, and third-party applications may restrict audio processing. No capture bypass or permission circumvention is planned.
- Digital signal tests cannot replace acoustic testing of speakers, headphones, fit, codecs, and listening environments.
- The approved user-provided logo remains the brand master.

## Development status

The project is under active staged development. Internal Player, PCM16 EQ/tone processing, AI Pickup v1, route observation, and OS ULTRA spatial v1 are implemented on `feature/internal-player`. The Sound Studio includes a dedicated built-in preset library and redesigned player controls. GitHub Actions validates Android lint, unit tests, and debug APK assembly per pushed commit. Physical-device playback/DSP validation, user-managed preset save/rename/duplicate/delete, performance profiling, billing/cloud features, and signed release validation remain outstanding. No production-ready APK is claimed until those gates pass.


Adaptive Integration for the Internal Player now reads the route reported by its own Media3 AudioTrack while playing. A routed device is matched to AI Pickup only when the route and available-output inventory have one unique match. This is not system-wide audio processing and it does not auto-apply sound settings.

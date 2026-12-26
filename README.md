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
- Preset Studio catalogue: 15 original Free presets and 15 Premium previews with tier, category, required-module, availability, version, and validation metadata. Premium entries remain locked until billing exists.
- Personal Presets: save, apply, rename, duplicate, favorite, categorize, and delete up to 50 local presets containing the complete Internal Player EQ/tone/preamp/headroom/PEQ state. Cloud sync and import/export remain planned.
- Bypass and output soft-clipping protection in the PCM chain.
- AI Pickup v1: a deterministic, on-device device-category recommendation engine using Android-reported output type and product name.
- Local per-output profile storage for recommended or custom EQ/tone settings, including master bypass state.
- OS ULTRA (product-facing name for OS Virtual Surround v1) in the Internal Player: opt-in mid/side stereo widening with a quiet 5 ms delayed-side reflection for supported stereo PCM16 streams.
- External Audio integration (experimental, best-effort): a user-started foreground service with Bypass/Resume and Turn Off controls; optional Android media-session source-app status; validated player-session Equalizer control where a supported session event is exposed; and a deprecated Android global output-mix session-0 Equalizer fallback. Availability and behavior vary by Android release, OEM, source app, and output route. Effect control or native band readback is not proof that third-party audio was audibly processed. No Spotify/YouTube or system-wide compatibility is guaranteed.
- OS ULTRA external tonal bridge: maps available Internal Player tonal recipes to the frequency bands exposed by a supported Android native Equalizer as a best-fit approximation. It cannot reproduce OS ULTRA's stereo widening or delayed-side reflection.

AI Pickup profiles are conservative starting curves, not measured calibration. For example, an Android-reported product name such as AirPods Pro can be grouped into a generic TWS category; this is not an AirPods-specific frequency-response profile. Available outputs are not proof of the active media route.

## Offline and online use

Outer Sonic's core app and local audio workflow do not require sign-in or an internet connection. For reliable offline playback, choose audio/video files stored on the device with Open audio or Open video. Built-in presets, the supported Internal Player DSP path, AI Pickup v1 recommendations, saved Personal Presets, and local EQ/device-profile settings are on-device features.

Online playback accepts compatible direct HTTPS media URLs in the Internal Player, including supported Media3 HLS/DASH streams. A URL is streamed, not downloaded or cached by Outer Sonic; it needs an active connection. A document provider such as a cloud drive may also need internet even when opened through the file picker, so save the file to device storage before relying on offline playback.

External Audio remains a separate experimental Android effect path. Offline/online availability does not make it universal system-wide DSP and does not guarantee processing of Spotify, YouTube, or other third-party apps.

The Free monetization rule is one small banner slot at most on Home or the Free Preset library, only when online, consent allows requests, an ad unit is configured, and audio is not actively playing. No full-screen, app-open, interstitial, rewarded, video, notification, or playback-screen ads are allowed. Verified Premium and Owner/Owner Team accounts must never request ads. No live ad SDK or AdMob IDs are configured in this build, so no ads are currently served. Premium is intended to include ad-free use and OS ULTRA, but sign-in, Play Billing, purchase verification and restore are not implemented yet; Premium cannot currently be purchased or activated.

See docs/offline-online-and-monetization.md for the acceptance rules and integration gates.

## Not yet complete

- Profile export/import, cloud sync, and profile history.
- Verified playback and DSP behavior on physical Android devices.
- Broad PCM encoding support and performance profiling.
- Physical, repeatable A/B verification of the External Audio native-EQ signal path per Android/OEM, source app, and output route. The current adapter is experimental and best-effort; session detection, effect control, or band readback alone does not establish audible processing.
- Physical listening and routing validation of OS Virtual Surround across supported output devices; HRTF/binaural processing, head tracking, and true multichannel rendering are not implemented.
- AdMob/UMP consent and live Free banner serving; account sign-in, Play Billing, purchase verification/restoration, cloud sync, and Premium entitlements.
- Signed release APK/AAB and release validation.

The Internal Player EQ pipeline accepts supported PCM16 audio; OS ULTRA v1 specifically requires stereo PCM16. Unsupported formats may bypass the DSP. External Audio is a separate, best-effort path through Android native Equalizer effects when a compatible session or output-mix controller is available. It is not a universal post-mix processor, does not capture/re-inject other apps, and must not be described as guaranteed Spotify/YouTube or system-wide processing.

## Architecture and constraints

- `app/` — Android application and composition root
- `docs/` — product, architecture, quality, and roadmap documents
- DSP remains modular; native code will be added only if profiling justifies it.
- Android device discovery automatically refreshes available endpoints, but does not guarantee or identify active media routing.
- DRM-protected services, call paths, and third-party applications may restrict audio processing. No capture bypass or permission circumvention is planned.
- Digital signal tests cannot replace acoustic testing of speakers, headphones, fit, codecs, and listening environments.
- The approved user-provided logo remains the brand master.

## Development status

The project is developed through a sequential chain of open/draft feature pull requests; `main` remains unchanged pending explicit approval. The active chain includes the Internal Player, PCM16 EQ/PEQ and tone processing, AI Pickup v1, local Personal Presets, Sound Studio navigation, OS ULTRA v1, and experimental External Audio native-EQ integration. Personal Presets already support local save, apply, rename, duplicate, favorite, categorize, and delete; cloud sync and import/export remain planned.

On 22 December 2026, CI #425 passed **142 Audio Engine JVM + 115 App JVM + 44 API 35 emulator tests = 301 passed, 0 failures, 0 errors, 0 skipped**. All 18 `TruePeakLimiterAudioProcessorTest` cases and all 18 `OversampledTruePeakMeterTest` cases passed. The CI #425 test-report archive was downloaded and every JUnit XML report was independently parsed. The workflow also compiled the paired `OversampledTruePeakMeterAllocationMicrobenchmark` scenarios and assembled the Debug, unsigned Release, and AndroidX benchmark APKs. The new microbenchmarks compare the former per-frame block API call with the scalar stereo-frame API using the same pre-generated 480-frame stereo fixture. They have not been executed on physical hardware; therefore no allocation reduction or timing improvement is claimed. No physical listening, CPU/allocation result, latency, underrun, thermal, or output-route validation is claimed.

The user-reported QA APK 0.3.15 smoke feedback remains qualitative only; the exact device, Android build, feature, source app, preset, and output route were not recorded. An OS ULTRA physical microbenchmark harness is present and compiles in CI, but its measurements have not been run on a physical device. External signal-path A/B testing, physical DSP/acoustic/performance validation, advanced HRTF/binaural rendering, cloud/billing features, and signed release validation remain outstanding. No production-ready APK is claimed until the release gates pass.

Adaptive Integration for the Internal Player now reads the route reported by its own Media3 AudioTrack while playing. A routed device is matched to AI Pickup only when the route and available-output inventory have one unique match. This is not system-wide audio processing and it does not auto-apply sound settings.

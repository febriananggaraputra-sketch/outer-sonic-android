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

## Not yet complete

- Profile export/import, cloud sync, and profile history.
- Verified playback and DSP behavior on physical Android devices.
- Broad PCM encoding support and performance profiling.
- Physical, repeatable A/B verification of the External Audio native-EQ signal path per Android/OEM, source app, and output route. The current adapter is experimental and best-effort; session detection, effect control, or band readback alone does not establish audible processing.
- Physical listening and routing validation of OS Virtual Surround across supported output devices; HRTF/binaural processing, head tracking, and true multichannel rendering are not implemented.
- Cloud sync, accounts, subscriptions, and premium entitlements.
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

### Latest verified status — 30 December 2026

**Repository and PR chain:** the repository currently has 56 branches, 34 open pull requests, and 6 open issues. The default branch `main` remains unchanged at `16cc192fc9dbae764b09ad056dc78a7e8409cba3`. PR #58 was merged into its immediate feature parent PR #38 on `feature/os-ultra-truepeak-spectral-noise`; merge commit and current PR #38 head: `3b76b97708ca948c81c243ff9df6241ba46a6484`. PR #38 remains Open/Draft. PR #39 is the documentation-only child of PR #38 and remains Open/Draft. PR #59 is a separate External Audio capability-status child of PR #38 and remains Open/Draft.

**PR #59 exact-head CI #583 and QA install identity — 30 December 2026:** GitHub Actions run [52753441664](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52753441664) completed successfully on exact head `cd3da6b77f076a8348606c56852ed12acf2a0972`. The new `Verify QA APK install identity` step passed using Android `aapt`; this run's Debug package ID is `com.outersonic.app.osultraqa.r583.a1`. This fixes the collision between the previous fixed QA Debug package ID and a fresh runner's ephemeral debug signing certificate by assigning a unique run/attempt package identity. It permits side-by-side QA installs without uninstalling the previous app or clearing its data; each CI run is a separate QA app, not an in-place update. The Release application ID and release signing configuration are unchanged.

All 31 JUnit XML files were downloaded and independently parsed: **166 Audio Engine JVM + 144 App JVM + 63 API 35 emulator = 373 passed, 0 failures, 0 errors, 0 skipped**. Debug APK artifact [18243015195](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52753441664/artifacts/18243015195) was extracted and verified; SHA-256 `a28ad3d320d9edc0cb6be4d8dcd8cff4a449deb54729a2ac641c858301b36028`. This is a Debug QA APK, not a signed release. Package identity verification is CI evidence only: installation and Device Center visual review on the user's physical Android device remain pending.

**PR #59 prior exact-head CI #581:** run [52560643505](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52560643505) passed on previous head `b3465f2398dd88439419c60f34d0f8cf12b8d500`, also with 373 passing tests. CI #583 supersedes it for current-head validation. Benchmark APK packaging in either run is not benchmark execution or physical performance evidence.

**PR #59 capability-status slice:** Device Center now projects the read-only Android effect inventory and current native-EQ controller telemetry into separate evidence layers. It records OPEN/CLOSE session announcements only after OS sender package/UID validation, and clears event metadata when the service stops or Notification Access disconnects. Six new projection JVM tests, two status-hub lifecycle JVM tests, and two Compose UI tests passed. The live projection intentionally remains `NOT_VERIFIED`: descriptor availability, authenticated event announcements, acquired control, enabled state, and native band readback are not proof that a third-party signal path is being processed. The change does not alter DSP coefficients, native EQ mapping, or the session-0 compatibility behavior.

**External Audio physical QA:** the user has confirmed the PR #58 Debug build works on the device/setup they tested. This remains a result for that configuration only. PR #59's Device Center capability-status UI still needs physical visual review on the user's device; no broader source-app/route compatibility is implied.

**OS ULTRA and true-peak boundaries:** OS ULTRA v1 remains bounded mid/side widening plus a low-level 5 ms delayed-side reflection for supported stereo PCM16 in the Internal Player. It is not HRTF, personalized binaural rendering, Dolby Atmos, 5.1 decoding, or object audio. External Audio native EQ remains tonal approximation only. The experimental true-peak limiter research remains disconnected from the Internal Player; the test interpolators are not certified meters.

**Remaining gates:** physical UI review for PR #59, broader External Audio compatibility evidence by Android build/device/source app/output route, physical benchmark timing, acoustic measurements, level-matched listening, and signed release validation. Keep JVM, emulator, synthetic DSP, physical signal-path and listening evidence separate.


The project is developed through a sequential chain of open/draft feature pull requests; `main` remains unchanged pending explicit approval. The active chain includes the Internal Player, PCM16 EQ/PEQ and tone processing, AI Pickup v1, local Personal Presets, Sound Studio navigation, OS ULTRA v1, and experimental External Audio native-EQ integration. Personal Presets already support local save, apply, rename, duplicate, favorite, categorize, and delete; cloud sync and import/export remain planned.

On 22 December 2026, CI #425 passed **142 Audio Engine JVM + 115 App JVM + 44 API 35 emulator tests = 301 passed, 0 failures, 0 errors, 0 skipped**. All 18 `TruePeakLimiterAudioProcessorTest` cases and all 18 `OversampledTruePeakMeterTest` cases passed. The CI #425 test-report archive was downloaded and every JUnit XML report was independently parsed. The workflow also compiled the paired `OversampledTruePeakMeterAllocationMicrobenchmark` scenarios and assembled the Debug, unsigned Release, and AndroidX benchmark APKs. The new microbenchmarks compare the former per-frame block API call with the scalar stereo-frame API using the same pre-generated 480-frame stereo fixture. They have not been executed on physical hardware; therefore no allocation reduction or timing improvement is claimed. No physical listening, CPU/allocation result, latency, underrun, thermal, or output-route validation is claimed.

Latest Android CI run #439 on 23 December 2026 (GitHub Actions run 51260148722) passed on the exact PR #38 head: **151 Audio Engine JVM + 115 App JVM + 47 API 35 emulator = 313 passed, 0 failures, 0 errors, 0 skipped**. All 20 TruePeakLimiterAudioProcessorTest methods passed. The workflow completed Android checks, Debug and unsigned Release APK packaging, AndroidX benchmark APK packaging, Compose UI emulator tests, and report upload. Five new synthetic band-limited stereo-noise scenarios passed a test-only 16x/32-tap cross-check; the worst recorded output estimate was 0.84210795 against a nominal 0.92 ceiling. This is synthetic-corpus evidence only. The 16x estimator is not standards-certified, the limiter remains experimental and disconnected from the Internal Player, and no physical-device benchmark or listening result is claimed.

The user-reported QA APK 0.3.15 smoke feedback remains qualitative only; the exact device, Android build, feature, source app, preset, and output route were not recorded. An OS ULTRA physical microbenchmark harness is present and compiles in CI, but its measurements have not been run on a physical device. External signal-path A/B testing, physical DSP/acoustic/performance validation, advanced HRTF/binaural rendering, cloud/billing features, and signed release validation remain outstanding. No production-ready APK is claimed until the release gates pass.

Adaptive Integration for the Internal Player now reads the route reported by its own Media3 AudioTrack while playing. A routed device is matched to AI Pickup only when the route and available-output inventory have one unique match. This is not system-wide audio processing and it does not auto-apply sound settings.


Latest OS ULTRA validation on 23 December 2026 adds two exact-head CI results. PR #40 / CI #442 passed **152 Audio Engine JVM + 115 App JVM + 47 API 35 emulator = 314 passed, 0 failures, 0 errors, 0 skipped**. Its new digital response test covers 24 frequencies from 20 Hz to 20 kHz across three output profiles and two intensity levels (144 combinations); it is a transfer-function regression, not an acoustic measurement. PR #41 / CI #446 passed **153 Audio Engine JVM + 115 App JVM + 47 API 35 emulator = 315 passed, 0 failures, 0 errors, 0 skipped**. It fixes Internal Player service recreation so the complete persisted OS ULTRA state, including the selected output profile, is restored atomically. Both reports were downloaded and JUnit XML was independently parsed. Debug, unsigned Release, and benchmark instrumentation APK artifacts were assembled; no physical benchmark or acoustic listening result is claimed. PRs #40 and #41 remain Open/Draft and unmerged; `main` remains unchanged.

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

### Latest verified status — 31 December 2026

**Repository and PR chain:** the repository has **56 branches, 32 open pull requests, and 6 open issues**. The default branch `main` remains unchanged at `16cc192fc9dbae764b09ad056dc78a7e8409cba3`. PR #59 (External Audio capability status) was merged into feature parent PR #38 using merge commit `e93869154afdbcbdfe223ebc89ea688f90e9f90f`. Documentation-only PR #39 was subsequently merged into PR #38 using merge commit `bdbffd30934b6fcd0e38025d9a10c5c8331669d0`. PR #38 remains Open/Draft on `feature/os-ultra-truepeak-spectral-noise`, based on `test/os-ultra-truepeak-high-frequency-crosscheck` at `5f484755393eef8af4995573d848b66ec2c2ce82`, with current head `2092adb8ac9b8452b20163f9ac025ea889cfc922`. No Stage 6 integration has been merged into `main`.

**CI #590 — exact-head verification:** GitHub Actions [run 52911766012](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52911766012) passed all workflow steps on exact PR #38 head `bdbffd30934b6fcd0e38025d9a10c5c8331669d0`. Android checks, QA APK package verification, Debug/unsigned Release/Audio Engine benchmark APK packaging, API 35 Compose instrumentation, and test-report upload all succeeded. All 31 JUnit XML files were independently parsed: **166 Audio Engine JVM + 144 App JVM + 64 API 35 emulator = 374 passed, 0 failures, 0 errors, 0 skipped**. The verified QA package is `com.outersonic.app.osultraqa.r590.a1`. Artifacts: [Debug APK 18308715317](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52911766012/artifacts/18308715317), [unsigned Release APK 18308028722](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52911766012/artifacts/18308028722), [benchmark APK 18308467153](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52911766012/artifacts/18308467153), and [test reports 18308251873](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52911766012/artifacts/18308251873). Benchmark APK packaging is not benchmark execution. The user's physical smoke-test report applies to CI #589, not this newly generated CI #590 APK.

**CI #591 — exact-head verification:** GitHub Actions [run 52916826759](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52916826759) passed all 19 workflow steps on exact PR #38 head `2092adb8ac9b8452b20163f9ac025ea889cfc922`. Android checks, QA APK identity verification, Debug/unsigned Release/Audio Engine benchmark APK packaging, API 35 Compose instrumentation, and test-report upload all succeeded. All 31 JUnit XML files were independently parsed: **166 Audio Engine JVM + 144 App JVM + 64 API 35 emulator = 374 passed, 0 failures, 0 errors, 0 skipped**. The verified QA package is `com.outersonic.app.osultraqa.r591.a1`. Debug APK artifact [18309009267](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52916826759/artifacts/18309009267), SHA-256 `6f176ffa520cffd6ee55377397deb8bc103021b0356132408236b8390fc34e19`; unsigned Release APK artifact [18309672693](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52916826759/artifacts/18309672693); benchmark APK artifact [18308789904](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52916826759/artifacts/18308789904); test reports [18310881562](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52916826759/artifacts/18310881562). Benchmark APK assembly is not physical benchmark execution. This CI validates the current documentation-only head and does not add new physical listening evidence.

**PR #59 integration — CI #584:** post-merge GitHub Actions run [52789872866](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52789872866) passed on merge commit `e93869154afdbcbdfe223ebc89ea688f90e9f90f`. Its independently parsed result was **166 Audio Engine JVM + 144 App JVM + 63 API 35 emulator = 373 passed**, with zero failures, errors, or skips. The run verified QA package identity `com.outersonic.app.osultraqa.r584.a1`, and assembled Debug, unsigned Release, and Audio Engine benchmark APK artifacts. Benchmark APK assembly is not benchmark execution.

**OS ULTRA smoke coverage — CI #585, #587, and #589:** PR #38 now includes `OsUltraPerformanceSmokeTest`, a threshold-free API 35 instrumentation diagnostic for bypass, OS ULTRA 40%, OS ULTRA 100%, and EQ + OS ULTRA 40%. CI #585 passed 374 tests, but its first timing-log collection attempt exposed a shell-wrapper defect in the subsequent CI #587 run. CI #587's Android checks and all 374 JUnit tests completed successfully; the overall workflow failed after instrumentation because the wrapper split a multi-line shell conditional. The capture script was moved to `.github/scripts/connected-tests-with-os-ultra-logcat.sh`, which starts logcat before instrumentation and preserves the original Gradle exit status.

The corrected exact-head run [CI #589 / 52829446813](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52829446813) passed all workflow steps on PR #38 head `76d55960383c33bc0e1180ea455f846054db90f7`. All 31 JUnit XML files were independently parsed: **166 Audio Engine JVM + 144 App JVM + 64 API 35 emulator = 374 passed, 0 failures, 0 errors, 0 skipped**. The four OS ULTRA timing lines were captured in the report artifact; see [the emulator smoke record](docs/measurements/os-ultra-v1-emulator-smoke.md). These hosted-emulator timings are diagnostic only and are not physical-device performance evidence.

**CI #589 Debug QA APK:** package identity was verified in the Actions log as `com.outersonic.app.osultraqa.r589.a1`. Debug APK artifact [18274111068](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52829446813/artifacts/18274111068) was downloaded and verified as an Android package; SHA-256 `0c678a82b4851dc988969718db4875294b5e95c44cf6f7f162c336f1fa2756de`. This is a Debug QA APK, not a signed Release build. The user installed and tested this CI #589 APK and reports that it works well on their tested device/setup. The exact handset model, Android build, source app, preset, and output route were not specified; this result must not be generalized to other devices or routes.

**External Audio evidence boundary:** PR #59's Device Center reports Android effect inventory, validated session announcements, and native-EQ controller telemetry as separate evidence layers. The projected signal path remains `NOT_VERIFIED`: effect inventory, session event, control acquisition, enabled state, and native band readback alone do not prove that third-party playback is audibly processed. External Audio remains best-effort and device/source/route-dependent; no universal Spotify/YouTube or system-wide compatibility is claimed.

**OS ULTRA and true-peak boundaries:** OS ULTRA v1 remains bounded mid/side widening plus a low-level 5 ms delayed-side reflection for supported stereo PCM16 in the Internal Player. It is not HRTF, personalized binaural rendering, Dolby Atmos, 5.1 decoding, or object audio. External Audio's tonal bridge cannot run the spatial renderer. The experimental true-peak limiter remains disconnected from the Internal Player; its interpolators are not standards-certified meters and no universal true-peak guarantee is claimed.

**Remaining gates:** physical AndroidX microbenchmark timing, allocation/latency/thermal measurements, route-specific OS ULTRA listening, acoustic response and level-matched A/B listening, broader External Audio compatibility evidence by Android build/device/source app/output route, explicit Device Center visual review, and signed-release validation. Keep JVM, emulator, synthetic DSP, physical signal-path, physical benchmark, and subjective listening evidence separate.

The project is developed through a sequential chain of open/draft feature pull requests; `main` remains unchanged pending explicit approval. The active chain includes the Internal Player, PCM16 EQ/PEQ and tone processing, AI Pickup v1, local Personal Presets, Sound Studio navigation, OS ULTRA v1, and experimental External Audio native-EQ integration. Personal Presets already support local save, apply, rename, duplicate, favorite, categorize, and delete; cloud sync and import/export remain planned.

On 22 December 2026, CI #425 passed **142 Audio Engine JVM + 115 App JVM + 44 API 35 emulator tests = 301 passed, 0 failures, 0 errors, 0 skipped**. All 18 `TruePeakLimiterAudioProcessorTest` cases and all 18 `OversampledTruePeakMeterTest` cases passed. The CI #425 test-report archive was downloaded and every JUnit XML report was independently parsed. The workflow also compiled the paired `OversampledTruePeakMeterAllocationMicrobenchmark` scenarios and assembled the Debug, unsigned Release, and AndroidX benchmark APKs. The new microbenchmarks compare the former per-frame block API call with the scalar stereo-frame API using the same pre-generated 480-frame stereo fixture. They have not been executed on physical hardware; therefore no allocation reduction or timing improvement is claimed. No physical listening, CPU/allocation result, latency, underrun, thermal, or output-route validation is claimed.

Latest Android CI run #439 on 23 December 2026 (GitHub Actions run 51260148722) passed on the exact PR #38 head: **151 Audio Engine JVM + 115 App JVM + 47 API 35 emulator = 313 passed, 0 failures, 0 errors, 0 skipped**. All 20 TruePeakLimiterAudioProcessorTest methods passed. The workflow completed Android checks, Debug and unsigned Release APK packaging, AndroidX benchmark APK packaging, Compose UI emulator tests, and report upload. Five new synthetic band-limited stereo-noise scenarios passed a test-only 16x/32-tap cross-check; the worst recorded output estimate was 0.84210795 against a nominal 0.92 ceiling. This is synthetic-corpus evidence only. The 16x estimator is not standards-certified, the limiter remains experimental and disconnected from the Internal Player, and no physical-device benchmark or listening result is claimed.

The user-confirmed CI #589 Debug APK smoke test is a physical test result for one unspecified device/setup only; no handset model, Android build, source app, preset, or output route was recorded. The OS ULTRA AndroidX Microbenchmark harness is present and packaged in CI but has not been executed on physical hardware. The CI #589 emulator timing log is diagnostic only. External signal-path A/B testing, route-specific physical listening, acoustic/performance validation, advanced HRTF/binaural rendering, cloud/billing features, and signed release validation remain outstanding. No production-ready APK is claimed until the release gates pass.

Adaptive Integration for the Internal Player now reads the route reported by its own Media3 AudioTrack while playing. A routed device is matched to AI Pickup only when the route and available-output inventory have one unique match. This is not system-wide audio processing and it does not auto-apply sound settings.


Latest OS ULTRA validation on 23 December 2026 adds two exact-head CI results. PR #40 / CI #442 passed **152 Audio Engine JVM + 115 App JVM + 47 API 35 emulator = 314 passed, 0 failures, 0 errors, 0 skipped**. Its new digital response test covers 24 frequencies from 20 Hz to 20 kHz across three output profiles and two intensity levels (144 combinations); it is a transfer-function regression, not an acoustic measurement. PR #41 / CI #446 passed **153 Audio Engine JVM + 115 App JVM + 47 API 35 emulator = 315 passed, 0 failures, 0 errors, 0 skipped**. It fixes Internal Player service recreation so the complete persisted OS ULTRA state, including the selected output profile, is restored atomically. Both reports were downloaded and JUnit XML was independently parsed. Debug, unsigned Release, and benchmark instrumentation APK artifacts were assembled; no physical benchmark or acoustic listening result is claimed. `main` remains unchanged.

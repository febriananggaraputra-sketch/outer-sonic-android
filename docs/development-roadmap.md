# Outer Sonic — Development Roadmap

This roadmap is stage-gated. A stage is not considered complete because screens or placeholder classes exist; its exit criteria must pass.

## Current verified snapshot — 27 December 2026

**Repository and branch audit:** repository `febriananggaraputra-sketch/outer-sonic-android`, default branch `main`. The latest API audit counted **52 branches, 38 open pull requests, and 6 open issues**. `main` remains at `16cc192fc9dbae764b09ad056dc78a7e8409cba3`. No commit or merge in this integration chain has targeted `main`.

**Active PR integration chain:** PR #46 was merged into its immediate parent PR #45 on 27 December 2026; merge commit `1a872f60ec1296097ae25027bb3b86979d759c3e`. PR #45 was then merged into its immediate parent PR #44 on 27 December 2026; merge commit `ea52214c5f438ee22404c2438802fca715125129`. PR #44 remains **Open/Draft**, with head `ea52214c5f438ee22404c2438802fca715125129` on `test/truepeak-reference-convergence` and base `630e5049e95ab2af07d9789cd6dbcbb2074fae4a` on PR #43's `test/truepeak-guard-window-sweep` branch. The comparison reports **91 commits ahead and 0 behind**. PR #43 remains Open/Draft as a child of PR #42 (base `401973e31aa779ebce0488457efda75e04a76099`). Preserve this nested chain; do not retarget any of these PRs to `main`.

**CI #565 — exact-head verification for PR #44:** GitHub Actions [run 52083768408](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52083768408) completed successfully on exact head `ea52214c5f438ee22404c2438802fca715125129` (push event for the PR head branch). All 18 workflow steps passed, including Android checks, Debug APK, unsigned Release APK, Audio Engine benchmark APK assembly, API 35 Compose emulator instrumentation, and report upload. The downloaded JUnit archive was independently parsed: **166 Audio Engine JVM + 135 App JVM + 60 Android API 35 emulator tests = 361 passed, 0 failures, 0 errors, 0 skipped** across 30 XML files. `TruePeakLimiterAudioProcessorTest` passed **33 methods**. New test-only 64x/96-tap full-chain and near-Nyquist/transient cross-checks executed and passed. Artifacts: test reports [17965109882](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52083768408/artifacts/17965109882), Debug APK [17965353181](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52083768408/artifacts/17965353181), unsigned Release APK [17965532611](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52083768408/artifacts/17965532611), and Audio Engine benchmark APK [17964824773](https://github.com/febriananggaraputra-sketch/outer-sonic-android/actions/runs/52083768408/artifacts/17964824773). Benchmark APK assembly is not benchmark execution.

**Emulator DSP-cost smoke diagnostic (CI #563):** one instrumentation smoke test processed 7,500 ms of generated PCM16 stereo audio per scenario for the ten-band EQ processor. Hosted API 35 emulator median results were 63.553 ms wall / 51.714 ms thread CPU for flat and 135.637 ms wall / 106.995 ms thread CPU for full EQ. There is no timing threshold; this is not a statistically controlled AndroidX Microbenchmark and does not measure OS ULTRA's complete spatial path, sustained physical-device performance, thermals, or battery.

**Stage 5 — External Audio:** the native Android Equalizer path remains best-effort and device-dependent. Validated direct player-session events may create app-session EQ controllers, with a deprecated global output-mix session-0 fallback where exposed. The OS ULTRA external tonal bridge is only a best-fit mapping to exposed EQ bands; it cannot transfer the Internal Player's stereo widening or delayed-side reflection. Effect acquisition, media-session detection, notification state, or band readback is not proof of an audible third-party signal change. No universal Spotify/YouTube or system-wide processing claim is allowed.

**Stage 6 — OS ULTRA:** OS ULTRA v1 remains an Internal Player feature for supported stereo PCM16 streams: bounded mid/side widening plus a quiet 5 ms delayed-side reflection, with smoothing and side-only headroom control. It is not HRTF, individualized binaural rendering, head tracking, Dolby Atmos, or multichannel/object audio. Physical performance, route-specific acoustic response, and level-matched listening remain open gates.

**True-peak research status:** CI #563's deterministic 12-scenario EQ + OS ULTRA candidate-chain characterization reported maximum test-only estimates of 0.9051744 at 64x/96-tap and 0.90529674 at 128x/192-tap for the six near-Nyquist cases; the interior-only 256x/384-tap reference maximum was 0.88980764. The 12 cases passed the nominal 0.92 ceiling check but **0/12** met the separate internal 0.8188 guard target. CI #565 subsequently ran the 64x/96-tap full-chain and transient cross-check tests successfully. These are selected synthetic, test-only numerical references, not certified true-peak measurements or guarantees for programme material. `TruePeakLimiterAudioProcessor` remains experimental and disconnected from the Internal Player; the production playback path must not be described as true-peak-limited or BS.1770-6 certified.

**Stage 7 — Offline/online resilience, account, and monetization:** core local playback and locally stored settings do not require sign-in or internet. Compatible direct HTTPS media URLs are streamed and are not downloaded/cached for offline replay. Ad eligibility is a pure policy gate; live AdMob/UMP serving is not configured. Sign-in, Play Billing, server-verified purchases, subscription restore, and cloud entitlements are not implemented. Physical network-loss/Airplane Mode checks remain outstanding.

**Documentation and next integration gate:** this snapshot corrects the previously stale PR-chain state. The resulting documentation commit must pass exact-head CI before PR #44 can be integrated into PR #43. Keep PR #43 Open/Draft after that child integration. No merge to `main`.

## Stage 0 — Product baseline and repository foundation
**Deliverables**
- Product requirements, technical architecture, quality/test strategy.
- Repository conventions and decision records.
- Approved logo and visual asset inventory.

**Exit criteria**
- Scope and out-of-scope items are documented.
- No universal external-audio processing claim is made.
- Android-first release boundaries are agreed.

## Stage 1 — Android project skeleton
**Deliverables**
- Kotlin/Gradle Android application.
- Jetpack Compose theme, Home, Player, and Device Center navigation.
- Android output inventory and CI debug build.

**Status:** implementation exists; earlier foundation CI passed. Physical installation checks remain.

## Stage 2 — Internal Player
**Deliverables**
- Media3 playback foundation and MediaSession background service.
- Local audio/video selection and compatible direct media URLs.
- Playback controls, audio focus handling, and lifecycle handling.

**Status:** implementation exists. Physical-device playback, format coverage, and lifecycle acceptance checks remain.

## Stage 3 — Core DSP
**Deliverables**
- 10-band peaking EQ.
- Bass low-shelf, Vocal presence, and Treble high-shelf processors.
- PCM bypass, output soft clipping, presets, and deterministic signal tests.

**Status:** PCM16 graphic EQ, tone stages, gain staging, and five-band parametric EQ are implemented in the active feature branch with automated DSP tests. Physical-device latency, acoustic quality, and sustained playback tests remain.

**Limitations:** the current processor accepts PCM16 and is wired to the Internal Player. It does not claim system-wide processing or guaranteed effect on passthrough/unsupported formats.

## Stage 4 — Presets and device intelligence
**Deliverables**
- Output device detection.
- Device-family recommendations and generic neutral fallback.
- AI Pickup v1 local profile recommender.
- Profile persistence, custom profiles, and route-change handling.

**Status:** Android output inventory, conservative on-device recommendations, local per-output profile persistence, and AudioTrack route observation are implemented in the active feature branch. When one available output uniquely matches the reported AudioTrack route, AI Pickup selects that output as its recommendation target; it does not automatically apply a profile. Personal Presets also support local save/apply/rename/duplicate/favorite/categorize/delete (up to 50 entries). Real Android SharedPreferences persistence and physical route/profile behavior still need device smoke testing.

**Exit criteria**
- Presets persist and restore correctly.
- Unknown devices are handled safely.
- Recommendations identify the metadata used and disclose uncertainty.
- No unsupported acoustic calibration claims.
- Physical tests include phone speaker, wired headphones, Bluetooth earbuds/TWS (including AirPods Pro), Bluetooth speakers, and USB DAC.

## Cross-cutting UX track — Futuristic glass interface (Issue #7)

**Visual system implementation — 15 December 2026:** the app now uses a dark HUD-inspired backdrop with restrained moving cyan/blue ambient light, fine grid lines, translucent glass panels with illuminated edges, and animated spectrum accents. The motion is decorative and intentionally separate from DSP state; live DSP status text continues to use processor telemetry only. The design avoids platform-specific backdrop-blur APIs so the glass treatment remains compatible with the Android minSdk.

**Navigation update:** the Sound Studio workspaces are separated into Player, Sound, Free, Premium, and Tools. Free recipes and personal saved presets live in the Free workspace. The Premium catalogue has its own independent workspace and remains preview-only until Play Billing and entitlement are implemented. No preset processor eligibility or DSP behavior is changed by this UI reorganization.

**Validation target:** API 35 Compose navigation tests cover all five workspaces and selection semantics. CI must verify build, lint, JVM tests, emulator startup, and navigation before a replacement APK is distributed. Physical contrast, motion comfort, compact-screen, and performance checks remain outstanding.

**Device Center / System Audio FX visual alignment — 15 December 2026:** commit `b14002c` migrated Device Center's header and output endpoint panels to `SonicGlassPanel`; commit `b2abaaac` aligned the read-only System Audio FX inventory card with the same glass panel. The second change preserves inventory states, descriptor labels, refresh behavior, and the explicit no-cross-app-DSP disclaimer. CI #147 verified the updated build and Compose instrumentation suite. Visual accessibility, dynamic type, compact-screen layout, motion comfort, and physical-device performance checks remain outstanding.


**Reference equalizer review — 15 December 2026:** reviewed Eigentone, RootlessJamesDSP and RootlessViPER4Android (RV4A). Their implementations separate Android built-in `DynamicsProcessing` attachment (Global session `0` / announced Per-App sessions) from playback capture/re-injection. RV4A documents Global mode as experimental, device-dependent, restricted to a subset of its full DSP controls and adding approximately 40 ms; RootlessJamesDSP documents that capture-blocked apps such as Spotify remain unavailable to its normal capture mode. Outer Sonic will not use app patches, Shizuku, privileged session polling or copied GPL code. See [Reference Equalizer Engineering Review](reference-equalizer-review.md) and ADR 0002.

**Hybrid sound identity — 15 December 2026:** approved direction is an original Dr. Dre × Dolby-inspired hybrid. Free receives a useful restrained Hybrid Lite. The Premium flagship is OS Signature Hybrid / OS ULTRA with advanced PEQ/dynamics and the spatial layer only after Stage 6 renderer validation. Candidate vectors are design-only and are not yet in the Kotlin catalogue. They must pass combined-response/headroom, peak, mono/phase, latency, CPU and level-matched physical listening gates before release. See [Preset Studio Catalogue](preset-library.md) and [Professional Audio Product Blueprint](audio-product-blueprint.md).

**Preset Studio expansion — 17 December 2026:** the active `feature/preset-karaoke` branch adds a Karaoke Free/Premium pair for Internal Player backing-track playback only. The profiles do not claim microphone processing, vocal removal, live effects, or monitoring. Premium uses five additional PEQ contours and remains locked outside the explicit Debug QA path.
**User listening feedback — 17 December 2026:** the user tested the 0.3.3 QA APK and reports the sound is enjoyable. Treat this as qualitative user feedback only; the exact source, preset, output route, device model, listening level and level matching were not recorded. Do not infer all-route compatibility or objective acoustic quality from this report.

**DSP response lab — 17 December 2026:** a new diagnostic workstream adds deterministic small-signal frequency-response analysis for the Internal Player cascade, including auto-headroom and effective preamp. The report explicitly excludes the input-dependent sample-peak limiter and soft clipper, and is not an acoustic measurement. Automated validation is pending in PR #12.

**Karaoke CI verification — 17 December 2026:** CI #49887036676 on commit `a5bbd12` completed successfully. Extracted XML reports confirm **95 Audio Engine JVM tests + 77 App JVM tests + 25 API 35 emulator instrumentation tests = 197 passed**, with zero failures, errors or skipped tests. Debug APK artifact [17042540829](https://github.com/0utershouse-id/outer-sonic-android/actions/runs/49887036676/artifacts/17042540829), Audio Engine benchmark APK artifact [17042121548](https://github.com/0utershouse-id/outer-sonic-android/actions/runs/49887036676/artifacts/17042121548), and reports artifact [17042061684](https://github.com/0utershouse-id/outer-sonic-android/actions/runs/49887036676/artifacts/17042061684) were uploaded. These are build/unit/emulator results; benchmark APK assembly is not a benchmark execution, and the emulator performance smoke test is diagnostic only. No physical acoustic validation, Spotify/YouTube effect validation, or AirPods Pro listening validation is established.

**QA package version update — 17 December 2026:** the follow-up candidate increments Android versionCode to 7 and sets versionName `0.3.3-karaoke-qa`, so the next APK can be distinguished from the earlier 0.3.2 build. Its CI validation is tracked separately from CI #49887036676.

## Stage 5 — Adaptive Integration

**External Audio service prototype and CI verification — 16 December 2026:** commits 6645b8a through 96b172e added a dedicated user-started ExternalAudioEffectService, Home status/control card, ongoing notification with Bypass/Resume and Turn Off actions, and optional NotificationListenerService / MediaSessionManager source-app detection. An opt-in experimental adapter now attempts the public Android Equalizer on global output-mix session 0, maps Free preset curves to native bands, restores original native EQ values on bypass/release, and reports unsupported/control-loss states. Android deprecates session-0 insert effects; OEM/firmware and route behavior vary. Third-party Spotify/YouTube processing is not claimed until physical A/B tests establish a repeatable audible difference. CI #152–#156 exposed and resolved lint, compile, and Compose visibility-test issues. CI #157 on commit 96b172e completed successfully: 89 Audio Engine JVM tests + 60 app JVM tests + 24 API 35 emulator instrumentation tests = 173 passed, zero failures/errors/skips; lint, build, debug APK and benchmark APK assembly, and artifact uploads also succeeded. A follow-up hardening commit now filters Outer Sonic's own MediaSession from external-source reporting, clears source state and registrations when the NotificationListenerService is destroyed, and requires both app notifications and the dedicated External Audio notification channel to be enabled before service start. Validation of this follow-up is pending its own CI run. These results do not verify Spotify/YouTube signal processing, physical output routes, acoustic quality, or Play approval of the specialUse FGS type.


**Physical smoke-test report — 15 December 2026:** On the CI #141 debug build (commit `9773d834fdf30d94e0f74f96cd50686ee6fac256`), the user reports that the Free preset/internal-player features they tried worked, but Spotify and YouTube streaming showed no audible change. This is consistent with the current architecture: the Media3 PCM processor is installed in Outer Sonic's own Internal Player sink, while no production cross-app effect receiver/adapter is active. This is a one-device observation; handset model, Android build, and output route were not recorded, so it must not be generalized to every OEM or route. Detailed evidence and boundaries: [external audio user smoke test](measurements/external-audio-user-smoke-test.md).


**Progress update — 15 December 2026:** Device Center now exposes a user-triggered, read-only Android audio-effect inventory. The UI distinguishes an advertised insert-Equalizer descriptor from an empty or unavailable inventory, lists up to six reported effect names/types/connection modes/implementors, and explicitly states that descriptor discovery is not session access or proof of third-party signal processing. Six dedicated Compose UI scenarios passed in CI #133 on an API 35 emulator. This is a discovery/status slice only; no effect is instantiated, attached, enabled, or modified, and cross-app DSP remains unimplemented.

**CI verification — 15 December 2026:** CI #136 validated the Compose matcher repair. The XML reports contain 124 JVM unit tests and 15 API 35 emulator instrumentation tests, with zero failures, errors, or skips. This is emulator evidence only; physical audio routing and listening remain outstanding.

**Effect descriptor taxonomy update — 15 December 2026:** the read-only inventory mapper classifies Android's public effect UUID types: AEC, AGC, Bass Boost, Environmental Reverb, Equalizer, Noise Suppressor, Preset Reverb, Virtualizer, Dynamics Processing, Loudness Enhancer, and Haptic Generator. The mapper gates Dynamics Processing to API 28+ and Haptic Generator to API 31+; unknown UUIDs remain `Other Effect`. The API-gate and mapping checks are included in the successful CI #145, #146, and #147 API 35 emulator runs. This adds metadata fidelity only: it does not create/attach effects or establish an external-app signal path.

**Capability evidence model — 15 December 2026:** a pure Kotlin snapshot now separates descriptor availability, session-event origin/action, sender-identity confidence, effect control, effect enabled state, and signal-path verification. It rejects contradictory direct-versus-framework sender labels and requires a report/measurement reference before a signal path can be marked verified or failed. This is a data-model foundation only; it is not yet connected to a live receiver, effect instance, Device Center status UI, or third-party signal processing. Its JVM tests passed in CI #145, #146, and #147.

**Vendor documentation re-check — 15 December 2026:** The official Xiaomi HyperOS MiPlay guide (updated 29 June 2026) confirms an app-owned `MediaSession` route-picker/casting path to Xiaomi endpoints, not a third-party audio DSP path. The guide's public Maven example still uses a placeholder repository URL, so no SDK dependency is added until Xiaomi supplies the real artifact source and integration contract. Xiaomi KTV requires app eligibility plus microphone/recording and playback threads; vivo's public in-ear SDK summary is likewise a Karaoke/live microphone-monitoring workflow and explicitly lists wired-headset use. These are kept separate from the general Spotify/YouTube equalizer target. See the expanded [OEM Audio API Research Matrix](oem-audio-api-research.md).


**Public active-playback API review — 15 December 2026:** the public `AudioManager.getActivePlaybackConfigurations()` / `AudioPlaybackConfiguration` surface can expose playback-configuration metadata, but the public SDK does not expose the source session ID needed to attach a session effect. AOSP source marks `AudioPlaybackConfiguration.getSessionId()` and `getClientUid()` as `@SystemApi` / hidden. This is not a consumer-app integration route; do not use reflection or hidden APIs. References: [public AudioPlaybackConfiguration API](https://developer.android.com/reference/android/media/AudioPlaybackConfiguration) and [AOSP AudioPlaybackConfiguration source](https://android.googlesource.com/platform/frameworks/base/+/master/media/java/android/media/AudioPlaybackConfiguration.java).

**Android 17 CDD clarification — 15 December 2026:** Android 17 CDD §5.5.2 requires device implementations declaring `android.hardware.audio.output` to support Equalizer, Loudness Enhancer, and Dynamics Processing implementations. These are device-conformance requirements for the platform's audio-effect API; they do not grant an ordinary APK access to another app's private session or establish a universal post-mix insert. Reference: [Android 17 CDD §5.5.2](https://source.android.com/docs/compatibility/17/android-17-cdd).

**Samsung Sound Assistant listing review — 15 December 2026:** the official Galaxy Store listing for Sound Assistant version 9.5.00.7 (listed 17 November 2026) describes customer-facing functions including individual application volume, a floating EQ, application output switching, and saved sound settings. The public listing does not document a third-party developer SDK or integration contract. It is evidence of Samsung's own device utility, not evidence that a normal third-party APK can invoke the same signal path. Reference: [Samsung Galaxy Store — Sound Assistant](https://galaxystore.samsung.com/detail/com.samsung.android.soundassistant?langCd=en).

**System Audio FX scope:** tracked in [Issue #8](https://github.com/0utershouse-id/outer-sonic-android/issues/8) and governed by [ADR 0002](adr/0002-external-audio-effects.md). Read-only platform effect inventory and a pure Kotlin direct/OEM sender-validation prototype are complete. Source inspection of the exact Android 17 QPR2 branch found that stock AOSP `MusicFxHelper` calls `queryBroadcastReceivers(..., MATCH_SYSTEM_ONLY)` and then chooses the first result. Because this query is limited to apps marked `FLAG_SYSTEM`, a normal user-installed/Google Play Outer Sonic APK is not eligible for stock Android 17 QPR2 framework forwarding. Its keep-alive binding is also hard-coded to MusicFX. This closes the stock AOSP framework route for the normal consumer APK on that release; it does not prove that every OEM lacks a separate public integration. No stock AOSP framework-forwarded receiver route is implemented for the normal consumer APK. The active feature branch separately registers a service-owned dynamic receiver for validated direct player-session events; that is an experimental app-session route and is device-dependent.
**Device-addressed effect API research:** AOSP also documents `AudioEffect(UUID, AudioDeviceAttributes)` and `isEffectSupportedForDevice()` for attaching an effect to a selected input/output device. The source marks these methods `@SystemApi` / hidden and requires `MODIFY_DEFAULT_AUDIO_EFFECTS`, a signature|privileged permission. This is not a public SDK route for the normal consumer APK. It is relevant only to an explicitly supported OEM/system-preinstalled build with the required platform permission and vendor cooperation. No reflection, hidden-API calls, permission workaround, or production effect instance will be added. Public third-party OEM adapters remain an open research gate; current status is unknown per OEM, not assumed supported or universally unavailable. Official vendor documentation now identifies Xiaomi KTV/ear-return and vivo in-ear monitoring SDKs, but these are microphone-based Karaoke/live workflows with device/app eligibility limits, not general third-party playback processors. Xiaomi MiPlay is a separate app-owned MediaSession casting/route-picker option for the Internal Player, not DSP. Outer Sonic already uses Media3 `MediaSessionService`; Media3 internally creates a platform `android.media.session.MediaSession` for backwards compatibility, so this is a plausible API-level prerequisite, but real MiPlay route-picker/device compatibility remains untested. Full evidence and limitations are in [OEM Audio API Research Matrix](oem-audio-api-research.md). See also [AOSP audio effects](https://source.android.com/docs/core/audio/audio-effects) and the [AOSP API annotations](https://android.googlesource.com/platform/prebuilts/fullsdk/sources/android-30/+/refs/heads/main/android/media/audiofx/AudioEffect.java).

**Debug discovery and permission harness:** the debug source set contains an exported manifest probe that is disabled by default and declares the candidate `MODIFY_DEFAULT_AUDIO_EFFECTS` receiver permission. Only the debug manifest declares narrow OPEN/CLOSE intent visibility queries. CI #94's API 35 QPR2 app-visible query listed the enabled probe second after MusicFX; this is not the privileged server-side receiver query. CI #105 and CI #106 passed the isolated-sender direct-permission test: only the Outer Sonic-owned probe is enabled/restored, and a package-targeted synthetic OPEN from isolated UID `99000` raises `SecurityException` with no probe event. This proves the direct sender gate on the test image, not framework forwarding. The exact Android 17 QPR2 AOSP source uses `MATCH_SYSTEM_ONLY`, so the stock system forwarder excludes a normal user-installed Outer Sonic APK regardless of this app-visible query. CI #104's unsafe attempt to disable/restore MusicFX was removed; the harness must never mutate another installed/system package.

**Historical CI verification — 15 December 2026, CI #144:** commit `fb649b7` passed all configured jobs. Its archived XML reports confirm **143 JVM unit tests and 22 API 35 emulator instrumentation tests**, with zero failures, errors, or skips. The emulator suite included the five-workspace navigation journey, read-only effect-inventory UI/API checks, direct dynamic-receiver sender-identity and permission-boundary probes, personal-preset persistence, app startup/logo checks, and a threshold-free PCM processing smoke test. The debug APK, benchmark test APK, and test reports were uploaded. The separate AndroidX Microbenchmark APK was built but **not executed**. CI does not validate Spotify/YouTube signal processing, physical audio routes, acoustic quality, or release performance.




**CI verification — 15 December 2026, CI #147:** commit `b2abaaac87bdcc13d51973ff51ddcaa9fb8f6cb4` completed successfully. The archived XML reports confirm **54 app JVM tests + 89 audio-engine JVM tests + 22 API 35 emulator instrumentation tests = 165 tests**, with **zero failures, errors, or skipped tests**. The emulator suite includes System Audio FX inventory UI states and descriptor metadata, effect taxonomy/API-gate checks, dynamic-receiver sender identity and permission-boundary probes, personal-preset persistence, five-workspace navigation, app startup/logo checks, and the PCM processing smoke test. Artifacts uploaded: debug APK [16898158192](https://github.com/0utershouse-id/outer-sonic-android/actions/runs/49576516739/artifacts/16898158192), benchmark APK [16897478699](https://github.com/0utershouse-id/outer-sonic-android/actions/runs/49576516739/artifacts/16897478699), and test reports [16897144089](https://github.com/0utershouse-id/outer-sonic-android/actions/runs/49576516739/artifacts/16897144089). CI #146 reported the same 165-test split and zero failures/errors/skips. The AndroidX Microbenchmark APK was built but not executed. CI #147's separate emulator smoke log measured 7.5 seconds of PCM processing: flat scenario median wall time 293.1 ms / thread CPU 69.1 ms; full scenario median wall time 518.7 ms / thread CPU 134.4 ms. These are emulator-only diagnostic measurements, not physical-device benchmarks, sustained-load results, or acoustic-quality evidence. CI does not validate third-party Spotify/YouTube signal processing or physical output routes.

**Next gated work**
1. Do not repeat stock Android 17 QPR2 forwarding tests expecting a normal installed APK to be selected: `MATCH_SYSTEM_ONLY` excludes it before receiver ordering. Do not try to bypass this with priority, shell component changes, root, or permissions.
2. Continue vendor research using the [OEM Audio API Research Matrix](oem-audio-api-research.md). Xiaomi KTV and vivo in-ear monitoring are candidates only for a separately scoped, user-consented Karaoke/live-monitoring feature; MiPlay is only an app-owned Internal Player route. None satisfies the general system-wide equalizer requirement. Obtain full SDK contracts and OEM approval before implementing any of these optional integrations.
3. Treat an OEM-preinstalled/`FLAG_SYSTEM` Outer Sonic edition as a separate product/distribution track only if an OEM partner explicitly supports it; do not conflate it with the consumer APK.
4. For any viable adapter, design explicit user opt-in, separate user-visible service lifetime, effect-control ownership, route-change release, native band mapping, and measured signal-path verification.
5. Maintain a compatibility matrix by OEM/firmware, source app, and route; unsupported combinations must leave normal playback unchanged.

**Deliverables**
- External audio capability detection.
- Authenticated direct/OEM source-app event handling plus a separately modeled AOSP framework-forwarded event path.
- Supported Android audio-effect adapters and compliant service lifecycle.
- Compatibility Center and truthful status reporting.
- Device/app/OS compatibility test matrix.

**Exit criteria**
- Processing status is verifiable.
- Unavailable and unknown states are handled.
- Unauthenticated direct events are rejected; framework-forwarded events disclose their weaker original-source identity boundary.
- Receiver registration cannot silently hijack another EQ panel.
- No broad installed-app inventory permission, hidden capture, permission bypass, or universal compatibility claim.

## Stage 6 — OS ULTRA / OS Virtual Surround

**Current implementation:** OS ULTRA v1 is implemented in the Internal Player for supported stereo PCM16 streams. It uses bounded mid/side widening and a quiet 5 ms delayed-side reflection, with smoothed intensity and side-only headroom control. Deterministic DSP tests cover digital format boundaries, bypass, mono behavior, selected side response, and sample-peak safeguards. These are digital regression tests, not acoustic measurements.

**Performance validation:** PR #29 adds AndroidX benchmark scenarios for bypass, 40%, 100%, and the combined ten-band EQ + OS ULTRA 40% chain. The harness APK compiles and assembles in CI #365, but no physical-device benchmark has been executed and no CPU/performance threshold is claimed. CI #563 additionally ran an emulator instrumentation smoke diagnostic for the ten-band PCM16 EQ processor only (flat: 63.553 ms median wall / 51.714 ms thread CPU; full EQ/PEQ: 135.637 ms / 106.995 ms while processing 7.5 s of generated audio). The test is not an AndroidX Microbenchmark, has no timing threshold, and does not measure the OS ULTRA spatial chain or physical-device performance.

**Remaining deliverables**
- Physical-device profiling of DSP cost, latency, underruns, and thermal behavior.
- Level-matched listening and acoustic checks on supported headphone/speaker routes.
- Mono fold-down, stereo correlation/phase, peak and true-peak review on representative programme material.
- Research and licensing review for HRTF/BRIR datasets before any individualized headphone binaural prototype.
- Headphone profile support only after measured data provenance and route validation.

**Explicit boundary:** v1 is not HRTF, personalized binaural rendering, head tracking, Dolby Atmos, or multichannel/object audio. The External Audio native-EQ bridge transfers tonal response only, not the v1 spatial stage.

**Exit criteria**
- Physical-device benchmark results are recorded and reproducible.
- Level-matched A/B listening and speech/detail integrity review pass on each claimed route.
- Mono compatibility, phase/correlation, peak/true-peak, latency, CPU, and thermal behavior meet documented gates.
- Every supported route is named explicitly; unsupported paths bypass safely.
- Any later HRTF/binaural feature uses properly licensed and attributable data and passes independent latency, phase, and listening validation.

## Stage 7 — Offline/online resilience, account, and monetization

**Product contract**
- Core local playback, DSP, built-in presets, AI Pickup v1, saved Personal Presets, and local device profiles work without sign-in or internet.
- Offline playback is guaranteed only for media stored on the device and accessible locally. A cloud document provider may still fetch content over a network.
- Online playback uses compatible direct HTTPS media URLs in Media3, including supported HLS/DASH streams. Remote streams are not downloaded or cached for offline replay.
- Internal Player connectivity status is derived from the Android default-network callback; ONLINE requires both internet capability and Android validation. Limited, checking, offline, and unavailable states are not conflated, and local playback is never gated by this indicator.
- External Audio remains experimental and device-dependent; online/offline support does not imply universal third-party app processing.
- Free-tier ads are limited to one small banner slot on Home or the Free Preset library, never both simultaneously. Requests are allowed only with validated internet, current consent approval, configured AdMob IDs, and no active audio playback.
- No full-screen, interstitial, app-open, rewarded, autoplay-video, audio, notification, Player/EQ, Device Center, Account, or OS ULTRA ads.
- Verified Premium, primary Owner, and Owner Team accounts must not request ads. Premium benefits are ad-free use plus access to implemented OS ULTRA and available Premium recipes.
- No local switch or client-only preference may grant paid Premium entitlement.

**Current verified implementation (27 December 2026)**
- The Internal Player already accepts local file/document URIs and compatible direct HTTPS media URLs. The PCM16 integration test uses a generated local file-URI WAV fixture; this verifies a local digital playback route, not an Airplane Mode physical test.
- Built-in presets, DSP settings, Personal Presets, and per-output profiles are stored locally.
- HLS/DASH Media3 modules are present. Direct streaming needs a network; there is no remote-stream download/cache feature.
- FreeTierAdPolicy is a tested eligibility gate only. AdMob/UMP SDK integration and live ad serving are not configured; no ads are currently served.
- The app still supplies PremiumMembershipStatus.FREE. Sign-in, Play Billing, backend purchase verification, subscription restore, and cloud entitlements are not implemented. No real Premium purchase can currently be made or verified.
- In Debug, OS ULTRA access is intentionally opened for engineering QA; Release continues to enforce verified account access.
- The Internal Player now reports Android-validated default-network status only while its screen is composed; this is informational and never gates local media or DSP.
- Retry playback is shown only for Media3 network-connection failure/timeout errors and requires an explicit user action; no automatic retry loop is used.
- The integrated Stage 7 branch passed exact-head CI #563 at `1a872f60ec1296097ae25027bb3b86979d759c3e`: 166 Audio Engine JVM + 135 App JVM + 60 API 35 emulator tests = **361 passed, 0 failed, 0 errors, 0 skipped**. All 18 workflow steps succeeded; `TruePeakLimiterAudioProcessorTest` had 33 passing methods. The emulator-only EQ DSP-cost smoke diagnostic is summarized in the current verified snapshot above; it is not physical or controlled benchmark evidence.

**Deliverables**
- Offline-first local playback regression tests and a documented online stream boundary.
- Connectivity-aware Internal Player status, graceful network-stream errors, and an explicit user-triggered retry action for network failures without blocking local features.
- Free-tier banner eligibility policy and consent-aware ad integration using the current supported Google Mobile Ads SDK path.
- Account sign-in, account/data deletion and privacy flows.
- Google Play monthly/yearly subscription offers with localized pricing read from Play, verified subscription state, restore, renewal/cancellation handling, and offline-cached signed entitlement.
- Ad-free Premium gate plus OS ULTRA entitlement, with server-side purchase verification and abuse protection.

**Exit criteria**
- Physical Airplane Mode testing confirms app launch, local file playback, presets, EQ, OS ULTRA (for an entitled account), and saved settings remain usable offline.
- Network loss during a remote stream produces a recoverable player error and does not disable local playback or local DSP.
- A cloud-provider URI is not advertised as offline-ready unless it is actually stored locally.
- Unit tests prove ads are blocked offline, without consent, without configured IDs, during audio playback, on restricted surfaces, and for Premium/Owner/Owner Team.
- No ad interrupts, overlays, replaces, or plays over listening.
- UMP consent is refreshed on app launch and canRequestAds() gates each request; privacy options are available when required.
- Subscription product details and localized prices come from Google Play. Only server-verified active purchases grant Premium; pending, invalid, refunded, or expired purchases do not.
- Offline Premium state uses a signed, time-bounded cached entitlement and is revalidated when network returns; it is not a locally editable boolean.
- Account/data deletion and privacy flows are implemented before account services are released.

## Stage 8 — Professional sound-system capabilities
**Deliverables**
- Advanced parametric EQ, measurement, and spectrum tools.
- Supported crossover/limiter/delay features.
- External DSP bridge for documented hardware protocols.
- Professional profiles for car, PA, event, concert, and club systems.

**Exit criteria**
- Each supported external hardware path is individually tested.
- Safety limits and hardware requirements are documented.
- No generic phone-only claim of universal PA calibration.

## Stage 9 — Release validation and handoff
**Deliverables**
- Emulator and cloud device test reports.
- DSP regression report and physical-device verification notes.
- Signed APK and AAB.
- Privacy policy, terms, release notes, and installation guide.

**Exit criteria**
- All release gates in the quality strategy pass.
- Known limitations are disclosed.
- Installation and first-run flows are verified.


**Global Output EQ compatibility experiment — 16 December 2026:** reference research records why Poweramp Equalizer combines cooperative per-player sessions with limited Global Output, and why its Advanced Player Tracking setup uses ADB; Wavelet documents Legacy mode as manufacturer-dependent. Outer Sonic adds a separate opt-in public `Equalizer(0, 0)` session-0 experiment without root/ADB/Shizuku. It maps ten-point curves to native band centers/ranges, applies a relative curve offset for positive peaks, saves/restores original native EQ settings, and stops rather than fighting when effect control is lost. Emulator/JVM checks validate mapping and API lifecycle only. Session-0 control/readback is not proof of third-party signal processing. Spotify/YouTube support remains pending physical A/B on this handset and each output route. See [Cross-app Equalizer Architecture Review](cross-app-equalizer-architecture.md).

**External media status clarity — 17 December 2026:** PR #13 on `feature/media-session-status` reuses a single status reducer for the foreground notification and External Audio screen. It differentiates Notification Access required, listener disconnected, no exposed media session, external app/package state, internal-player-only playback, and unavailable source label. This is status detection only, not cross-app DSP. CI and new APK validation are pending; physical Spotify/YouTube source detection and signal-path A/B validation remain open.


**Poweramp-inspired Outer Sonic interface refinement — 17 December 2026:** PR #14 on `feature/poweramp-inspired-ui` reorganizes the Home screen around the existing External Audio control and direct shortcuts to Internal Player, the existing Graphic/Parametric Equalizer workspace, Free and Premium preset workspaces, AI Pickup, OS ULTRA, and Device Center. Explanatory text moves below the controls. The Sound workspace uses a compact horizontal five-section selector and a vertical-fader presentation for the same ten existing graphic-EQ bands and unchanged gain ranges. The foreground notification shows only `Aktif` or `Bypassed`, with Bypass/Resume and Turn Off actions; it no longer identifies media sources. This is a presentation/control-surface refresh only: no Poweramp-only library, reverb, tempo, independent balance, app-volume or other non-existent Outer Sonic features are added. DSP algorithms and preset data are unchanged. Build/unit/emulator validation is pending.


**Remix preset pair — 17 December 2026:** child branch `feature/preset-remix` / PR #15 adds the Remix category with **Remix Pulse · Free** and **Remix Pulse Pro · Premium** for DJ, dugem and Lampung-style remix playback. The Free profile uses the existing 10-band graphic EQ; the Premium candidate adds five mild PEQ filters through the existing processor. Both retain Auto Headroom and the sample-peak limiter. Curves remain candidate/not measured until automated response/headroom checks and level-matched physical listening are recorded. Premium remains a locked preview outside the debug-only QA route; no new DSP effect or Billing behavior is added.


**Multi-session Home status verification — 18 December 2026:** PR #21 extends the optional NotificationListenerService / MediaSessionManager status card to preserve all exposed external sessions in platform order, display up to three source labels/states, summarize additional sessions, and clear the list when access is revoked or the listener disconnects. Outer Sonic's Internal Player remains separate. CI #289 on commit `5b4af1ac9f1470aa75b4c88383678ee955e6aea4` passed **110 Audio Engine JVM + 92 App JVM + 36 API 35 emulator instrumentation = 238 tests**, zero failures/errors/skips. Debug and unsigned Release APKs were assembled; benchmark APK assembly succeeded but the benchmark was not executed. This validates session-state/UI behavior only, not physical detection, third-party DSP, or acoustic output. Physical app/source and signal-path A/B tests remain outstanding.


**Device Center compatibility summary — 18 December 2026:** child PR #22 adds an External Audio Compatibility card to Device Center. It shows media-session detection state/count independently from the experimental Global Output EQ controller state and states explicitly that neither an exposed media session, acquired native effect control, nor an available output endpoint proves third-party audio processing or the active route. This is status reporting only; no new DSP path or Android permission is added. CI #293 on commit `aebad1c853df66f0dc84e2680ca3c9f83ea771d6` passed: 110 Audio Engine JVM + 92 App JVM + 40 API 35 emulator instrumentation tests = 242 passed, zero failures/errors/skips. The four External Audio Compatibility card scenarios passed. Debug and unsigned Release APKs and the benchmark APK were assembled; the benchmark was not executed. This validates status presentation and automated UI behavior only. Physical signal-path validation remains outstanding.


**PR #22 compatibility status verification — 18 December 2026:** CI #293 completed successfully on `aebad1c853df66f0dc84e2680ca3c9f83ea771d6`. XML reports confirm **110 Audio Engine JVM + 92 App JVM + 40 API 35 emulator instrumentation = 242 passed**, with zero failures/errors/skips. The four new `ExternalAudioCompatibilityStatusCardTest` scenarios all passed. Debug APK, unsigned Release APK, and Audio Engine benchmark APK were assembled; benchmark execution remains outstanding. No physical cross-app signal-path or acoustic validation is established.

# Outer Sonic — Development Roadmap

This roadmap is stage-gated. A stage is not considered complete because screens or placeholder classes exist; its exit criteria must pass.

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

## Cross-cutting UX track — Sound Studio workspaces (Issue #7)

**Status:** The Internal Player screen now has four focused in-screen workspaces: Player, Sound, Presets, and Tools. Each workspace groups the controls that belong together, and the 48 dp navigation buttons keep the sections directly reachable. Playback, Media3 observation, and parent-level DSP state remain alive while switching workspaces.

**Validation added:** a Compose instrumented journey test selects Player, Sound, Presets, and Tools and verifies selected-tab semantics on an API 35 Android emulator in CI. Switching workspaces also resets the scroll position to the top.

**Still required:** manual TalkBack and dynamic-type checks, landscape/compact-screen validation, broader performance/accessibility checks, and physical-device playback/listening. This UI milestone is not a release gate pass.

## Stage 5 — Adaptive Integration

**Physical smoke-test report — 15 December 2026:** On the CI #141 debug build (commit `9773d834fdf30d94e0f74f96cd50686ee6fac256`), the user reports that the Free preset/internal-player features they tried worked, but Spotify and YouTube streaming showed no audible change. This is consistent with the current architecture: the Media3 PCM processor is installed in Outer Sonic's own Internal Player sink, while no production cross-app effect receiver/adapter is active. This is a one-device observation; handset model, Android build, and output route were not recorded, so it must not be generalized to every OEM or route. Detailed evidence and boundaries: [external audio user smoke test](measurements/external-audio-user-smoke-test.md).


**Progress update — 15 December 2026:** Device Center now exposes a user-triggered, read-only Android audio-effect inventory. The UI distinguishes an advertised insert-Equalizer descriptor from an empty or unavailable inventory, lists up to six reported effect names/types/connection modes/implementors, and explicitly states that descriptor discovery is not session access or proof of third-party signal processing. Six dedicated Compose UI scenarios passed in CI #133 on an API 35 emulator. This is a discovery/status slice only; no effect is instantiated, attached, enabled, or modified, and cross-app DSP remains unimplemented.

**CI verification — 15 December 2026:** CI #136 validated the Compose matcher repair. The XML reports contain 124 JVM unit tests and 15 API 35 emulator instrumentation tests, with zero failures, errors, or skips. This is emulator evidence only; physical audio routing and listening remain outstanding.

**Effect descriptor taxonomy update — 15 December 2026:** the read-only inventory mapper now classifies Android's public effect UUID types: AEC, AGC, Bass Boost, Environmental Reverb, Equalizer, Noise Suppressor, Preset Reverb, Virtualizer, Dynamics Processing, Loudness Enhancer, and Haptic Generator. The mapper gates Dynamics Processing to API 28+ and Haptic Generator to API 31+; unknown UUIDs remain `Other Effect`. This adds metadata fidelity only: it does not create/attach effects or establish an external-app signal path. The mapping and API-gate instrumentation tests are awaiting CI verification.

**Capability evidence model — 15 December 2026:** a pure Kotlin snapshot now separates descriptor availability, session-event origin/action, sender-identity confidence, effect control, effect enabled state, and signal-path verification. It rejects contradictory direct-versus-framework sender labels and requires a report/measurement reference before a signal path can be marked verified or failed. This is a data-model foundation only; it is not yet connected to a live receiver, effect instance, Device Center status UI, or third-party signal processing. Its tests are awaiting CI.

**Vendor documentation re-check — 15 December 2026:** The official Xiaomi HyperOS MiPlay guide (updated 29 June 2026) confirms an app-owned `MediaSession` route-picker/casting path to Xiaomi endpoints, not a third-party audio DSP path. The guide's public Maven example still uses a placeholder repository URL, so no SDK dependency is added until Xiaomi supplies the real artifact source and integration contract. Xiaomi KTV requires app eligibility plus microphone/recording and playback threads; vivo's public in-ear SDK summary is likewise a Karaoke/live microphone-monitoring workflow and explicitly lists wired-headset use. These are kept separate from the general Spotify/YouTube equalizer target. See the expanded [OEM Audio API Research Matrix](oem-audio-api-research.md).

**System Audio FX scope:** tracked in [Issue #8](https://github.com/0utershouse-id/outer-sonic-android/issues/8) and governed by [ADR 0002](adr/0002-external-audio-effects.md). Read-only platform effect inventory and a pure Kotlin direct/OEM sender-validation prototype are complete. Source inspection of the exact Android 17 QPR2 branch found that stock AOSP `MusicFxHelper` calls `queryBroadcastReceivers(..., MATCH_SYSTEM_ONLY)` and then chooses the first result. Because this query is limited to apps marked `FLAG_SYSTEM`, a normal user-installed/Google Play Outer Sonic APK is not eligible for stock Android 17 QPR2 framework forwarding. Its keep-alive binding is also hard-coded to MusicFX. This closes the stock AOSP framework route for the normal consumer APK on that release; it does not prove that every OEM lacks a separate public integration. No production receiver is registered.
**Device-addressed effect API research:** AOSP also documents `AudioEffect(UUID, AudioDeviceAttributes)` and `isEffectSupportedForDevice()` for attaching an effect to a selected input/output device. The source marks these methods `@SystemApi` / hidden and requires `MODIFY_DEFAULT_AUDIO_EFFECTS`, a signature|privileged permission. This is not a public SDK route for the normal consumer APK. It is relevant only to an explicitly supported OEM/system-preinstalled build with the required platform permission and vendor cooperation. No reflection, hidden-API calls, permission workaround, or production effect instance will be added. Public third-party OEM adapters remain an open research gate; current status is unknown per OEM, not assumed supported or universally unavailable. Official vendor documentation now identifies Xiaomi KTV/ear-return and vivo in-ear monitoring SDKs, but these are microphone-based Karaoke/live workflows with device/app eligibility limits, not general third-party playback processors. Xiaomi MiPlay is a separate app-owned MediaSession casting/route-picker option for the Internal Player, not DSP. Outer Sonic already uses Media3 `MediaSessionService`; Media3 internally creates a platform `android.media.session.MediaSession` for backwards compatibility, so this is a plausible API-level prerequisite, but real MiPlay route-picker/device compatibility remains untested. Full evidence and limitations are in [OEM Audio API Research Matrix](oem-audio-api-research.md). See also [AOSP audio effects](https://source.android.com/docs/core/audio/audio-effects) and the [AOSP API annotations](https://android.googlesource.com/platform/prebuilts/fullsdk/sources/android-30/+/refs/heads/main/android/media/audiofx/AudioEffect.java).

**Debug discovery and permission harness:** the debug source set contains an exported manifest probe that is disabled by default and declares the candidate `MODIFY_DEFAULT_AUDIO_EFFECTS` receiver permission. Only the debug manifest declares narrow OPEN/CLOSE intent visibility queries. CI #94's API 35 QPR2 app-visible query listed the enabled probe second after MusicFX; this is not the privileged server-side receiver query. CI #105 and CI #106 passed the isolated-sender direct-permission test: only the Outer Sonic-owned probe is enabled/restored, and a package-targeted synthetic OPEN from isolated UID `99000` raises `SecurityException` with no probe event. This proves the direct sender gate on the test image, not framework forwarding. The exact Android 17 QPR2 AOSP source uses `MATCH_SYSTEM_ONLY`, so the stock system forwarder excludes a normal user-installed Outer Sonic APK regardless of this app-visible query. CI #104's unsafe attempt to disable/restore MusicFX was removed; the harness must never mutate another installed/system package.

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

## Stage 6 — OS Virtual Surround
**Deliverables**
- Spatial DSP design and HRTF/spatial processing prototype.
- Headphone profile support.
- Quality, artifact, CPU, and latency testing.

**Exit criteria**
- Controlled A/B tests show intended behavior.
- Speech/detail integrity is reviewed.
- Feature works only on validated supported paths.

## Stage 7 — AI advanced, account, cloud, and monetization
**Deliverables**
- Advanced AI assistant and recommendations.
- Optional account, profile sync, and backup.
- Subscription entitlement and purchase restoration.
- Free-tier ad policy without interrupting playback.

**Exit criteria**
- Offline core remains functional.
- Account/data deletion and privacy flows are implemented.
- Entitlement tests pass.
- No ad plays over active listening.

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

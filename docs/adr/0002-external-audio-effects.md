# ADR 0002: External-app audio effect integration

- Status: Accepted for staged discovery; playback integration deferred
- Date: 2026-12-13
- Tracking: GitHub Issue #8

## Context

Outer Sonic should aim to enhance supported audio from other apps (such as music and video players) and preserve that enhancement when Android routes audio to built-in speakers, wired outputs, Bluetooth/TWS, car audio, Bluetooth speakers, or USB DACs.

The existing Media3 Internal Player has its own PCM DSP chain. It cannot by itself process another app's decoded PCM. External-app audio must therefore use a distinct Android/OEM integration path, with its own compatibility and verification contract.

## Verified platform constraints

1. **Effect inventory is not signal-path proof.** Android exposes `AudioEffect.queryEffects()` and effect descriptors containing type, implementation UUID, connection mode, name, and implementor. An advertised Equalizer means only that the framework lists an implementation.
2. **Effects are session-scoped.** The Android API documents creating an insert effect for a specific `AudioTrack`/`MediaPlayer` by supplying that player's audio-session ID. Outer Sonic must not guess or assume it can obtain another app's private session ID. A source app may participate in the audio-effect control-session contract, but third-party participation is not guaranteed.
3. **The session announcement contract is opt-in.** A media player may broadcast `ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION` before playback with the mandatory `EXTRA_PACKAGE_NAME` and `EXTRA_AUDIO_SESSION` values, then broadcast `ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION` when the session ends. This is a useful source-app integration point, not a universal Android audio-session discovery API.
4. **Direct-broadcast sender identity is API-gated and may be withheld.** `BroadcastReceiver.getSentFromUid()` and `getSentFromPackage()` are available from API 34, but may return `Process.INVALID_UID` or `null` when identity is unavailable. Android's `BroadcastOptions.setShareIdentityEnabled()` defaults to `false`; a source app that does not share identity may therefore be rejected even on API 34+. For a direct/OEM broadcast receiver, require the OS-reported sender package and UID, require a nonnegative UID, and require the OS-reported package to equal `EXTRA_PACKAGE_NAME`. Never trust an Intent extra as the source of sender identity. On API 26–33, fail closed for automatic direct cross-app session handling.
5. **Do not resolve arbitrary direct-broadcast sender UIDs through PackageManager.** Android 11/API 30+ applies package-visibility filtering to package queries. AOSP's `PackageManagerService.getPackageUid()` path can return `-1` when `filterAppAccessLPr()` hides a package. Do not add `QUERY_ALL_PACKAGES` or broad manifest `<queries>` merely to re-resolve an OS-authenticated broadcast sender. Use the OS-provided sender package/UID pair directly on the direct/OEM route.
6. **AOSP has a separate framework-forwarded control-panel path.** Current AOSP `AudioService` receives the source OPEN/CLOSE broadcasts and delegates them to `MusicFxHelper`. The helper queries manifest receivers for the action, currently chooses the first match, reads `EXTRA_PACKAGE_NAME`, resolves the package UID using the system PackageManager, tracks session ownership internally, then sets the selected receiver package and forwards the Intent as the system process. The inspected forwarded Intent contains the source package and session ID but does not add the original source UID. A receiver should not assume `getSentFromPackage()`/`getSentFromUid()` on this second hop identifies the original media player; it may identify the system forwarder instead. The API 34 direct-source validator is therefore only a candidate for direct/OEM broadcasts, not a universal AOSP parser.
7. **The framework-forwarding path is not end-to-end source authentication.** The inspected `MusicFxHelper` obtains the source UID by resolving the package name supplied in the Intent; the code inspected does not visibly compare that package against the original broadcast caller's UID before forwarding. System-origin delivery can authenticate the framework hop, but must not be presented as cryptographic proof of the original app's identity. Model the package extra as framework-forwarded source metadata unless a per-platform check proves a stronger binding. Do not claim source authentication solely because the forwarded broadcast sender is the system.
8. **AOSP receiver selection and process lifetime are not generic.** `MusicFxHelper` chooses `ril.get(0)` and has a TODO stating that it should target a user-selected panel. Its keep-alive binding is hard-coded to `com.android.musicfx.KeepAliveService`; its UID-gone cleanup also targets `com.android.musicfx`. This does not guarantee selection or process lifetime for a third-party effect app. An Outer Sonic receiver must not be added as always-enabled: it could compete with an existing platform EQ, and no generic user-selected panel guarantee exists. An explicit component-selection strategy and independent process-lifetime plan are mandatory gates.
9. **The MusicFX app demonstrates a manifest receiver pattern, not a universal OEM contract.** The AOSP Android 14 MusicFX manifest declares an exported receiver for OPEN/CLOSE and an activity for `ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL`, plus a high-priority compatibility redirector. Older MusicFX compatibility code manages enabled/disabled state across multiple control panels and selects a default on package changes. The exact behavior is version-specific; do not assume all OEM images preserve it or that installing Outer Sonic will provide a safe user-choice flow.
10. **A system-only receiver permission is a candidate, not yet validated.** Android 16 QPR2 declares `android.permission.MODIFY_DEFAULT_AUDIO_EFFECTS` as hidden `signature|privileged`, with documentation that it is not for third-party applications. AOSP's component permission check grants ROOT and SYSTEM UIDs before checking a component's required permission. A receiver-level `android:permission` using this permission is now present only on the debug probe component; it may allow the AOSP system forwarder while denying ordinary direct app senders. The API 35 probe records whether the platform defines the permission, but does not send broadcasts or prove enforcement. This still needs an AOSP image that declares the permission and OEM validation, plus distribution-policy review. It is not a permission Outer Sonic should request through `<uses-permission>`; no `<uses-permission>` has been added.
11. **Session IDs must be validated and owned.** Accept only positive session IDs; reject session 0 because it denotes the global output mix, not a normal player track. AOSP's helper currently rejects the generated/invalid sentinel but does not visibly reject zero in the inspected path. Outer Sonic must reject zero regardless. Duplicate opens may be idempotent; conflicting owners must not take over an active session; a close from a different owner must not release it. For a framework-forwarded event, the original UID is not present in the forwarded payload, so a direct-route UID registry cannot be reused unchanged.
12. **Global output mix insertion is deprecated.** Android explicitly deprecates attaching insert Equalizer/Bass Boost/Virtualizer effects to the global output mix using session ID `0`. This may be evaluated only as an opt-in, device-specific legacy compatibility experiment, never as the universal product foundation.
13. **Playback capture is not transparent post-mix DSP.** `AudioPlaybackCapture` copies eligible playback and requires `RECORD_AUDIO`, explicit user-approved `MediaProjection`, same user profile, eligible usages, and source-app capture policy. It cannot be assumed to capture every app or protected/restricted content. It is not an automatic fallback for the original output path.
14. **Control state is not output proof.** `hasControl()` and `getEnabled()` describe an effect engine's ownership/enabled state. They do not independently prove that a third-party app's audible stream passes through the intended effect instance.
15. **Background service lifetime is a distinct product gate.** AOSP's MusicFX helper binds its own hard-coded MusicFX service. Do not repurpose Outer Sonic's Media3 `mediaPlayback` service for external-effect monitoring. A separate user-started and user-visible foreground service (potentially `specialUse`, subject to Android and Google Play review) may be needed to keep a third-party effect adapter alive. No such service or FGS type has been added.

## Decision

- Keep the current Media3 Internal Player and its PCM16 DSP chain unchanged and independently testable.
- Keep platform effect inventory read-only; do not instantiate, attach, enable, or mutate an effect during discovery.
- Keep the pure Kotlin API 34+ sender validator as a **direct/OEM broadcast candidate only**. It validates the OS sender package/UID and package extra, but does not parse the framework-forwarded AOSP channel.
- Treat AOSP framework-forwarded session events as a distinct protocol. Before implementation, verify the forwarded sender identity, source metadata trust boundary, receiver selection, result ordering, and behavior when another EQ panel is installed/enabled. Do not try to gain selection through a positive intent-filter priority: non-privileged requests above zero are capped by Android.
- Do not add an always-enabled manifest receiver. Any future receiver must have an explicit user opt-in and a demonstrated way to avoid unexpectedly displacing or competing with the current platform EQ.
- Keep `android.permission.MODIFY_DEFAULT_AUDIO_EFFECTS` only as the receiver-level gate on the debug-only probe; do not request it as an app permission and do not assume the gate is compatible across OEMs or distribution channels.
- Do not require a PackageManager lookup to rediscover the UID for a sender whose identity is already provided by Android on the direct/OEM route.
- Keep the direct-route session registry keyed by session ID and exact OS-reported package/UID owner. Design a separate registry for AOSP-forwarded source metadata because the forwarded intent does not expose the original source UID.
- Add an effect adapter only after receiver selection, trust boundary, service lifecycle, effect-control priority, and resource-release behavior are separately reviewed.
- Keep legacy session-0 global-mix insertion disabled by default and isolated behind an explicit experimental compatibility setting if a later research gate justifies it.
- AOSP Android 16 QPR2 source inspection shows `MODIFY_AUDIO_SETTINGS` enforcement on the global output-mix session path. Do not add this permission speculatively to the per-track path; test the actual supported adapter first.
- Do not use `AudioPlaybackCapture` to intercept and re-inject third-party audio as the normal equalizer design. Any future capture-based tool must be a separate, explicit, user-consented feature with documented limitations.
- Do not use root, ADB, Shizuku, hidden APIs, accessibility-service workarounds, DRM circumvention, or permission bypass.
- On unsupported paths, leave normal Android playback unchanged and report a clear unavailable/unknown state.

## Truthful capability states

The eventual UI and diagnostics must distinguish:

1. **Descriptor available** — Android lists an effect implementation.
2. **Session event observed** — a direct source app or framework forwarder emits an OPEN/CLOSE event.
3. **Direct sender authenticated** — API 34+ initial-sender identity and package/session payload pass direct-route validation.
4. **Framework-forwarded event observed** — AOSP system forwarding delivered a session event, without claiming the forwarded package extra proves original caller identity.
5. **Effect control acquired** — the effect instance reports control ownership.
6. **Effect enabled** — the effect engine reports enabled state.
7. **Signal path verified** — controlled signal evidence shows that the intended source/output is being processed.
8. **Unavailable / unknown** — the platform, source app, or route does not expose enough support or evidence.

Never collapse these states into a generic "System EQ active" badge.

## Implementation status

- **Completed:** read-only `AudioEffect.queryEffects()` inventory, pure JVM descriptor classification tests, and API 35 emulator inventory instrumentation. No effect is created, attached, enabled, or modified.
- **Completed:** pure Kotlin validator and owner registry for a direct/OEM OPEN/CLOSE event path. It requires API 34+ OS sender metadata, matches the OS sender package against the package extra, validates a nonnegative OS sender UID, rejects session 0 and invalid payloads, makes duplicate opens idempotent, and rejects collisions or owner-mismatched closes. It performs no PackageManager lookup.
- **Completed (debug-only discovery and direct-permission harness):** a manifest probe in `src/debug` handles only the two OPEN/CLOSE action signatures, is disabled by default, and has a receiver-level `MODIFY_DEFAULT_AUDIO_EFFECTS` permission requirement. The debug manifest declares only narrow `<queries>` intent signatures for those actions. CI #94 recorded the app-visible query order on the API 35 QPR2 image: MusicFX `ControlPanelReceiver` appeared first and the enabled Outer Sonic probe second (priority 0) for both actions. This is an image-specific app query, not the privileged system-server selection order. The dedicated API 35 instrumentation test enables and restores only the Outer Sonic-owned probe, then sends a package-targeted synthetic OPEN from a private isolated UID and verifies that no event reaches the protected receiver. The test does not send an un-targeted framework-contract event, modify MusicFX, or create an `AudioEffect`.
- **Not validated:** actual AOSP `AudioService`/`MusicFxHelper` forwarding to Outer Sonic, system-server receiver selection, receiver permission behavior on the framework-forwarded hop, or external signal processing. CI #104 exposed that the old test attempted to change the installed MusicFX receiver state through `cmd package`; Android rejected that operation with `SecurityException` for both disable and restore. That test strategy has been removed. Automated tests must not mutate another installed/system package to force receiver ordering.
- **Not implemented yet:** an enabled production/AOSP receiver, direct/OEM dynamic receiver, actual system-forwarded event observation, receiver-permission enforcement proof on the framework-forwarded hop, component opt-in UI, service lifecycle, AudioEffect instantiation/attachment, native band mapping, effect-control handling, and signal-path verification. Receiver ordering cannot be safely influenced by requesting a positive intent-filter priority from an ordinary app.
- **No release-manifest audio-effect receiver, no audio-capture/microphone permission, no broad package-visibility permission, no `uses-permission` for `MODIFY_DEFAULT_AUDIO_EFFECTS`, no effect instance, and no foreground-service type has been added.**
- CI #86: 106 JVM + 3 API 35 emulator tests = 109 passed; zero failures/errors/skips.
- CI #87: 120 JVM + 3 API 35 emulator tests = 123 passed; zero failures/errors/skips.
- CI #88: 119 JVM + 3 API 35 emulator tests = 122 passed; zero failures/errors/skips.
- CI #89: 119 JVM + 3 API 35 emulator tests = 122 passed; zero failures/errors/skips.
- CI #90: 119 JVM + 3 API 35 emulator tests = 122 passed; zero failures/errors/skips. All 14 `OversampledTruePeakMeterTest` cases passed; lint, debug APK assembly, emulator instrumentation, and both artifact uploads succeeded.
- CI #94: 119 JVM + 4 API 35 QPR2 emulator tests = 123 passed; zero failures/errors/skips. Lint, debug APK assembly, emulator instrumentation, and both artifact uploads succeeded. The receiver-order probe reported MusicFX first and the Outer Sonic debug probe second for OPEN and CLOSE in the app-visible query; this is not proof of privileged system-server selection or delivered-event permission enforcement.
- **CI #105 on commit `9393381f2adc1d6d8fe439d20bd6797a7f70d8ac` passed:** 119 JVM unit tests + 5 API 35 emulator instrumentation tests = 124 passed; zero failures, errors, or skips. Lint, debug APK assembly, connected instrumentation, and APK/report uploads all succeeded. `AudioEffectProbePermissionInstrumentedTest` confirms that a package-targeted synthetic OPEN from isolated UID `99000` is rejected by the debug probe gate (`sendBroadcast()` raised `SecurityException` and no probe event was observed). The test changes only the Outer Sonic-owned debug probe state. This validates the direct isolated-sender boundary on this CI image only; it does not validate AOSP framework-forwarded delivery, a real third-party player, or signal-path processing. APK artifact `16713096820`; test-report artifact `16712299363`.
- These event-validator tests are pure Kotlin simulations. They do not prove Spotify, YouTube, or any other app sends the event contract, that an AOSP forwarder dispatches to Outer Sonic, or that an external audio signal is processed.

## Verification strategy

- The app-visible `queryBroadcastReceivers(intent, 0)` order is an image-specific observation and is not the privileged system-server selection result. CI #94 showed MusicFX first and the Outer Sonic probe second on the API 35 QPR2 image; do not call that result proof of the actual AOSP-selected receiver.
- The debug instrumentation test may temporarily enable/restore **only the Outer Sonic-owned probe**. It uses a package-targeted synthetic OPEN from an isolated sender to verify that the receiver permission blocks direct delivery. It must not change the enabled state of MusicFX or any other installed package.
- Actual AOSP forwarding is a separate, currently unverified gate. Test it only on a controlled AOSP system image whose receiver set/order is established at image-build time, not by runtime shell mutation of MusicFX. Observe the delivered OPEN/CLOSE event and document the forwarded sender identity and source-metadata trust boundary. Do not infer forwarding from app-visible query order or filter declarations; positive filter priorities above zero are capped for non-privileged apps.
- JVM tests cover descriptor classification, direct-route event validation, sender identity availability/API guards, package mismatch, invalid/session-zero rejection, duplicate opens, session collisions, close ownership, and registry clearing.
- API 35 QPR2 emulator instrumentation verifies that the debug probe is excluded while disabled, is enabled only for the query window, and is returned to its disabled default. The platform declares `MODIFY_DEFAULT_AUDIO_EFFECTS` at protection level `0x12`; the app does not hold it, yet CI #94's app-level OPEN/CLOSE queries listed the probe second after MusicFX. This does not prove receiver-permission enforcement on delivery, actual AOSP forwarding, system sender identity, or effect attachment.
- Further emulator/OEM tests must verify actual system-forwarded delivery and receiver-permission semantics on an image that declares the candidate permission. Do not introduce a production receiver until those tests are conclusive.
- Then test session lifecycle, service start/liveness, control loss, route changes, unsupported formats, and failure/bypass states without attaching effects before the earlier gates pass.
- Physical checks use the available Android phone and AirPods Pro. Broader speaker, wired, car-audio, Bluetooth speaker, and USB DAC claims remain unverified until those paths can be tested.
- Report emulator/simulation passes separately from real device and acoustic verification.

## Consequences

- The Internal Player remains the dependable path while external integration is researched.
- A device may advertise an Equalizer but still be incompatible with third-party session processing.
- A source app may not send session open/close broadcasts, may not share direct sender identity, or may be routed differently by its OEM.
- Current AOSP has a framework forwarder, but the default receiver selection and keep-alive implementation are tied to MusicFX assumptions and are not a general third-party plugin guarantee.
- A route change does not itself prove effect support; compatibility is tracked by Android version, device/firmware, source app, and route.
- No audio-capture or microphone permission, `QUERY_ALL_PACKAGES`, or broad package-visibility permission is added. Only the debug variant declares the two narrow action-intent visibility queries.

## References

- Android `AudioEffect` open/close session contract and extras: https://developer.android.com/reference/android/media/audiofx/AudioEffect
- Android `AudioEffect` session binding/global-mix deprecation: https://developer.android.com/reference/android/media/audiofx/AudioEffect#AudioEffect(int,int)
- Android `BroadcastReceiver` sender identity (API 34): https://developer.android.com/reference/android/content/BroadcastReceiver
- Android `BroadcastOptions.setShareIdentityEnabled()`: https://developer.android.com/reference/android/app/BroadcastOptions#setShareIdentityEnabled(boolean)
- Android package visibility guide: https://developer.android.com/training/package-visibility
- Google Play `QUERY_ALL_PACKAGES` policy: https://support.google.com/googleplay/android-developer/answer/10158779
- Android `AudioPlaybackCaptureConfiguration`: https://developer.android.com/reference/android/media/AudioPlaybackCaptureConfiguration
- Android capture guide: https://developer.android.com/media/platform/av-capture
- AOSP current `AudioService`: https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/services/core/java/com/android/server/audio/AudioService.java
- AOSP current `MusicFxHelper`: https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/services/core/java/com/android/server/audio/MusicFxHelper.java
- Android `PackageManager.queryBroadcastReceivers()` result ordering: https://developer.android.com/reference/android/content/pm/PackageManager#queryBroadcastReceivers(android.content.Intent,int)
- Android `<intent-filter android:priority>` and non-privileged priority cap: https://developer.android.com/guide/topics/manifest/intent-filter-element
- Android 16 QPR2 `MODIFY_DEFAULT_AUDIO_EFFECTS` declaration: https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android16-qpr2-release/core/res/AndroidManifest.xml
- AOSP component permission check for ROOT/SYSTEM UID: https://android.googlesource.com/platform/frameworks/base/+/1a008c1/core/java/android/app/ActivityManager.java
- AOSP Android 14 MusicFX manifest: https://android.googlesource.com/platform/packages/apps/MusicFX/+/refs/tags/android-14.0.0_r59/AndroidManifest.xml
- Older MusicFX compatibility panel selection reference: https://android.googlesource.com/platform/packages/apps/MusicFX/+/jb-dev/src/com/android/musicfx/Compatibility.java
- AOSP Android 16 QPR2 AudioFlinger permission path for global output mix: https://android.googlesource.com/platform/frameworks/av/+/refs/heads/android16-qpr2-release/services/audioflinger/AudioFlinger.cpp#4116

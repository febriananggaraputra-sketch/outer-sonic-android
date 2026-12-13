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
4. **Cross-app receiver identity is API-gated.** `BroadcastReceiver.getSentFromUid()` and `getSentFromPackage()` are available from API 34. The values may be unavailable (`Process.INVALID_UID` or `null`) when the receiver cannot access sender identity. For an exported dynamic receiver, compare the OS-reported sender package to `EXTRA_PACKAGE_NAME`, and compare the OS-reported UID to the UID resolved for that installed package. Reject any missing or inconsistent identity. On API 26–33, fail closed for automatic cross-app session handling rather than trusting the package-name extra alone.
5. **An exported dynamic receiver is intentional and must be guarded.** A future receiver listening to third-party announcements needs `Context.RECEIVER_EXPORTED` on modern Android. Its exported surface must be treated as untrusted input until the API 34+ sender identity and payload checks succeed.
6. **Session IDs must be validated and owned.** Accept only positive session IDs; reject session 0 because it denotes the global output mix, not a normal player track. Track each accepted session against the exact package/UID owner. Duplicate opens from the same owner may be idempotent; a conflicting owner must not displace the current owner; a close from a different owner must not release it.
7. **Global output mix insertion is deprecated.** Android explicitly deprecates attaching insert Equalizer/Bass Boost/Virtualizer effects to the global output mix using session ID `0`. This may be evaluated only as an opt-in, device-specific legacy compatibility experiment, never as the universal product foundation.
8. **Playback capture is not transparent post-mix DSP.** `AudioPlaybackCapture` copies eligible playback and requires `RECORD_AUDIO`, explicit user-approved `MediaProjection`, same user profile, eligible usages, and source-app capture policy. It cannot be assumed to capture every app or protected/restricted content. It is not an automatic fallback for the original output path.
9. **Control state is not output proof.** `hasControl()` and `getEnabled()` describe an effect engine's ownership/enabled state. They do not independently prove that a third-party app's audible stream passes through the intended effect instance.

## Decision

- Keep the current Media3 Internal Player and its PCM16 DSP chain unchanged and independently testable.
- Add a separate, capability-aware System Audio FX layer. Do not couple it to the Internal Player's DSP processor lifecycle.
- Start with non-invasive platform inventory using `AudioEffect.queryEffects()`; do not instantiate, attach, enable, or mutate an effect in the discovery step.
- Treat source-app session announcements as candidates only after API 34+ OS sender identity, package name, installed-package UID, action, and positive session ID have all been validated.
- Maintain an in-memory session registry keyed by session ID and exact package/UID owner. Reject session collisions and owner-mismatched closes.
- Do not automatically process announcements on API 26–33 while authenticated initial-sender identity is unavailable through the public API.
- Register any future cross-app dynamic receiver as exported only because external media players must reach it; validate all sender identity and extras before any action.
- Add an effect adapter only after the event-validation boundary, service lifecycle, effect-control priority, and resource-release behavior are separately reviewed.
- Keep legacy session-0 global-mix insertion disabled by default and isolated behind an explicit experimental compatibility setting if a later research gate justifies it.
- AOSP Android 16 QPR2 source inspection shows the `MODIFY_AUDIO_SETTINGS` enforcement on the global output-mix session path. Do not add this permission speculatively to the per-track path; test the actual supported adapter first.
- Do not use `AudioPlaybackCapture` to intercept and re-inject third-party audio as the normal equalizer design. Any future capture-based tool must be a separate, explicit, user-consented feature with documented limitations.
- Do not use root, ADB, Shizuku, hidden APIs, accessibility-service workarounds, DRM circumvention, or permission bypass.
- On unsupported paths, leave normal Android playback unchanged and report a clear unavailable/unknown state.

## Truthful capability states

The eventual UI and diagnostics must distinguish:

1. **Descriptor available** — Android lists an effect implementation.
2. **Session candidate announced** — a source app sends the documented open-session broadcast.
3. **Session announcement authenticated** — API 34+ OS sender identity and package/session payload pass validation.
4. **Effect control acquired** — the effect instance reports control ownership.
5. **Effect enabled** — the effect engine reports enabled state.
6. **Signal path verified** — controlled signal evidence shows that the intended source/output is being processed.
7. **Unavailable / unknown** — the platform, source app, or route does not expose enough support or evidence.

Never collapse these states into a generic "System EQ active" badge.

## Implementation status

- **Completed:** read-only `AudioEffect.queryEffects()` inventory, pure JVM descriptor classification tests, and API 35 emulator inventory instrumentation. No effect is created, attached, enabled, or modified.
- **Completed:** pure Kotlin validation and registry for the documented open/close session event contract. It requires API 34+ sender metadata, matches OS sender package against the package extra, matches sender UID against the installed package UID, rejects session 0 and other invalid payloads, makes duplicate opens idempotent, and rejects collisions or owner-mismatched closes.
- **Not implemented yet:** dynamic BroadcastReceiver registration, service lifecycle, AudioEffect instantiation/attachment, native band mapping, effect-control handling, and signal-path verification. The event validator/registry alone does not process external audio.
- The event-validation unit tests are simulation tests. They do not prove Spotify, YouTube, or any other app broadcasts the contract on a real device.

## Verification strategy

- JVM tests cover descriptor classification, event validation, sender identity mismatch, invalid/session-zero rejection, duplicate opens, session collisions, close ownership, and registry clearing.
- API 35 emulator instrumentation calls the read-only inventory query and checks result invariants. It does not claim the emulator supports global-mix insertion or cross-app session broadcasts.
- Further emulator tests should cover dynamic exported receiver lifecycle, API guards, session announcements, control loss, route changes, unsupported formats, and failure/bypass states.
- Physical checks use the available Android phone and AirPods Pro. Broader speaker, wired, car-audio, Bluetooth speaker, and USB DAC claims remain unverified until those paths can be tested.
- Report emulator/simulation passes separately from real device and acoustic verification.

## Consequences

- The Internal Player remains the dependable path while external integration is researched.
- A device may advertise an Equalizer but still be incompatible with third-party session processing.
- A source app may not send session open/close broadcasts at all.
- A route change does not itself prove effect support; compatibility is tracked by Android version, device/firmware, source app, and route.
- No new audio-capture or microphone permission is added by discovery and event-validation phases.

## References

- Android `AudioEffect` open/close session contract and extras: https://developer.android.com/reference/android/media/audiofx/AudioEffect
- Android `AudioEffect` session binding/global-mix deprecation: https://developer.android.com/reference/android/media/audiofx/AudioEffect#AudioEffect(int,int)
- Android `BroadcastReceiver` sender identity (API 34): https://developer.android.com/reference/android/content/BroadcastReceiver
- Android `Context.registerReceiver()` export flags: https://developer.android.com/reference/android/content/Context#registerReceiver(android.content.BroadcastReceiver,android.content.IntentFilter,int)
- Android `AudioPlaybackCaptureConfiguration`: https://developer.android.com/reference/android/media/AudioPlaybackCaptureConfiguration
- Android capture guide: https://developer.android.com/media/platform/av-capture
- AOSP Android 16 QPR2 AudioFlinger permission path: https://android.googlesource.com/platform/frameworks/av/+/refs/heads/android16-qpr2-release/services/audioflinger/AudioFlinger.cpp#4116

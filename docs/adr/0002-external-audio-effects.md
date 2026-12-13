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
3. **Global output mix insertion is deprecated.** Android explicitly deprecates attaching insert Equalizer/Bass Boost/Virtualizer effects to the global output mix using session ID `0`. This may be evaluated only as an opt-in, device-specific legacy compatibility experiment, never as the universal product foundation.
4. **Playback capture is not transparent post-mix DSP.** `AudioPlaybackCapture` copies eligible playback and requires `RECORD_AUDIO`, explicit user-approved `MediaProjection`, same user profile, eligible usages, and source-app capture policy. It cannot be assumed to capture every app or protected/restricted content. It is not an automatic fallback for the original output path.
5. **Control state is not output proof.** `hasControl()` and `getEnabled()` describe an effect engine's ownership/enabled state. They do not independently prove that a third-party app's audible stream passes through the intended effect instance.

## Decision

- Keep the current Media3 Internal Player and its PCM16 DSP chain unchanged and independently testable.
- Add a separate, capability-aware System Audio FX layer. Do not couple it to the Internal Player's DSP processor lifecycle.
- Start with non-invasive platform inventory using `AudioEffect.queryEffects()`; do not instantiate, attach, enable, or mutate an effect in the discovery step.
- Add a session adapter only when Android or a documented vendor/source-app contract provides a valid session identifier and lifecycle.
- Keep legacy session-0 global-mix insertion disabled by default and isolated behind an explicit experimental compatibility setting if a later research gate justifies it.
- Do not use `AudioPlaybackCapture` to intercept and re-inject third-party audio as the normal equalizer design. Any future capture-based tool must be a separate, explicit, user-consented feature with documented limitations.
- Do not use root, ADB, Shizuku, hidden APIs, accessibility-service workarounds, DRM circumvention, or permission bypass.
- On unsupported paths, leave normal Android playback unchanged and report a clear unavailable/unknown state.

## Truthful capability states

The eventual UI and diagnostics must distinguish:

1. **Descriptor available** — Android lists an effect implementation.
2. **Session candidate available** — a valid session ID is supplied through an authorized contract.
3. **Effect control acquired** — the effect instance reports control ownership.
4. **Effect enabled** — the effect engine reports enabled state.
5. **Signal path verified** — controlled signal evidence shows that the intended source/output is being processed.
6. **Unavailable / unknown** — the platform, source app, or route does not expose enough support or evidence.

Never collapse these states into a generic "System EQ active" badge.

## Verification strategy

- JVM tests cover descriptor classification and EMPTY versus UNAVAILABLE states.
- API 35 emulator instrumentation calls the read-only inventory query and checks result invariants. It does not claim the emulator supports global-mix insertion.
- Further emulator tests simulate lifecycle, session announcements, control loss, route changes, unsupported formats, and failure/bypass states.
- Physical checks use the available Android phone and AirPods Pro. Broader speaker, wired, car-audio, Bluetooth speaker, and USB DAC claims remain unverified until those paths can be tested.
- Report emulator/simulation passes separately from real device and acoustic verification.

## Consequences

- The Internal Player remains the dependable path while external integration is researched.
- A device may advertise an Equalizer but still be incompatible with third-party session processing.
- A route change does not itself prove effect support; compatibility is tracked by Android version, device/firmware, source app, and route.
- No new audio-capture or microphone permission is added by the discovery phase.

## References

- Android `AudioEffect`: https://developer.android.com/reference/android/media/audiofx/AudioEffect
- Android `AudioEffect.Descriptor`: https://developer.android.com/reference/android/media/audiofx/AudioEffect.Descriptor
- Android `AudioPlaybackCaptureConfiguration`: https://developer.android.com/reference/android/media/AudioPlaybackCaptureConfiguration
- Android capture guide: https://developer.android.com/media/platform/av-capture

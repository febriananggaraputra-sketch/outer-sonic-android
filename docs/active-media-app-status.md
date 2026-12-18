# Outer Sonic — Active Media App Status

**Status:** Home's optional active-media status card is implemented. PR #20 displays only the public app label and playback state exposed through a user-enabled NotificationListenerService / MediaSessionManager, with separate permission, disconnected-listener, no-session, and Internal Player states. It does not read notification bodies or track metadata and does not verify external DSP processing. CI #280 (18 December 2026) passed the current PR #17–#20 stack; physical source-app and cross-app signal-path validation remain open.  
**Roadmap:** Stage 5 — Adaptive Integration, with Home / Device Center presentation  
**Tracking:** [Issue #8 — System Audio FX](https://github.com/0utershouse-id/outer-sonic-android/issues/8) and [Issue #7 — Sound Studio UI](https://github.com/0utershouse-id/outer-sonic-android/issues/7)

## 1. User-visible requirement

When a supported media app is actively used, Outer Sonic should show the source app and its playback state. Examples include Spotify, YouTube, YouTube Music, and other apps that expose an Android media session.

The information belongs in a visible **Active Media App** status panel on Home / Device Center. Do not hide it only in developer diagnostics.

The panel should distinguish:
- **Source app:** user-visible application label (for example, Spotify or YouTube).
- **Playback state:** Playing, Buffering, Connecting, Paused, Stopped, Error, or Unknown.
- **Detection state:** Permission needed, Connected, No active media session detected, or Source unavailable.
- **Output route:** show a route only when the platform can identify it reliably for the relevant path. Do not infer that a connected Bluetooth device is carrying this particular app's playback.
- **DSP state:** Not processed, Internal Player processing, External effect detected/control acquired, or External signal path verified. Never merge this with playback state.

A detected media session means only that Android exposes an active media controller. It does **not** prove that its audio is currently audible, routed to a particular device, or processed by Outer Sonic.

## 2. Public Android API path

Preferred first implementation:
1. Declare a narrow `NotificationListenerService` component.
2. Explain the feature and its data boundary before sending the user to Android's notification-access settings. Access must be optional and explicitly enabled by the user.
3. Once the listener is enabled and connected, use `MediaSessionManager.getActiveSessions(ComponentName)` with the enabled listener component.
4. Read each returned `MediaController.getPackageName()` and `getPlaybackState()`; map the state to a small, stable UI enum.
5. Resolve the package label/icon for display. Do not read notification text, message bodies, media title/artist, or unrelated notification contents for this status feature.
6. Register both the MediaSessionManager active-session listener and per-controller callbacks while the listener is connected; release both at lifecycle boundaries. Respect onListenerConnected() / onListenerDisconnected().
7. Do not persist playback history or upload source-app activity. Keep the current status in memory unless the user explicitly asks for local history later.

Android documents that `MediaSessionManager.getActiveSessions()` requires either the privileged `MEDIA_CONTENT_CONTROL` permission or an enabled `NotificationListenerService`, whose component is passed to the API. An ordinary consumer APK must not request the signature/privileged permission. The media controller exposes the session owner's package name and playback state through public APIs.

Official references:
- [MediaSessionManager — active sessions](https://developer.android.com/reference/android/media/session/MediaSessionManager#getActiveSessions(android.content.ComponentName))
- [MediaController — package name and playback state](https://developer.android.com/reference/android/media/session/MediaController)
- [PlaybackState — playing, buffering, paused, stopped, and active states](https://developer.android.com/reference/android/media/session/PlaybackState)
- [NotificationListenerService lifecycle](https://developer.android.com/reference/android/service/notification/NotificationListenerService)
- [Notification listener settings actions](https://developer.android.com/reference/android/provider/Settings#ACTION_NOTIFICATION_LISTENER_SETTINGS)

## 3. Permission and privacy rules

Notification access is a sensitive, user-controlled capability:
- No silent enablement and no permission prompt at first launch.
- Explain that access is used only to identify active media sessions and playback status.
- Offer a clear enable / settings action and a visible disabled state.
- If the user does not grant access, the rest of Outer Sonic remains usable.
- No notification-body collection, notification mirroring, message reading, notification dismissal, or notification-history feature.
- No broad installed-app enumeration permission, Usage Access, Accessibility Service, root, ADB, Shizuku, reflection, or hidden API.
- Provide a clear disable/revoke path and immediately clear current source state when access is lost.

## 4. Honest fallback and edge cases

The public active-session API does not guarantee that every media app publishes a usable media session. Therefore:
- If permission is missing: show **Media app detection disabled**.
- If the listener is connected but no session is returned: show **No active media session detected**.
- If a session has no package/state data: show **Source/state unavailable** rather than guessing.
- If the session is paused: show the app as **Paused**, not actively processing audio.
- If more than one session exists, the reducer preserves every external session in the platform-provided order while keeping the primary-source selection behavior. The Home card displays up to three external app labels and playback states, then summarizes any additional sessions with a count. Outer Sonic's own Internal Player is excluded from the external list and reported separately. This is a compact status summary, not a claim that every exposed session is audible or processed.
- If an app's audio is playing without a discoverable media session, do not claim the source app is known. A separate public playback callback may reveal playback configuration/state metadata, but must not use hidden `getClientUid()` / `getSessionId()` methods to identify or attach to another app.

## 5. Independent status model

Home / Device Center must show independent fields so that one signal never implies another:

| Field | Example | What it proves |
|---|---|---|
| Media app | Spotify | Android exposed a media session owned by Spotify |
| Playback state | Playing | Session reports Playing |
| Output device | AirPods Pro (only when route is actually verified) | Route identity for the stated path |
| Effect state | DynamicsProcessing control acquired | Effect engine reports that state |
| Signal path | Not verified / Verified with evidence | Whether the external stream is independently proven to pass through Outer Sonic |

Bluetooth connected, a foreground app guess, a media session, an effect descriptor, `hasControl()`, and `getEnabled()` are never interchangeable proof.

## 6. Verification plan

### JVM tests
- PlaybackState to UI-state mapping.
- Source label fallback when package resolution fails.
- Multiple-session priority selection.
- Null/unknown playback state handling.
- Permission and listener lifecycle state machine.
- Ensure app status and DSP status cannot imply each other.

### API 35+ emulator instrumentation
- Disabled permission renders the correct explanatory state.
- Listener connected/disconnected updates the state.
- Controlled test MediaSession appears with correct package and playback state.
- State changes (Playing → Paused → Stopped) update the card.
- Revoking access clears the source and stops observation.
- No notification text or media title is copied to logs/storage.

### Physical device
- Spotify and YouTube, plus any additional installed media apps that expose a session.
- App display name and correct state while playing, buffering, paused, and stopped.
- Repeat with phone speaker, wired output, Bluetooth TWS/AirPods Pro, Bluetooth headphones, Bluetooth speaker, car audio, and USB DAC where available.
- Test route changes while playing; the source label should remain independent of the output label.
- Test cases where a stream plays but no session is exposed; show unknown/unavailable instead of a false negative.

Automated tests prove state handling and API interaction on the test image, not universal app detection or physical audio processing.

## 7. Scope boundary

This feature is **active media-source status**, not a general foreground-app monitor. It identifies media sessions that Android makes visible through the user-enabled notification listener. It does not track every app the user opens. It does not itself process audio, discover a private third-party AudioTrack session ID, or prove a cross-app signal path.

The actual External System Audio FX route remains tracked separately in Issue #8. The Internal Player's own route observer and DSP telemetry remain independent.


## 8. Implementation and current validation

The development branch now includes:
- An Android NotificationListenerService protected by BIND_NOTIFICATION_LISTENER_SERVICE.
- MediaSessionManager.getActiveSessions() for initial state and an active-sessions-changed listener for newly starting/stopping sessions.
- MediaController.Callback for playback-state and session-destroyed updates.
- A status reducer that selects the primary active controller in platform priority order and tracks the Internal Player separately.
- A Home control panel that displays the app label/playback state when exposed, otherwise an explicit no-session/permission state.

The listener reads only package name and playback state. It does not read notification text, message contents, track title, artist or notification history. Some apps may not expose an Android media session; in that case the source remains unknown. This feature does not observe every foreground app.

CI #152 failed because the notification service referenced MainActivity without an UnstableApi opt-in. CI #153 then failed because the annotation was placed on the entire ExternalAudioEffectService class, propagating the marker to its callers. The next correction removes the Activity class reference and uses PackageManager.getLaunchIntentForPackage for the notification tap action, avoiding an unstable-API opt-in. CI #153's XML report confirms 149 JVM tests with zero failures/errors/skips; lint still failed and emulator instrumentation did not run. CI #154 must validate the narrower correction and emulator tests before the prototype is accepted.

## 9. Notification and screen state disambiguation — 17 December 2026

The External Audio foreground notification and Home / External Audio Control card now consume the same pure status reducer. They separately display:

- Notification Access is required.
- Access is enabled but the media listener is not connected.
- A listener is connected but no media session is exposed.
- An external media session is exposed, with its package label and playback state.
- The Internal Player is active without an external media source.
- A media session exists but its app label is unavailable.

The listener remains limited to app package and playback state. It does not read notification text, track metadata, artist, message bodies, or notification history. Reopening Notification Access settings is offered when permission is missing or the listener is disconnected; a separate refresh action re-reads the permission state.

This UI state is diagnostic only. A Spotify/YouTube session label proves Android exposed a media controller; it does not prove audio is audible on the selected route or that Outer Sonic DSP processes the stream. The Global EQ control state and signal-path-verification state remain independently displayed.

PR #13 adds JVM state-reducer tests, notification instrumentation assertions for permission/disconnected/no-session/source states, and an API 35 Compose assertion for the permission-needed screen. Physical Spotify and YouTube validation remains a separate gate.


## 10. PR #20 Home card and CI verification — 18 December 2026

PR #20 adds the active-media status card to Home. It reports the media-session owner label and public playback state only, keeps the app's own Internal Player separate from external sources, and provides a user-initiated route to Android Notification Access settings when access is missing or the listener is disconnected. The card explicitly states that session detection does not verify third-party audio processing. Notification payloads, track titles, artists, message bodies, and history are not read or stored.

CI #280 (run [50242300082](https://github.com/0utershouse-id/outer-sonic-android/actions/runs/50242300082)) on commit [38757fbce83d046a5af7d65de57fcf0564d22bea](https://github.com/0utershouse-id/outer-sonic-android/commit/38757fbce83d046a5af7d65de57fcf0564d22bea) completed successfully. Extracted XML reports confirm **110 Audio Engine JVM tests + 91 App JVM tests + 35 API 35 emulator instrumentation tests = 236 passed**, with zero failures, errors, or skips. The emulator suite includes six Home media-status card states and the Home OS ULTRA quick-link navigation assertion. Android checks, lint, Debug and unsigned Release APK assembly, benchmark APK assembly, emulator instrumentation, and report/artifact uploads completed successfully.

The AndroidX benchmark APK was assembled but **not executed**. CI does not establish physical-device media-session detection, Spotify/YouTube signal-path processing, route compatibility, acoustic quality, or physical listening results. Those remain separate Stage 5 validation gates.


## 11. Multi-session Home status — 18 December 2026

PR #21 on `feature/stage5-multi-media-session-status` extends the Home card from a single external source to a compact multi-session summary. The listener snapshot retains all external MediaSessionManager controllers in platform order, excludes Outer Sonic's own Internal Player from that list, and keeps the existing primary-source state separately. Home renders at most three external app labels and playback states; any remaining entries are represented by an additional-session count. The complete external list is cleared when Notification Access is revoked or the listener disconnects.

CI #289 (run [50258225557](https://github.com/0utershouse-id/outer-sonic-android/actions/runs/50258225557)) on commit [5b4af1ac9f1470aa75b4c88383678ee955e6aea4](https://github.com/0utershouse-id/outer-sonic-android/commit/5b4af1ac9f1470aa75b4c88383678ee955e6aea4) completed successfully. Extracted XML reports confirm **110 Audio Engine JVM tests + 92 App JVM tests + 36 API 35 emulator instrumentation tests = 238 passed**, with zero failures, errors, or skips. The multi-session Home Compose test contains seven passing assertions/checks.

Debug APK, unsigned Release APK, and Audio Engine benchmark APK assembly succeeded. The benchmark APK was not executed. These CI results validate build and automated state/UI behavior only; they do not establish physical media-session detection, Spotify/YouTube DSP processing, output-route compatibility, or acoustic performance. Physical verification remains outstanding.


## 12. Device Center compatibility status — 18 December 2026

The Device Center now includes a compact **External Audio Compatibility** summary with separate rows for public media-session detection and the experimental Global Output EQ engine state. The media row reports only whether Notification Access is unavailable, the listener is disconnected, no external sessions are exposed, or how many external sessions Android exposes. The Global Output EQ row reports only its native effect-controller state (not attempted, control acquired, bypassed, control lost, unsupported, error, or released).

The card explicitly states that a media-session count, native effect control, and the output-endpoint inventory are independent observations. None verifies that Spotify, YouTube, or another third-party stream passes through Outer Sonic DSP, nor does an available endpoint establish the active route. The Internal Player PCM DSP path remains separate. This is a truthful status presentation, not a new audio-processing adapter.


## 13. Device Center compatibility status — CI #293

PR #22 adds a read-only External Audio Compatibility card to Device Center. It shows Notification Access / MediaSessionManager status separately from the experimental Global Output EQ controller state. It explicitly distinguishes detected media sessions, native effect control, and listed output endpoints from proof of an active external audio route or third-party DSP signal path. Internal Player PCM DSP remains a separate path.

CI #293 (run [50284444363](https://github.com/0utershouse-id/outer-sonic-android/actions/runs/50284444363)) on commit [aebad1c853df66f0dc84e2680ca3c9f83ea771d6](https://github.com/0utershouse-id/outer-sonic-android/commit/aebad1c853df66f0dc84e2680ca3c9f83ea771d6) passed **110 Audio Engine JVM tests + 92 App JVM tests + 40 API 35 emulator instrumentation tests = 242 passed**, with zero failures, errors, or skips. All four compatibility-card Compose scenarios passed. Debug and unsigned Release APKs and the Audio Engine benchmark APK were assembled; the benchmark was not executed. CI validates build, static checks, JVM behavior and emulator UI behavior only. Physical Spotify/YouTube signal-path A/B, real route behavior, and acoustic quality remain unverified.

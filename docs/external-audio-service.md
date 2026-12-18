# Outer Sonic — External Audio Service and Notification Controls

**Status:** user-started foreground service, notification-shade controls and optional media-session detection implemented. An opt-in, deprecated Android global output-mix Equalizer experiment is now under validation; third-party signal-path processing remains unverified.
**Roadmap:** Stage 5 — Adaptive Integration  
**Tracking:** [Issue #8 — System Audio FX](https://github.com/0utershouse-id/outer-sonic-android/issues/8), [Issue #7 — Professional UI](https://github.com/0utershouse-id/outer-sonic-android/issues/7), [Active Media App Status](active-media-app-status.md)

## 1. User requirement

The user supplied a real Android notification-shade screenshot from an installed equalizer. Outer Sonic should provide an equivalent, branded and more informative control surface.

When the user explicitly enables External Audio FX inside Outer Sonic:
- A dedicated user-visible service should remain active while the user changes to Spotify, YouTube, a browser, social apps, games, or other apps.
- A persistent/ongoing Outer Sonic notification should show the real service, source-app, output-route, and DSP states.
- The user should be able to bypass/resume processing and fully turn off the service directly from the notification shade without opening the app.
- Switching apps or pausing a stream briefly must not silently stop the enabled service. A live media-session change refreshes the notification; no detected session is reported honestly and does not stop the service.
- The service remains enabled until the user turns it off or Android/OEM lifecycle controls stop it. It must not fight OS controls, auto-restart after an explicit user stop, or claim to be impossible to kill.

This is an external-effect service. It is separate from the existing Media3 Internal Player and must not use the Internal Player's mediaPlayback service as a catch-all.

## 2. Independent state model

The service and notification must never collapse these signals into one generic ON/OFF label.

| State dimension | Example values | Meaning |
|---|---|---|
| Service lifecycle | Stopped, Starting, Running, Stopping, Failed | Whether the dedicated foreground service exists |
| User mode | Enabled, Bypassed | Whether the user wants the external processing mode available or bypassed |
| Media source | Spotify, YouTube, Other app, None detected, Unknown | Source app only when Android exposes a media session |
| Media session | Playing, Buffering, Connecting, Paused, Stopped, Error, Unknown | Reported MediaController state |
| Output route | Built-in, Wired, Bluetooth, USB, HDMI, Unknown | Show only a route verified for the relevant playback/effect path |
| Effect lifecycle | Not attempted, Attached, Refused, Released, Lost control, Error | Native Android effect handle state |
| Effect control | Acquired, Not acquired, Unknown | Effect engine ownership only |
| Effect enable state | Enabled, Disabled, Unknown | Effect API readback only |
| Signal path | Not verified, Verified with evidence, Failed with evidence | Whether the external audio stream is independently proven to traverse the effect |

A status-only start must say **Status only · DSP unverified**; it must not say Active/Aktif. When the native Global Output EQ controller reports control, the notification may say **Control only · path unverified**. Offer **Bypass / Resume** only while native global-EQ control is acquired or the same controller is bypassed; otherwise expose **Turn Off** only. Use **Processing verified** only after an independent signal-path verification record exists for that device/OS/app/route combination.

hasControl(), getEnabled(), an effect descriptor, Bluetooth connection, a media session in Playing state, notification existence, and foreground-service status are not signal-path proof.

## 3. Notification design and actions

Create a dedicated notification channel for External Audio FX. The notification is branded with the approved Outer Sonic icon and a concise status.

Suggested collapsed content:
- Title: Outer Sonic
- Text: Spotify · Playing · Bluetooth only when each field is known; otherwise use an honest fallback such as Waiting for supported audio.
- Subtext/status: Processing verified, Effect unavailable, Bypassed, or Enabled · Not yet verified.

Expanded actions:
- **Bypass / Resume:** expose these actions only while the native global-EQ controller is in `CONTROL_ACQUIRED` or `BYPASSED`. Change only that controller's state; keep the foreground service alive. A status-only, unsupported, lost-control, or error state must not expose a misleading Bypass/Resume action.
- **Turn Off:** release the effect handle, unregister callbacks, clear transient source/route state, stop the service, and remove its foreground notification.
- Notification tap may open the External Audio FX status page, but this is not required for Bypass/Resume/Turn Off.

Use explicit, immutable PendingIntents targeting the non-exported service. Validate each action and make commands idempotent. Never accept arbitrary effect parameters or a caller-supplied session ID from a notification Intent. Do not log private media metadata. The service observes the in-process status Hub so a newly detected media-session source or playback-state change rebuilds the notification while the foreground service is active.

A separate Quick Settings Tile may be evaluated later; it is optional. The ongoing notification with direct controls is the baseline.

## 4. Foreground-service architecture

- Add a dedicated service, for example ExternalAudioEffectService; do not repurpose OuterSonicPlaybackService.
- Start it only following an explicit in-app user action while Outer Sonic is visible. Notification permission and notification-channel visibility must be reported separately; they must not block a user-requested EQ start.
- Call startForeground() immediately with the accurate initial notification and an explicitly selected service type.
- Keep the service process responsible for one global experimental effect instance at most, media-session monitoring callbacks, route observation where justified, notification state updates, and deterministic release.
- Switching to another app must not stop the service.
- Do not depend on a periodic polling loop for all state. Use platform/media-session callbacks and bounded refresh on service start, action, or route changes.
- Do not start this FGS merely because a NotificationListenerService detects Spotify/YouTube in the background. Android 12+ restricts background FGS starts; media-session detection is not itself a start exemption.
- Do not automatically start this service from boot or on package replacement in the first release.
- Treat force-stop, crash, Android Task Manager Stop, OEM process termination, and explicit user Turn Off as possible lifecycle outcomes. Do not evade any system/user control or silently resurrect after explicit user stop.

### FGS type decision — development candidate, release gated

Current candidate: specialUse, only if the documented user-visible, continuous external DSP use case is accepted by platform and Google Play policy review. It requires FOREGROUND_SERVICE_SPECIAL_USE, a truthful PROPERTY_SPECIAL_USE_FGS_SUBTYPE explanation in the service manifest entry, and a Play Console declaration/review. The final use-case text must accurately say the service maintains a user-enabled Android external audio-effect path and shade controls; it must not imply audio playback is supplied by Outer Sonic.

Do not label this service mediaPlayback just because the audio being modified is music. Android describes mediaPlayback for continuing audio or video playback from the app. Outer Sonic's external DSP service does not own or play Spotify/YouTube streams.

The current development manifest declares specialUse with FOREGROUND_SERVICE_SPECIAL_USE and a subtype description because the External Audio status service is not the app's own media playback. This is a development candidate, not Play approval. Before distribution, validate:
1. Current Android/Google Play target-policy eligibility for the exact proposed DSP use case.
2. Whether specialUse is accepted for this app's actual distribution and user-visible purpose.
3. Required permissions, subtype text, and runtime type constant on each supported Android API.
4. Whether a non-FGS alternative can meet the required continuous effect lifecycle. If not, document why interruption would defeat the user-requested audio experience.

Official references:
- [Foreground service types / specialUse](https://developer.android.com/about/versions/14/changes/fgs-types-required)
- [Foreground services overview](https://developer.android.com/develop/background-work/services/foreground-services)
- [Background FGS start restrictions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start)
- [Google Play foreground-service policy](https://support.google.com/googleplay/android-developer/answer/16559646)

## 5. Notification permission and Android behavior

- Do not gate the user's explicit Global Output EQ start on POST_NOTIFICATIONS permission or `NotificationManager.areNotificationsEnabled()`. Android permits an app to launch a foreground service without requesting POST_NOTIFICATIONS; the service must still supply its foreground notification.
- Notification permission controls ordinary notification-drawer visibility, not whether the in-app user may request the experimental EQ. When permission is denied, Android 13+ still lists the foreground service in Task Manager while hiding its notification from the drawer.
- If app notifications or the channel are disabled, show an in-app advisory that shade controls may be hidden. Keep Retry Global EQ and Turn Off available in the app; never report that shade controls are visible when they are not.
- The app may offer a separate notification-permission prompt to restore shade controls, but declining it must not prevent the user-requested EQ start.
- Android 14+ allows users to dismiss most ongoing foreground-service notifications while the device is unlocked. Do not promise that the notification is impossible to swipe away. If the service continues after a notification dismissal, keep its internal state truthful and provide a way to restore/repost the status from the visible app. Respect system stop controls.
- Android's Active Apps / Task Manager Stop action can terminate the process. Do not auto-restart after this explicit user/system stop.
- On Android 8+ create and check an explicit notification channel; if the user disables the channel, report the limitation and do not fake the notification.

References:
- [Android 13 notification permission and FGS visibility](https://developer.android.com/about/versions/13/behavior-changes-13)
- [Android 14 notification dismissal behavior](https://developer.android.com/about/versions/14/behavior-changes-all#non-dismissible-notifications)
- [Notification.Builder.setOngoing](https://developer.android.com/reference/android/app/Notification.Builder#setOngoing(boolean))
- [Service.stopForeground](https://developer.android.com/reference/android/app/Service#stopForeground(int))

## 6. External DSP lifecycle

This first service prototype does not create or attach an AudioEffect and does not process third-party audio. Its notification and Home panel always show the signal path as not verified. A Global Mix adapter remains a separate implementation step.

For the optional Global Mix experiment:
1. Preserve the Internal Player DSP chain unchanged.
2. Create no more than one DynamicsProcessing effect against session 0.
3. Keep the experiment opt-in and disabled by default until the device-specific validation gates pass.
4. Use normal control priority (0), observe control loss and effect readback, and avoid fighting OEM/system effects.
5. Bypass must disable or release the experiment effect and verify the resulting effect state; the service may remain running.
6. Resume may attempt to recreate/re-enable the effect only when the user explicitly requests it and the route/device remains eligible.
7. Turn Off must release all effect handles and callbacks before stopping the service.
8. Route changes must re-evaluate capability and release/recreate only through safe, tested transitions.
9. No automatic fallback to playback capture/re-injection, hidden APIs, root, ADB, Shizuku, patches, or permission bypass.
10. If the external effect is unavailable, ordinary Android playback remains untouched and the notification says Waiting / Unsupported / Not verified as appropriate.

## 7. Active media app integration

Use the optional, user-enabled NotificationListenerService + MediaSessionManager design from active-media-app-status.md. Only app label/package name and MediaController playback state are needed for the status card. Do not inspect notification bodies, track title/artist, messaging, notification history, or unrelated content.

A session playing is not proof of sound reaching a particular Bluetooth device. Do not infer that route from media-session presence or a Bluetooth connection alone.

## 8. Privacy, security, and lifecycle

- Service component is non-exported unless an Android API contract requires a narrowly scoped component; never export a generic effect-control command endpoint.
- PendingIntents are explicit and immutable.
- Keep only ephemeral state in memory by default. No cloud upload, app-activity history, or notification-content storage.
- Persist only the user's explicit enabled/bypass preference if required for UI restore; do not auto-restart from stored preference after user Turn Off, Task Manager Stop, force-stop, or explicit service-stop state.
- Clear media-source state on listener disconnect/permission revoke and remove callbacks/controllers.
- Use stopForeground(STOP_FOREGROUND_REMOVE) plus stopSelf() for full shutdown so the service's notification is removed.
- Handle service recreation, null start Intent, notification action duplication, effect-control loss, adapter refusal, and route transitions without double instantiation or double DSP.
- Avoid high-frequency notification updates; update only on meaningful state changes and rate-limit noisy metadata/state events.

## 9. Verification plan

### JVM unit tests
- State reducer combinations: enabled, bypassed, waiting, unsupported, not verified, control lost, stopped, failed.
- Notification title/text/action mapping for every state.
- Bypass/Resume/Turn Off command idempotency and ordering.
- Effect lifecycle: one attachment maximum, release exactly once, no recreation after user stop.
- Media app state is independent of route and DSP verification.
- Notification permission/channel state cannot report shade controls as available when they are unavailable.
- No unknown state defaults to Processing verified.

### API 35+ emulator instrumentation
- Explicit UI start while Activity is foreground succeeds and immediately posts the notification.
- Switching to another activity/app does not stop the service.
- Bypass action updates status and disables/releases the experimental effect without stopping the service.
- Resume action attempts reattachment only on supported test configuration and updates state truthfully.
- Turn Off releases test effect handles, unregisters all listeners and removes notification/service.
- Android 13 notification permission denial shows the correct gated UI; do not claim drawer visibility.
- Android 14+ notification dismissal and Task Manager Stop are handled without silent resurrection.
- NotificationListener revocation/disconnect clears source-app status.
- No crash, duplicate service, duplicate effect, wake loop, or notification spam.

### Physical device / audio validation
- Test Spotify and YouTube independently while switching away from Outer Sonic.
- Repeat on built-in phone speaker, wired output where supported, AirPods Pro/TWS, Bluetooth headphones, Bluetooth speaker, car Bluetooth, and USB DAC/external audio where available.
- Verify service and notification survive app switching and screen lock; verify user bypass/resume/stop actions.
- Check effect state, route changes, no duplicate/dry+wet parallel audio, no feedback/echo, latency, clipping/distortion, battery/thermal impact, and level-matched A/B sound difference.
- Record device model, Android build, source app/version, route, Bluetooth codec if observable, and evidence source.
- Emulator success is not proof of physical audio effects. A notification is not proof of audio processing.

## 10. Release gates and current state

Before production release:
- External DSP adapter must have a supported path and physical signal-path evidence.
- FGS type and Google Play policy must be resolved for the intended distribution.
- Notification actions must work on supported API levels and OEM notification shades.
- User stop, notification dismissal, denied notification permission, route loss, and effect-control loss must all have honest behavior.
- Device/app/route compatibility matrix must distinguish Verified, Unsupported, Not tested, and Unknown.

**Current implementation state (16 December 2026):** commits 6645b8a through 96b172e add a dedicated user-started ExternalAudioEffectService, Home status/control card, ongoing notification with Bypass/Resume and Turn Off actions, and optional NotificationListenerService / MediaSessionManager source-app detection. The service does not instantiate an external AudioEffect, so Spotify, YouTube and other third-party audio are not processed. CI #157 on commit 96b172e passed Android lint/build tasks, 89 Audio Engine JVM tests, 60 app JVM tests, 24 API 35 emulator instrumentation tests, debug APK assembly, benchmark APK assembly, and artifact uploads (173 automated tests total, zero failures/errors/skips). This is emulator/build evidence only, not external signal-path or physical-route proof. The current hardening change excludes Outer Sonic's own media session from the external-source label, clears media state and registrations on listener destruction, and gates service start on app notification availability plus the dedicated notification channel. These changes await the CI run triggered by this commit. The specialUse FGS declaration remains a development candidate pending Google Play policy approval.


## 11. Experimental Global Output Equalizer — 16 December 2026

An opt-in compatibility experiment now uses the public Android `Equalizer(0, 0)` API on output-mix session 0. Android deprecates insert effects on this session; OEM/firmware implementations may refuse control or route streams around it. This is a best-effort legacy compatibility path, not universal app-session access.

The experiment:
- Starts only after the user presses **Try Experimental Global Output EQ**.
- Queries the native band count, center frequencies, millibel level range and control ownership at runtime.
- Maps the ten-point Outer Sonic Free preset curve to native bands using log-frequency interpolation.
- Applies a relative downward offset when the preset includes positive gains. This is not a measured preamp or true headroom guarantee.
- Saves the original native band levels and enabled state; Bypass and Turn Off restore these values when Outer Sonic still owns control.
- Observes native control loss and does not fight OEM/system effects or other equalizers.
- Keeps the notification and UI at **Signal path: Not verified** until independent physical A/B evidence exists for a particular device/app/route.

**Important:** Global Output may also affect eligible Internal Player and system audio. Do not use it while evaluating Internal Player DSP. Direct/offloaded paths and some Bluetooth/USB output implementations may not pass through the legacy global effect.

Validation still required: same-volume Spotify and YouTube A/B comparisons with Global EQ enabled versus bypassed, first on the built-in speaker and then Bluetooth/TWS including AirPods Pro. Record handset model, Android build, app version and route. Emulator acquisition/readback tests cannot prove that a real third-party stream is processed.

**Status semantics hardening — 18 December 2026:** the Home control card and foreground notification now distinguish a status-only running service from native Global Output EQ control. They do not use Active/Aktif as a generic service-running label. Bypass/Resume controls are shown only when the native controller reports acquired control or its bypassed state; other states retain Turn Off only. Even a reported native control state continues to say that the third-party signal path is unverified.


**External EQ start/retry correction — 18 December 2026:** the Home card no longer blocks a user-requested Global Output EQ start when POST_NOTIFICATIONS is denied or app/channel notifications are disabled. It reports that notification-shade controls may be hidden, while retaining in-app Retry and Turn Off controls. When the service is running without a native global-EQ controller, the card exposes **Retry Global EQ** and displays the controller's detailed status message. Native control acquisition still does not verify third-party audio routing or audible output.


## 12. Player audio-session Equalizer integration — 18 December 2026

The experimental External EQ service now listens, while the user-started service is active, for the standard Android `ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION` and `ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION` broadcasts. When a currently active external media app provides a positive audio-session ID, Outer Sonic attempts to attach a native Equalizer to that specific session using the public `Equalizer(priority, audioSessionId)` constructor.

This path is preferred over session 0 when it succeeds. The legacy output-mix controller is released after a player-session EQ has been applied, preventing both paths from applying the same preset at once. The implementation accepts an event only when Android 14 (API 34) or later exposes the OS-reported initial sender package and UID, and the sender package exactly matches the mandatory package extra. It then additionally requires that package to be concurrently exposed as an active external MediaSession; it rejects Outer Sonic's own session, unknown apps, paused sessions and session ID 0. Events without verifiable direct source-app identity—including API 26–33 events and framework-forwarded broadcasts whose sender is the system rather than the player—are deliberately rejected. The effect handle is released on the matching authenticated close event, Notification Access/listener loss, service stop or service destruction.

The controller now reads every native band back after writing it. The UI can distinguish:
- **App-session EQ attached:** Android granted control and every requested band value was read back. This is stronger than session-0 control ownership, but does not constitute an acoustic or signal-path measurement.
- **Session EQ unavailable:** the app session was announced but Android refused the effect, did not retain it, or returned different band values.
- **Media app detected, no audio-session ID:** MediaSessionManager sees playback, but the player has not supplied the standard effect-session broadcast to Outer Sonic. Notification Access alone cannot supply this ID.

The app-session route is conditional on the player app sending the standard Android effect-session broadcasts. If Spotify does not send them on a given version/device, Outer Sonic cannot derive Spotify's private AudioTrack session ID from MediaSessionManager. The deprecated session-0 fallback remains OEM/device dependent and must not be represented as system-wide processing. No playback capture, root, ADB, Shizuku, hidden API, or permission bypass is used.

**Physical validation required:** start External EQ first, then stop and reopen the player so it can announce a new audio session. Test Spotify with a clearly audible preset difference at matched playback volume, then test bypass/resume. Record whether Outer Sonic reports an app-session EQ attachment and whether audible output actually changes. Emulator/unit success is not physical output-path proof.


The player-session open broadcast is retried for a short bounded window so a concurrent MediaSession update can become visible before Outer Sonic validates the source package. This is not polling and does not infer a session ID; it retries only the exact package/session values supplied by the player. A user-requested Bypass remains sticky across session close/reopen: a later player broadcast cannot silently reactivate EQ until the user explicitly selects Resume.

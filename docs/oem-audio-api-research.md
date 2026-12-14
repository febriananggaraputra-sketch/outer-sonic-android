# Outer Sonic — OEM Audio API Research Matrix

**Last reviewed:** 14 December 2026  
**Scope:** Android third-party audio effects, karaoke/in-ear monitoring, and app-owned media output routing.  
**Tracking:** [Issue #8 — System Audio FX](https://github.com/0utershouse-id/outer-sonic-android/issues/8), [ADR 0002](adr/0002-external-audio-effects.md).

This matrix separates three different capabilities that must not be presented as one feature:

1. **External-app signal processing** — applying Outer Sonic DSP to another app's playback.
2. **Karaoke / in-ear monitoring** — processing a microphone or app-owned KTV playback/recording path.
3. **Media output routing** — sending Outer Sonic's own player stream to another speaker, TV, or audio endpoint.

A documented SDK for (2) or (3) is not proof of capability (1).

## Compatibility and API matrix

| Platform/API | What the public or documented API does | Access / prerequisites | Outer Sonic disposition |
|---|---|---|---|
| Android public `AudioEffect` session API | Applies an effect to a specific `AudioTrack`/`MediaPlayer` session. Media players may announce a session through the OPEN/CLOSE effect-control contract. | The effect controller needs the actual source session ID. Source-app participation and platform forwarding are not universal. Global output-mix insert attachment using session 0 is deprecated. | Keep as a direct/OEM candidate only where the source identity and session contract are genuinely available. Not a universal system EQ. |
| Stock AOSP Android 17 QPR2 forwarding | `MusicFxHelper` queries matching receivers with `MATCH_SYSTEM_ONLY`, then selects the first result. | A normal user-installed / Play-distributed Outer Sonic APK is not a `FLAG_SYSTEM` app and is filtered out. | Closed for the normal consumer APK on this exact stock AOSP release. A system-preinstalled edition is a separate OEM distribution. |
| AOSP device-addressed `AudioEffect` | Supports creating/querying an effect attached to a selected input/output device. | Constructor and support query are `@SystemApi` / hidden and require `MODIFY_DEFAULT_AUDIO_EFFECTS` (`signature|privileged` on AOSP). | Not usable by an ordinary consumer APK. Consider only with explicit OEM/system-image integration. No reflection or permission workaround. |
| Xiaomi HyperOS KTV / ear-return SDK | App-owned KTV workflow: open/close KTV path, set a small group of EQ/reverb presets, microphone/monitoring volume, and query supported KTV modes. | Requires `MODIFY_AUDIO_SETTINGS` and `RECORD_AUDIO`; the app must pass Xiaomi's `isAppSupportKaraoke` eligibility check. The document asks developers to submit package name, app description, and business operator to Xiaomi engineering. Device/SoC/firmware support varies. | Potential separate, explicit Karaoke / in-ear monitoring adapter only after vendor approval and exact-device tests. Not arbitrary Spotify/YouTube processing and not a general system equalizer. |
| vivo in-ear monitoring SDK | Official portal describes low-latency KTV/live return monitoring, separate vocal/accompaniment volume, several reverb/vocal effects, and wired-headset use. | Portal summary lists vivo phones on Android 6+ and vivo tablets on Android 11+. The complete SDK package, exact permissions, detailed model/firmware matrix, and app approval conditions have not yet been verified. | Candidate for a narrowly scoped Karaoke/live-monitoring mode only after obtaining and reviewing the complete vendor SDK contract. Do not implement from the summary page alone. |
| Xiaomi MiPlay audio casting SDK | Lets an app using native Android `MediaSession` open a route picker and cast its own media stream over local Wi-Fi to supported nearby Xiaomi speakers/TVs; documentation also mentions switching connected Bluetooth outputs. | App-owned playback must integrate native `MediaSession`; SDK supplies `MiPlayAudioManager` and route-picker integration. Device/service support must be checked at runtime. Media3 internally creates a platform `android.media.session.MediaSession` for backwards compatibility, so Outer Sonic already has a plausible API-level prerequisite. | Promising optional output-route integration for Outer Sonic Internal Player, but not yet verified on Xiaomi hardware. It routes Outer Sonic media; it does not intercept or equalize other apps and is not DSP processing. |

## Findings

### 1. Android public session effects are not a global app-to-app bus

The public Android contract is session-specific. A controller must know the session ID belonging to the source `AudioTrack` or `MediaPlayer`; an app cannot safely assume it can inspect another app's private session. Android marks insert effects on global session 0 as deprecated. A source app may announce effect sessions, but this is an opt-in contract and stock AOSP/OEM forwarding behavior differs.

References:
- [Android AudioEffect API](https://developer.android.com/reference/android/media/audiofx/AudioEffect)
- [Android Equalizer session contract](https://developer.android.com/reference/android/media/audiofx/Equalizer)
- [Android 17 QPR2 AOSP MusicFxHelper](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-qpr2-release/services/core/java/com/android/server/audio/MusicFxHelper.java)

### 2. Device-attached effects use a privileged framework API

AOSP documents `AudioEffect(UUID, AudioDeviceAttributes)` and `isEffectSupportedForDevice()`, but the source marks them `@SystemApi`, `@hide`, and `@RequiresPermission(MODIFY_DEFAULT_AUDIO_EFFECTS)`. The documented HAL/device effect implementation is a platform/OEM integration surface, not a permission that a consumer application can request interactively.

References:
- [AOSP audio effects — device effects](https://source.android.com/docs/core/audio/audio-effects)
- [AOSP AudioEffect source and annotations](https://android.googlesource.com/platform/prebuilts/fullsdk/sources/android-30/+/refs/heads/main/android/media/audiofx/AudioEffect.java)

### 3. Xiaomi KTV is a scoped microphone/monitoring workflow

The HyperOS developer documentation requires both `MODIFY_AUDIO_SETTINGS` and `RECORD_AUDIO`. It has device/app support checks, and Xiaomi asks developers to request package eligibility. Its setup uses both playback and recording threads and exposes a small preset-oriented set of KTV EQ/reverb/microphone controls. Firmware-specific buffer/recording flags matter. This could be useful only if Outer Sonic deliberately adds a microphone-based Karaoke or live-monitoring feature with clear consent. It is not a route for modifying a third-party player's existing output stream.

Reference: [Xiaomi HyperOS KTV / ear-return SDK guide](https://dev.mi.com/xiaomihyperos/documentation/detail?pId=1606).

### 4. vivo documents a similar but incompletely specified KTV path

The public vivo portal describes its ear-return SDK at a high level. Before any implementation, Outer Sonic must obtain the actual SDK package, license/terms, permissions, supported model and firmware list, setup/teardown contract, and app authorization requirements from vivo.

Reference: [vivo Audio capability documentation](https://developers.vivo.com/doc/d/d6d324cf6bcf46eaa75060394180b974).

### 5. Xiaomi MiPlay is a transport feature for Outer Sonic's own player

MiPlay is based on native Android `MediaSession` and a route picker. It can route an app-owned stream to nearby Xiaomi audio endpoints over local Wi-Fi and expose route status. It is worth evaluating separately for the Internal Player and Xiaomi network speaker/TV use cases, but it does not make Outer Sonic a system-wide equalizer and does not process Spotify/YouTube streams owned by other apps.

References:
- [Xiaomi MiPlay audio developer guide](https://dev.mi.com/xiaomihyperos/documentation/detail?pId=1944)
- [Xiaomi MiPlay MediaSession adaptation guide](https://dev.mi.com/xiaomihyperos/documentation/detail?pId=1602)

## Implementation decisions

- Do not add `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS`, or an OEM SDK dependency for KTV monitoring until the product explicitly includes microphone-based Karaoke/live monitoring and the vendor confirms app eligibility.
- Do not conflate KTV monitoring with third-party playback processing.
- Do not add hidden/system APIs, reflection, privileged permission requests, shell commands, or direct HAL access to the consumer APK.
- Treat Xiaomi MiPlay as an optional app-owned route picker for the Internal Player. Evaluate separately from System Audio FX and verify supported Xiaomi devices/routes before enabling it.
- Keep external-app processing unavailable/unknown until a documented consumer-app API or authorized OEM integration actually exposes the source path and a controlled signal-path test verifies processing.
- Continue to report emulator tests, API contract tests, OEM device tests, and physical acoustic measurements as separate evidence classes.

## Next gated checks

1. For Xiaomi KTV, obtain vendor approval and the full SDK/sample only if a dedicated Karaoke/monitoring feature is approved; test exact phone, OS build, microphone permission flow, wired/TWS support, and lifecycle.
2. For vivo, obtain the complete SDK documentation and model/firmware matrix before considering implementation.
3. For MiPlay, confirm whether the current Media3 `MediaSession` integration is recognized and whether adding the route-picker SDK materially improves supported Internal Player output routes.
4. Add a verified compatibility record for each tested OEM, OS build, source path, and output route. Never extrapolate one model's support to all devices from the same brand.

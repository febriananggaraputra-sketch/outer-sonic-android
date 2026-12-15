# Outer Sonic — OEM Audio API Research Matrix

**Last reviewed:** 15 December 2026 (Android 17 API/CDD and Samsung listing re-check)  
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
| Xiaomi HyperOS KTV / ear-return SDK | App-owned Karaoke workflow with `openKTVDevice`/`closeKTVDevice`, a limited set of EQ/reverb modes, microphone-return volume and runtime capability queries. The documented flow creates playback and recording threads and requires the microphone input path. | Requires `MODIFY_AUDIO_SETTINGS` and `RECORD_AUDIO`, a supported device/firmware, and Xiaomi app eligibility via `isAppSupportKaraoke`. Xiaomi asks developers to send package name, app description and business operator to its engineering team. The guide says online app-permission updates are supported only on Android 13+; older supported devices may not receive timely eligibility updates. AudioTrack/AudioRecord flags vary by device. `getSupportLEAKaraoke` is a capability signal, not a promise of compatibility with arbitrary Bluetooth/TWS models. | Potential separate, explicitly consented Karaoke / microphone-monitoring adapter only after Xiaomi approval, SDK contract review and exact-device tests. Not a general playback insert, not a system-wide equalizer, and not evidence of Spotify/YouTube processing. |
| vivo in-ear monitoring SDK | The official Audio capability page describes low-latency microphone-to-earphone return monitoring for Karaoke/live workflows, separate vocal/accompaniment levels, and eight preset-style sound modes. Its feature description explicitly lists wired-headset support. | The portal summary lists vivo phones on Android 6+ and vivo tablets on Android 11+. Bluetooth/TWS support is not established by the public summary. The complete SDK package, exact permissions, detailed model/firmware matrix, licensing and app-approval conditions remain unverified. | Candidate for a narrowly scoped Karaoke/live-monitoring mode only after obtaining and reviewing the complete vendor SDK contract. Do not infer general playback processing or Bluetooth compatibility from the published summary. |
| Xiaomi MiPlay audio casting SDK | The official guide (updated 29 June 2026) describes an app-invoked nearby-device route picker for app-owned media, casting over local Wi-Fi to supported Xiaomi speakers/TVs and switching to already-connected Bluetooth outputs. It exposes `MiplayAudioManager`, `supportMiPlay(context)`, `openRoutePicker()`, and cast-state reporting; the newer guide recommends observing `Settings.Global` key `miplay_audio_cast_state` instead of the older callback. | App-owned playback must adapt native Android `MediaSession`. The published Maven example lists SDK `com.mi.milink:miplay-open-sdk:1.0.0` but uses a placeholder repository address, so the publicly accessible guide alone is insufficient for a reproducible dependency setup. Runtime service/device support must be queried. Media3's platform-session compatibility is a plausible prerequisite, not proof of MiPlay integration. | Promising optional output-route integration for Outer Sonic Internal Player after obtaining the actual SDK repository/contract and testing supported Xiaomi hardware. It routes Outer Sonic's own media; it does not intercept, equalize or verify processing of other apps. |

## Findings

### Android effect descriptor taxonomy and API gates

The official `AudioEffect` API exposes public type UUIDs for Acoustic Echo Canceller (AEC), Automatic Gain Control (AGC), Bass Boost, Environmental Reverb, Equalizer, Noise Suppressor (NS), Preset Reverb, Virtualizer, Dynamics Processing, Loudness Enhancer, and Haptic Generator. Dynamics Processing was added in API 28 and Haptic Generator in API 31; the consumer app's minimum API is lower than both, so discovery code must guard those two constants by platform version. Unknown/vendor UUIDs should remain explicitly classified as `Other Effect` rather than guessed.

`AudioEffect` defines Insert and Auxiliary connection modes, and also exposes Post Processing and Pre Processing constants beginning in API 30. The public `AudioEffect.Descriptor` documentation describes `connectMode` primarily as Insert or Auxiliary and notes that pre-processing applies to audio captured by a particular `AudioRecord`. Outer Sonic recognizes the documented Post/Pre strings when present, but does not assume every platform inventory query will return them. These labels do not identify which third-party session is using an effect. The inventory must retain the distinction between descriptor metadata, control ownership, and verified audio signal processing.

References:
- [Android AudioEffect API — public type UUIDs and connection constants](https://developer.android.com/reference/android/media/audiofx/AudioEffect)
- [Android AudioEffect.Descriptor — descriptor fields and queryEffects](https://developer.android.com/reference/android/media/audiofx/AudioEffect.Descriptor)
- [Android AudioEffect Kotlin API — API-level metadata for type constants](https://developer.android.com/reference/kotlin/android/media/audiofx/AudioEffect.html)

### 1. Android public session effects are not a global app-to-app bus

The public Android contract is session-specific. A controller must know the session ID belonging to the source `AudioTrack` or `MediaPlayer`; an app cannot safely assume it can inspect another app's private session. Android marks insert effects on global session 0 as deprecated. A source app may announce effect sessions, but this is an opt-in contract and stock AOSP/OEM forwarding behavior differs.

References:
- [Android AudioEffect API](https://developer.android.com/reference/android/media/audiofx/AudioEffect)
- [Android Equalizer session contract](https://developer.android.com/reference/android/media/audiofx/Equalizer)
- [Android 17 QPR2 AOSP MusicFxHelper](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-qpr2-release/services/core/java/com/android/server/audio/MusicFxHelper.java)




### 1A. Public active-playback metadata does not expose a third-party session ID

The public `AudioManager.getActivePlaybackConfigurations()` API and public `AudioPlaybackConfiguration` class expose playback-configuration metadata, but the public SDK surface does not expose the session ID required by the session-based `AudioEffect` constructor. In AOSP, `AudioPlaybackConfiguration.getSessionId()` is annotated `@SystemApi` and hidden from ordinary SDK use; `getClientUid()` is likewise a system API. Therefore, observing that an app is playing is not sufficient to attach an effect to that app's session. Do not use reflection, hidden API access, or privileged permission workarounds.

References:
- [Android AudioPlaybackConfiguration public API](https://developer.android.com/reference/android/media/AudioPlaybackConfiguration)
- [AOSP AudioPlaybackConfiguration source — getSessionId/getClientUid annotations](https://android.googlesource.com/platform/frameworks/base/+/master/media/java/android/media/AudioPlaybackConfiguration.java)

### 1B. Android 17 CDD audio-effect requirements are device conformance, not app-level routing access

Android 17 CDD §5.5.2 requires implementations declaring `android.hardware.audio.output` to support Equalizer and Loudness Enhancer, plus Dynamics Processing. It also specifies floating-point and multichannel behavior when effect results return to the framework pipeline. These requirements describe what a compliant device implementation must provide through the platform effect API. They do not grant a regular third-party APK access to another app's session, a global post-mix insertion point, or an OEM integration contract.

Reference: [Android 17 Compatibility Definition Document, §5.5.2 Audio Effects](https://source.android.com/docs/compatibility/17/android-17-cdd).

### 1C. Samsung Sound Assistant is a device utility, not evidence of a public third-party SDK

The official Galaxy Store listing for Sound Assistant version 9.5.00.7 (17 November 2026) advertises per-application volume, a floating equalizer, application output switching, saved sound settings, and other Samsung user-facing audio utilities. The listing does not document a public third-party SDK, session callback contract, or integration package. Its behavior may rely on Samsung-controlled platform integration and cannot be assumed callable by Outer Sonic's ordinary consumer APK.

Reference: [Samsung Galaxy Store — Sound Assistant](https://galaxystore.samsung.com/detail/com.samsung.android.soundassistant?langCd=en).

### 2. Device-attached effects use a privileged framework API

AOSP documents `AudioEffect(UUID, AudioDeviceAttributes)` and `isEffectSupportedForDevice()`, but the source marks them `@SystemApi`, `@hide`, and `@RequiresPermission(MODIFY_DEFAULT_AUDIO_EFFECTS)`. The documented HAL/device effect implementation is a platform/OEM integration surface, not a permission that a consumer application can request interactively.

References:
- [AOSP audio effects — device effects](https://source.android.com/docs/core/audio/audio-effects)
- [AOSP AudioEffect source and annotations](https://android.googlesource.com/platform/prebuilts/fullsdk/sources/android-30/+/refs/heads/main/android/media/audiofx/AudioEffect.java)

### 3. Xiaomi KTV is a scoped microphone/monitoring workflow

The official HyperOS guide, last updated 12 November 2024, requires both `MODIFY_AUDIO_SETTINGS` and `RECORD_AUDIO`. Apps must pass device and app eligibility checks; Xiaomi asks developers to contact its engineering team with the package name, app description and business operator. The documented sequence opens the KTV device, creates playback and recording threads, adjusts KTV EQ/reverb and microphone-return volume, then stops both threads before closing the KTV device. It also exposes device-specific AudioTrack/AudioRecord requirements and a `getSupportLEAKaraoke` capability value. Those details make this a microphone/monitoring integration with per-device routing constraints, not an insert effect for arbitrary media playback. The LE Audio capability value must not be interpreted as blanket support for Bluetooth earbuds or AirPods Pro. Consider it only for a separately scoped, explicitly consented Karaoke/live-monitoring feature after vendor approval and hardware validation.

Reference: [Xiaomi HyperOS KTV / ear-return SDK guide](https://dev.mi.com/xiaomihyperos/documentation/detail?pId=1606).

### 4. vivo documents a similar but incompletely specified KTV path

The vivo Audio capability page (updated 25 September 2024) describes ultra-low-latency microphone return to the earphone for Karaoke/live apps, independent vocal/accompaniment volume, eight preset-style effects, and wired-headset support. The public summary lists vivo phones on Android 6+ and tablets on Android 11+. It does not establish general Bluetooth/TWS playback EQ or a third-party playback-session hook. Before implementation, Outer Sonic must obtain the actual SDK package, license/terms, permissions, supported model/firmware list, setup/teardown contract and app authorization requirements from vivo.

Reference: [vivo Audio capability documentation](https://developers.vivo.com/doc/d/d6d324cf6bcf46eaa75060394180b974).

### 5. Xiaomi MiPlay is a transport feature for Outer Sonic's own player

The Xiaomi audio developer guide was updated 29 June 2026. It describes the nearby-device picker for an app's own media session, local-Wi-Fi casting to Xiaomi speakers/TVs, and switching to connected Bluetooth outputs. The documented SDK surface includes `supportMiPlay(context)`, `openRoutePicker()` and cast-state reporting; the guide now recommends observing the Settings value `miplay_audio_cast_state` rather than the older callback. The published dependency sample gives SDK version `1.0.0` but leaves the Maven repository URL as a placeholder, so the real artifact repository and full integration contract must be obtained before adding a dependency. Existing Media3 playback uses a platform media session, which is an API-level prerequisite worth checking, but does not prove the MiPlay SDK will recognize Outer Sonic. MiPlay remains a separate Internal Player output-route feature: it cannot be treated as system-wide DSP and does not process Spotify/YouTube streams owned by other apps.

References:
- [Xiaomi audio developer guide — updated 29 June 2026](https://dev.mi.com/xiaomihyperos/documentation/detail?pId=1944)
- [Xiaomi MiPlay MediaSession adaptation guide — updated 13 March 2025](https://dev.mi.com/xiaomihyperos/documentation/detail?pId=1602)

## Implementation decisions

- Do not add `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS`, or an OEM SDK dependency for KTV monitoring until the product explicitly includes microphone-based Karaoke/live monitoring and the vendor confirms app eligibility.
- Do not conflate KTV monitoring with third-party playback processing.
- Do not add hidden/system APIs, reflection, privileged permission requests, shell commands, or direct HAL access to the consumer APK.
- Treat Xiaomi MiPlay as an optional app-owned route picker for the Internal Player. Evaluate separately from System Audio FX and verify supported Xiaomi devices/routes before enabling it.
- Keep external-app processing unavailable/unknown until a documented consumer-app API or authorized OEM integration actually exposes the source path and a controlled signal-path test verifies processing.
- Continue to report emulator tests, API contract tests, OEM device tests, and physical acoustic measurements as separate evidence classes.

## Next gated checks

1. For Xiaomi KTV, obtain written vendor/app eligibility and the complete SDK/sample only if a dedicated microphone-based Karaoke/monitoring feature is approved. Validate the exact device/OS build, microphone permission and consent flow, the returned AudioTrack/AudioRecord parameters, wired versus supported LE Audio routes, and teardown lifecycle; do not infer AirPods Pro support from the generic LE Audio flag.
2. For vivo, obtain the complete SDK package, license, exact permissions, supported model/firmware matrix, and written app eligibility before considering implementation. Treat the currently documented wired-headset workflow as the only evidenced headset route until tested.
3. For MiPlay, obtain the real Maven repository address and complete SDK contract from Xiaomi. Then confirm `supportMiPlay()` on a supported Xiaomi device, verify that the current Media3 platform session is recognized, exercise route-picker and state-observer lifecycle, and test an Internal Player stream to a supported speaker/TV and connected Bluetooth endpoint.
4. Keep each vendor workflow separate: KTV microphone monitoring, MiPlay app-owned transport, and third-party playback DSP are different capabilities with different permissions, signal paths and acceptance criteria.
5. Add a verified compatibility record for each tested OEM, OS build, source path, and output route. Never extrapolate one model's support to all devices from the same brand.

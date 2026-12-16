# Cross-app Equalizer Architecture Review

**Date:** 16 December 2026  
**Scope:** Android third-party streaming playback without root, ADB, or Shizuku.

## Findings from established equalizer implementations

### Poweramp Equalizer

Poweramp documents different routes:
- Its ordinary per-player mode works with apps that expose/cooperate with Android audio-effect sessions. Poweramp lists Spotify, YouTube Music, Deezer, Apple Music, Samsung Music and others as cooperative examples; it also says some apps such as YouTube and TIDAL may disallow equalization.
- Its Global Output option uses Android's global output mix and is explicitly limited to a subset of devices; Poweramp calls out recent Pixel devices as an example where it does not work.
- Advanced Player Tracking can force processing for players that do not expose usable sessions, but its setup needs additional permissions and Poweramp's WebADB setup explicitly uses ADB debugging and permission grants. That route conflicts with Outer Sonic's no-ADB requirement.

References:
- https://forum.powerampapp.com/peq-kb/en_us/faq/equalizer-doesnt-work-r10/
- https://powerampapp.com/webadb/

### Wavelet

Wavelet's Legacy mode is an optional fallback for players that do not notify the Android system about music playback. Wavelet explicitly says success depends on the device manufacturer's audio-framework implementation and asks users to test on their own device. Its troubleshooting guide documents Bluetooth, DAC, battery-management and competing-effect issues.

References:
- https://pittvandewitt.github.io/Wavelet/Settings/
- https://pittvandewitt.github.io/Wavelet/Troubleshooting/

### Android platform constraints

The public Android `AudioEffect` contract says per-player effects need that player's audio-session ID. The same API marks insert effects on global output mix/session `0` as deprecated. The public active-playback APIs do not provide ordinary apps the privileged session details needed for arbitrary per-app attachment on modern Android.

Audio Playback Capture is not a transparent equalizer fallback. It requires `RECORD_AUDIO`, user-approved MediaProjection, supported usage and a player capture policy that allows capture. The source app may disallow it; it captures a copy of playback rather than attaching a post-mix insert.

References:
- https://developer.android.com/reference/android/media/audiofx/AudioEffect
- https://developer.android.com/reference/android/media/AudioPlaybackCaptureConfiguration
- https://developer.android.com/develop/media/platform/av-capture

### Cooperative per-player session announcements

Android's public AudioEffect contract also defines `ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION` and `ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION`. A media player may broadcast these when it opens/closes a playback session, supplying both the source package and audio-session ID. An effect controller receiving a valid OPEN event can attempt a per-player `Equalizer(sessionId, 0)`, which is more targeted than global session 0.

This is explicitly cooperative, not universal: the source player may never send the broadcast. On Android 14 / API 34+, a direct BroadcastReceiver can query the OS-provided initial sender package and UID, but those values can be unavailable when the sender does not share identity; Android's `BroadcastOptions.setShareIdentityEnabled()` defaults to `false`. Event extras must never be treated as authenticated sender identity. Outer Sonic's existing validator rejects missing identity, API 26–33, non-positive session IDs, and mismatches. Android 17 QPR2 stock AOSP's MusicFX forwarding path uses `MATCH_SYSTEM_ONLY`, so it does not forward these events to a normal user-installed equalizer APK. The direct API-34+ cooperative route is therefore a future, opt-in integration candidate, not an already-working feature in this build.

References:
- https://developer.android.com/reference/android/media/audiofx/AudioEffect#ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION
- https://developer.android.com/reference/android/content/BroadcastReceiver#getSentFromPackage()
- https://developer.android.com/reference/android/app/BroadcastOptions#setShareIdentityEnabled(boolean)
- https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-qpr2-release/services/core/java/com/android/server/audio/MusicFxHelper.java

## Outer Sonic decision

1. Keep the Internal Player's Media3/PCM DSP path as the high-quality primary path.
2. Add an opt-in experimental adapter using public Android `Equalizer(0, 0)` session-0 output mix. This is the closest no-root/no-ADB fallback to Wavelet Legacy / Poweramp Global Output.
3. Query native band count, center frequencies, level range and control ownership at runtime. Map ten-point preset curves to actual hardware bands using log-frequency interpolation.
4. Save and restore native EQ levels/enabled state on bypass and release whenever Outer Sonic still owns control. If control is lost, do not compete with the OEM effect or another equalizer.
5. Keep notification and UI states truthful: acquiring an effect handle or reading back settings is **not** proof that Spotify, YouTube, a Bluetooth route or all digital streams pass through the effect.
6. Keep the experiment off by default and disclose that it may affect eligible system output, is OEM/firmware dependent, can be bypassed by direct/offload paths and can conflict with other sound effects.
7. Do not adopt Poweramp's ADB-based Advanced Player Tracking, root-based session discovery, Shizuku, hidden APIs, app patching or playback-capture/re-injection.

## Validation required before claiming support

- Unit tests: log-frequency mapping, non-finite input sanitization, native-level clamps and positive-gain offset.
- Emulator instrumentation: session-0 constructor/lifecycle safely returns acquired control or a specific unsupported state; always restore and release.
- Physical device: compare a fixed Spotify stream and a fixed YouTube stream at the same output route and volume, switching Outer Sonic Global EQ between enabled and bypassed. Repeat on phone speaker and Bluetooth/TWS, including AirPods Pro. Record handset model, Android build, app version, route and repeatable audible result.
- A successful physical A/B is device/app/route evidence only, not universal certification.

**Current status:** experimental implementation only. No streaming-app compatibility claim is established until physical A/B is recorded.
